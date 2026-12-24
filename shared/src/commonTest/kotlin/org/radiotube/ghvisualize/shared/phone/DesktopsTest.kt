package org.radiotube.ghvisualize.shared.phone

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.dropbox.MemoryBlobStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.protocol.ConvKind
import org.radiotube.ghvisualize.shared.protocol.DoneRequest
import org.radiotube.ghvisualize.shared.protocol.DraftList
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus
import org.radiotube.ghvisualize.shared.sealed.KEEP_FOR
import org.radiotube.ghvisualize.shared.sealed.NEEDED_FOR
import org.radiotube.ghvisualize.shared.sealed.T
import org.radiotube.ghvisualize.shared.sealed.VALID_FOR

/** One phone with several desktops, each at the other end of its own folder. */
class DesktopsTest {
    private class Unreachable : Exception("no such bucket")

    private val day = 24 * 3600L
    private var now = T
    private val buckets = mutableMapOf<String, BlobStore>("my-bucket" to MemoryBlobStore(), "other-bucket" to MemoryBlobStore())
    private val me = InstanceKey.generate()
    private val client = PhoneClient(me, { b, _ -> buckets[b.bucket] ?: throw Unreachable() }, { now })

    private fun peer(bucket: String = "my-bucket") = DesktopPeer(buckets, bucket) { now }

    private fun paired(peer: DesktopPeer): Desktop {
        val d = client.pair(null, peer.code())
        peer.accept()
        return client.poll(d).desktop
    }

    private fun poll(d: Desktop): Desktop {
        val r = client.poll(d)
        assertTrue(r.rejected.isEmpty(), r.rejected.toString())
        return r.desktop
    }

    private fun Desktop.title(question: String) = items.single { it.key == "question:$question" }.envelope().question!!.title

    /** The same ids on both; in one bucket or in two. */
    private fun apart(first: DesktopPeer, second: DesktopPeer) {
        var a = paired(first)
        var b = paired(second)
        assertTrue(a.id != b.id && a.pairing.prefix != b.pairing.prefix)
        first.asks("q3", "Ship it?")
        second.asks("q3", "Delete it?")
        a = poll(a)
        b = poll(b)
        assertEquals("Ship it?" to "Delete it?", a.title("q3") to b.title("q3"))
        assertTrue(a.seen.ids.keys.intersect(b.seen.ids.keys).isEmpty())

        a = client.send(a, Envelope.answer("q3", QuestionStatus.Answered, emptyList(), "Yes"))
        assertTrue(second.gets().isEmpty())
        assertEquals("Yes", first.gets().single().text)
        assertTrue(b.unconfirmed.isEmpty())

        // A message of one put into the other's folder is refused there.
        first.asks("q4", "For the first")
        val store = buckets.getValue(a.access.bucket.bucket)
        val message = store.list("${a.pairing.prefix}/to-${me.public.shortId()}/").single()
        buckets.getValue(b.access.bucket.bucket).put("${b.pairing.prefix}/to-${me.public.shortId()}/moved.bin", store.get(message)!!)
        val r = client.poll(b)
        assertTrue(r.rejected.single().contains("from another instance"), r.rejected.toString())
        assertEquals(b.items, r.desktop.items)
        assertEquals("For the first", poll(a).title("q4"))
    }

    @Test
    fun two_desktops_with_the_same_ids_in_one_bucket() = apart(peer(), peer())

    @Test
    fun two_desktops_in_different_buckets() = apart(peer(), peer("other-bucket"))

    // Pairing again

    @Test
    fun pairing_again_keeps_the_entry_and_what_it_has() {
        val peer = peer()
        var d = paired(peer).copy(name = "Laptop")
        peer.asks("q3", "Ship it?")
        d = poll(d)

        val again = client.pair(d, peer.code())
        assertEquals(d.id, again.id)
        assertEquals("Laptop", again.name)
        assertEquals(PairingStatus.Requested, again.pairing.status)
        assertTrue(again.pairing.prefix != d.pairing.prefix)
        // The desktop does not send it again: it keeps what it sent by the phone's key.
        assertEquals(d.items to d.seen, again.items to again.seen)
        assertEquals("Ship it?", again.title("q3"))

        peer.accept()
        peer.asks("q4", "And this?")
        val r = poll(again)
        assertEquals(PairingStatus.Paired, r.pairing.status)
        assertEquals("Ship it?" to "And this?", r.title("q3") to r.title("q4"))
        // A code for another desktop is not taken for this one.
        assertFailsWith<IllegalStateException> { client.pair(d, peer().code()) }
    }

    @Test
    fun nothing_is_lost_in_the_old_folder() {
        val peer = peer()
        var d = paired(peer)
        // On its way both ways when the code is scanned again.
        peer.asks("q3", "Before the code")
        d = client.send(d, Envelope.text("not taken yet"))
        val old = d.pairing.prefix
        d = client.pair(d, peer.code("other-bucket"))
        assertEquals(old, d.previous!!.prefix)

        // The desktop goes on in the old folder until the user trusts the phone there.
        now += 20
        peer.asks("q4", "While waiting")
        val r = client.poll(d)
        assertEquals("Waiting for the desktop to trust this phone.", r.notice)
        assertEquals(2, r.newItems)
        assertEquals("Before the code" to "While waiting", r.desktop.title("q3") to r.desktop.title("q4"))
        // Scanning yet another code does not forget it either.
        d = client.pair(r.desktop, peer.code("other-bucket"))
        assertEquals(old, d.previous!!.prefix)

        now += 20
        peer.asks("q5", "Just before it accepted")
        peer.accept()
        d = poll(d)
        assertEquals("Just before it accepted", d.title("q5"))
        assertEquals(PairingStatus.Paired, d.pairing.status)
        // What the desktop had not taken moved to the new folder.
        assertEquals(listOf("not taken yet"), peer.gets().map { it.body })

        // The old folder is looked at for a while yet, then forgotten.
        assertNotNull(d.previous)
        now += 601
        d = poll(d)
        assertNull(d.previous)
        peer.asks("q6", "In the new one")
        assertEquals("In the new one", poll(d).title("q6"))
    }

    @Test
    fun an_old_folder_out_of_reach_does_not_stop_the_new_pairing() {
        buckets["gone-bucket"] = MemoryBlobStore()
        val peer = peer("gone-bucket")
        var d = paired(peer)
        buckets -= "gone-bucket"
        assertFailsWith<Unreachable> { client.poll(d) }
        // The desktop's bucket is another one now.
        d = client.pair(d, peer.code("my-bucket"))
        peer.accept()
        peer.asks("q3", "Here now")
        d = poll(d)
        assertEquals("Here now", d.title("q3"))
        now += 601
        assertNull(poll(d).previous)
    }

    @Test
    fun an_old_message_is_not_taken_twice_after_pairing_again() {
        val peer = peer()
        var d = paired(peer)
        peer.asks("q3", "Ship it?")
        val store = buckets.getValue("my-bucket")
        val copy = store.get(store.list("${d.pairing.prefix}/to-${me.public.shortId()}/").single())!!
        d = poll(d)
        d = client.pair(d, peer.code())
        peer.accept()
        store.put("${d.pairing.prefix}/to-${me.public.shortId()}/copy.bin", copy)
        assertTrue(client.poll(d).rejected.single().contains("replayed"))
    }

    @Test
    fun what_was_done_with_drafts_is_sent_to_the_new_folder() {
        val peer = peer()
        var d = paired(peer)
        peer.sends(Envelope(type = Envelope.DRAFTS, drafts = DraftList()))
        d = poll(d)
        val e = Envelope.newDraft(PhoneClient.newRequest(), ConvKind.Task, "Fix it", null, null, send = false)
        d = client.draftAction(d, e).first
        assertNotNull(d.draftOps.single().sentAt)
        // The desktop took it, but the phone has not heard of it.
        assertEquals(listOf(e), peer.gets())
        d = client.pair(d, peer.code())
        peer.accept()
        d = poll(d)
        assertEquals(listOf(e), peer.gets()) // the same request: done once
        peer.sends(Envelope(type = Envelope.DRAFTS, drafts = DraftList(done = listOf(DoneRequest(e.request!!)))))
        assertTrue(poll(d).draftOps.isEmpty())
    }

    // Receiving keys

    /** The open desktop's keys rotate and go; the other one could not be reached meanwhile. */
    @Test
    fun a_desktop_out_of_reach_for_long_loses_nothing_it_could_still_send() {
        val open = peer()
        val other = peer("other-bucket")
        var a = paired(open)
        var b = paired(other)
        val first = b.receivingKeys.single()

        // The last moment at which the desktop seals to the phone's certificate.
        now = T + VALID_FOR - 1
        other.asks("q3", "Still there?")
        now += 1
        assertFailsWith<Exception> { other.asks("q4", "Too late") }.also { assertTrue(it.message!!.contains("expired"), it.message) }

        // Only the first one is polled, for as long as the message is accepted.
        while (now < T + NEEDED_FOR - 1) {
            now = minOf(now + 5 * day, T + NEEDED_FOR - 1)
            a = poll(a)
        }
        assertTrue(a.receivingKeys.none { now - it.key().cert.created > KEEP_FOR })
        // Trying to send does not drop the key it needs either.
        assertTrue(first in client.receivingKeys(b, now).first.receivingKeys)

        b = poll(b)
        assertEquals("Still there?", b.title("q3"))
        // Taken: the old key is gone, and a new one is published.
        assertTrue(first !in b.receivingKeys)
        other.asks("q4", "Good")
        assertEquals("Good", poll(b).title("q4"))
    }

    @Test
    fun a_key_goes_when_no_message_for_it_would_be_accepted() {
        val peer = peer()
        val d = paired(peer)
        assertEquals(1, client.receivingKeys(d, T + 3600).first.receivingKeys.size)
        assertEquals(2, client.receivingKeys(d, T + NEEDED_FOR).first.receivingKeys.size)
        assertEquals(1, client.receivingKeys(d, T + NEEDED_FOR + 1).first.receivingKeys.size)
    }

    /** Polled quietly, it always has a certificate it can seal to. */
    @Test
    fun a_desktop_that_is_only_polled_quietly_stays_current() {
        val peer = peer()
        var d = paired(peer)
        repeat(12) { week ->
            now += 7 * day
            d = poll(d)
            peer.asks("q$week", "Week $week")
            d = poll(d)
            assertEquals("Week $week", d.title("q$week"))
        }
        assertTrue(d.receivingKeys.size in 2..5)
    }
}
