package org.radiotube.ghvisualize.shared.phone

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.dropbox.Mailbox
import org.radiotube.ghvisualize.shared.dropbox.MemoryBlobStore
import org.radiotube.ghvisualize.shared.dropbox.MemorySeenIdsStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.pairing.PairingException
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.pairing.TestDesktop
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.Question
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.sealed.T

class PhoneClientTest {
    private var now = T
    private val store = MemoryBlobStore()
    private val saved = mutableListOf<Desktop>()
    private val me = InstanceKey.generate()
    private val client = PhoneClient(me, { _, _ -> store }, { now }, { saved += it })

    @Test
    fun pairing_receiving_and_answering() {
        val desktop = TestDesktop(store, "AKIDPHONE", "phone-secret")
        desktop.publishOffer()

        // Scan: the request and the phone's certificate land in the bucket.
        var s = client.pair(null, PairingOffer.fromUri(desktop.offer.toUri()))
        assertEquals(PairingStatus.Requested, s.pairing.status)
        assertEquals("phone-secret", s.access.credentials!!.secretKey) // from the code
        assertEquals("my-bucket", s.access.bucket.bucket)
        val phoneKey = me.public
        assertNotNull(store.get("${desktop.offer.prefix}/certs/${phoneKey.shortId()}.cert"))
        assertEquals(phoneKey, desktop.findRequests().single().second)

        // Not trusted yet.
        var r = client.poll(s)
        assertEquals("Waiting for the desktop to trust this phone.", r.notice)
        assertFailsWith<PairingException> { client.send(r.desktop, Envelope.text("too early")) }

        // The desktop trusts it, publishes its key and sends a question.
        val dKeys = ReceivingKeys.rotate(emptyList(), desktop.instance, now).first
        val dMailbox = Mailbox(store, desktop.offer.prefix, desktop.instance, dKeys, phoneKey, MemorySeenIdsStore())
        store.delete(desktop.offer.requestObject(phoneKey))
        dMailbox.publishCert()
        val q = Question(id = "q1", title = "Ship it?", options = listOf(org.radiotube.ghvisualize.shared.protocol.Choice("Yes")))
        dMailbox.send(Envelope(type = Envelope.QUESTION, question = q).encode(), now)
        dMailbox.send("not json".encodeToByteArray(), now + 1)

        now += 30
        saved.clear()
        r = client.poll(r.desktop)
        s = r.desktop
        assertEquals(PairingStatus.Paired, s.pairing.status)
        assertEquals(2, r.newItems)
        assertTrue(r.rejected.isEmpty())
        assertEquals(setOf("question:q1"), s.items.filter { it.key.startsWith("question:") }.map { it.key }.toSet())
        assertEquals("not json", s.items.single { it.key.startsWith("message:") }.envelope().body)
        // Saved with the message before the object was deleted.
        assertTrue(saved.any { st -> st.items.any { it.key == "question:q1" } && st.seen.ids.isNotEmpty() })

        // A newer version of the question replaces the old one.
        dMailbox.send(Envelope(type = Envelope.QUESTION, question = q.copy(title = "Ship it now?")).encode(), now)
        s = client.poll(s).desktop
        assertEquals("Ship it now?", s.items.single { it.key == "question:q1" }.envelope().question!!.title)
        assertTrue(s.items.single { it.key == "question:q1" }.unread)
        s = client.markRead(s, "question:q1")

        // The phone answers; the desktop gets it.
        s = client.send(s, Envelope.answer("q1", QuestionStatus.Answered, listOf("Yes"), ""))
        assertTrue(s.items.any { it.outgoing })
        val got = dMailbox.receive(now)
        val answer = Envelope.decode(got.messages.single().plaintext)
        assertEquals("q1", answer.questionId)
        assertEquals(listOf("Yes"), answer.choices)
    }

    @Test
    fun keys_rotate_and_are_republished() {
        val desktop = TestDesktop(store, "AK", "SK")
        desktop.publishOffer()
        var s = client.pair(null, PairingOffer.fromUri(desktop.offer.toUri()))
        val certKey = "${desktop.offer.prefix}/certs/${me.public.shortId()}.cert"
        val first = store.get(certKey)!!
        now += 8 * 24 * 3600
        s = client.poll(s).desktop
        assertEquals(2, s.receivingKeys.size)
        assertTrue(!store.get(certKey)!!.contentEquals(first))
    }

    @Test
    fun credentials_come_from_the_code_or_the_settings() {
        val desktop = TestDesktop(store)
        desktop.publishOffer()
        val offer = PairingOffer.fromUri(desktop.offer.toUri())
        assertFailsWith<PairingException> { client.pair(null, offer) }
        val s = client.pair(null, offer, S3Credentials("AKMANUAL", "manual-secret"))
        assertEquals("AKMANUAL", s.access.credentials!!.accessKey)
        // Unpairing the only desktop keeps the identity and the bucket.
        val p = PhoneState(identity = StoredIdentity.of(me)).paired(s)
        val u = p.unpaired(s.id)
        assertEquals(p.identity, u.identity)
        assertEquals(null, u.current)
        assertEquals("AKMANUAL", u.savedCredentials(offer)!!.accessKey)
        // The state round-trips through its encoding, and its string hides secrets.
        assertEquals(p, PhoneState.decode(p.encode()))
        assertTrue("manual-secret" !in p.toString() && "manual-secret" !in s.access.toString())
    }

    @Test
    fun a_rejected_request_is_noticed() {
        val desktop = TestDesktop(store, "AK", "SK")
        desktop.publishOffer()
        val s = client.pair(null, PairingOffer.fromUri(desktop.offer.toUri()))
        store.delete(s.pairing.requestObject)
        assertTrue(client.poll(s).notice!!.contains("removed this phone's request"))
    }
}
