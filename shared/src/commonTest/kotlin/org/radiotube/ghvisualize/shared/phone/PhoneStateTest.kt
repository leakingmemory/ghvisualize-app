package org.radiotube.ghvisualize.shared.phone

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.dropbox.Mailbox
import org.radiotube.ghvisualize.shared.dropbox.MemoryBlobStore
import org.radiotube.ghvisualize.shared.dropbox.MemorySeenIdsStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.pairing.TestDesktop
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.sealed.Sealed
import org.radiotube.ghvisualize.shared.vectors.PHONE_STATE_V1
import org.radiotube.ghvisualize.shared.vectors.PHONE_STATE_V1_UNPAIRED
import org.radiotube.ghvisualize.shared.vectors.V1_DESKTOP_ED25519_SEED
import org.radiotube.ghvisualize.shared.vectors.V1_DESKTOP_MLDSA65_SEED
import org.radiotube.ghvisualize.shared.vectors.V1_SAVED_AT
import org.radiotube.ghvisualize.shared.wire.B64
import org.radiotube.ghvisualize.shared.wire.FormatException
import org.radiotube.ghvisualize.shared.wire.toHex

class PhoneStateTest {
    private fun decode(json: String) = PhoneState.decode(json.encodeToByteArray())

    private fun desktop(id: String, prefix: String = "p/$id", access: BucketAccess = BucketAccess(), status: PairingStatus = PairingStatus.Paired) =
        Desktop(PairingState(prefix, "", id, "", status, 0), access)

    private val a = desktop("SHA256:aaaaaaaaaaaaaaaa")
    private val b = desktop("SHA256:bbbbbbbbbbbbbbbb")
    private val c = desktop("SHA256:cccccccccccccccc")

    // Saved by the app for one desktop

    @Test
    fun a_saved_state_with_one_desktop_is_read_without_loss() {
        val s = decode(PHONE_STATE_V1)
        val d = s.desktops.single()
        assertEquals(d, s.current)
        assertEquals(PhoneState.VERSION, s.version)
        assertEquals("tUtjgaZtW76LBsGkl0dCVZH2/M213J7YrNl1ZdHQnN8=", s.identity!!.ed25519Seed)
        assertEquals("KlOvkNOwOwdFZDeXINWNsOInbtGbMm16TeyQOp1bMSg=", s.identity.mlDsa65Seed)

        assertEquals(PairingStatus.Paired, d.pairing.status)
        assertEquals("ghvisualize/e8c1f26f65adcd40462bf609603f68fc", d.pairing.prefix)
        assertEquals("my-bucket" to "https://s3.eu-north-1.amazonaws.com", d.access.bucket.bucket to d.access.bucket.endpoint)
        assertEquals("AKIDPHONE" to "phone-secret", d.access.credentials!!.accessKey to d.access.credentials.secretKey)
        assertEquals(2, d.receivingKeys.size)
        assertEquals(d.receivingKeys.first().key().cert.keyId().toHex(), d.publishedKeyId)
        assertEquals(6, d.seen.ids.size)
        assertNull(d.previous)

        assertEquals("Ship it?", d.items.single { it.key == "question:q3" }.envelope().question!!.title)
        assertTrue(d.items.single { it.key == "question:q3" }.unread)
        assertFalse(d.items.single { it.key == "conversation:t2" }.unread)
        assertEquals("The nightly one", d.unconfirmed["conversation:t2"]!!.single().envelope().body)
        assertEquals("o/app", d.repoSnapshot()!!.repos.single().name)
        assertEquals("Hello from the desktop", d.inbox.single { it.key.startsWith("message:") }.envelope().body)
        val drafts = d.drafts()
        assertEquals(listOf("Mine", "Why?"), drafts.entries.map { it.text })
        assertEquals("changed meanwhile.", drafts.entries.first().op!!.refused)
        assertEquals(1, drafts.waiting)

        // Nothing is left over that this does not name: every value of the old state is in the new one.
        val new = s.encode().decodeToString()
        for (value in Regex("\"[^\"\\\\]{8,}\"").findAll(PHONE_STATE_V1).map { it.value }) {
            if (value !in setOf("\"receivingKeys\"", "\"credentials\"")) assertTrue(value in new, value.take(40))
        }
        assertEquals(s, PhoneState.decode(s.encode()))
    }

    /** The desktop of that state goes on as if nothing had happened. */
    @Test
    fun a_pairing_saved_by_the_app_for_one_desktop_goes_on() {
        val s = decode(PHONE_STATE_V1)
        val d = s.current!!
        val me = s.identity!!.key()
        val instance = InstanceKey.fromSeeds(B64.standard.decode(V1_DESKTOP_ED25519_SEED), B64.standard.decode(V1_DESKTOP_MLDSA65_SEED))
        assertEquals(instance.public.fingerprint(), d.id)
        val now = V1_SAVED_AT + 60
        val store = MemoryBlobStore()
        val client = PhoneClient(me, { bucket, keys ->
            assertEquals("my-bucket" to "phone-secret", bucket.bucket to keys.secretKey)
            store
        }, { now })
        val keys = ReceivingKeys.rotate(emptyList(), instance, now).first
        val desktop = Mailbox(store, d.pairing.prefix, instance, keys, me.public, MemorySeenIdsStore())
        desktop.publishCert()

        // Sealed to both of the phone's keys, and one message it had already.
        val phoneKeys = d.receivingKeys.map { it.key().cert }
        fun put(name: String, bytes: ByteArray) = store.put("${desktop.inboxOf(me.public)}$name.bin", bytes)
        phoneKeys.forEachIndexed { i, cert ->
            put("$i", Sealed.seal(instance, cert, cert.verify(me.public, cert.created), Envelope.text("to key $i").encode(), now))
        }
        val (seen, at) = d.seen.ids.entries.first()
        val id = seen.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        put("replay", Sealed.seal(instance, phoneKeys[0], phoneKeys[0].verify(me.public, now), Envelope.text("again").encode(), at, id))

        val r = client.poll(d)
        assertEquals(2, r.newItems)
        assertTrue(r.rejected.single().contains("replayed"), r.rejected.toString())
        assertEquals(d.publishedKeyId, r.desktop.publishedKeyId) // the desktop's copy of the key still holds
        val answered = client.send(r.desktop, Envelope.text("still here"))
        assertEquals(listOf("still here"), desktop.receive(now).messages.map { Envelope.decode(it.plaintext).body })
        assertEquals(d.items.size + 3, answered.items.size)
    }

    @Test
    fun an_unpaired_state_keeps_the_identity_and_the_bucket_keys() {
        val s = decode(PHONE_STATE_V1_UNPAIRED)
        assertEquals(decode(PHONE_STATE_V1).identity, s.identity)
        assertTrue(s.desktops.isEmpty() && s.current == null)
        // They serve for a code of the same bucket that carries none.
        val offer = TestDesktop(MemoryBlobStore()).offer
        assertEquals("phone-secret", s.savedCredentials(offer)!!.secretKey)
        assertNull(s.savedCredentials(TestDesktop(MemoryBlobStore(), bucket = "other-bucket").offer))
    }

    /** Such an app keeps the number of the state it read, whatever it writes. */
    @Test
    fun a_state_that_went_back_to_the_app_for_one_desktop_and_forth_is_read() {
        val back = PHONE_STATE_V1.replaceFirst("\"version\":1", "\"version\":2")
        assertEquals(decode(PHONE_STATE_V1), decode(back))
    }

    @Test
    fun what_cannot_be_read_is_an_error_and_never_an_empty_state() {
        assertFailsWith<FormatException> { decode(PHONE_STATE_V1.replaceFirst("\"version\":1", "\"version\":3")) }
        assertFails { decode("{}") }
        assertFails { decode("") }
        assertFails { decode(PHONE_STATE_V1.dropLast(10)) }
        assertFails { decode(PHONE_STATE_V1.replaceFirst("\"desktopFingerprint\"", "\"x\"")) }
    }

    // The desktops

    @Test
    fun one_desktop_is_open_at_a_time() {
        var s = PhoneState(access = BucketAccess(BucketSettings(bucket = "typed-in")))
        assertNull(s.current)
        s = s.paired(a).paired(b)
        assertEquals(b.id, s.current!!.id) // the new one
        s = s.opening(a.id)
        assertEquals(a.id, PhoneState.decode(s.encode()).current!!.id)
        assertEquals(s, s.opening("SHA256:nobody"))

        // Pairing again: the same entry, in its place, open.
        s = s.paired(c).paired(a.copy(name = "Laptop"))
        assertEquals(listOf(a.id, b.id, c.id), s.desktops.map { it.id })
        assertEquals("Laptop", s.current!!.name)

        // A result for one that is not open changes only that one; for one that is gone, nothing.
        val t = s.replacing(b.copy(name = "Tower"))
        assertEquals(listOf("Laptop", "Tower", ""), t.desktops.map { it.name })
        assertEquals(a.id, t.current!!.id)
        assertEquals(s, s.replacing(desktop("SHA256:nobody")))
    }

    @Test
    fun unpairing_removes_one_and_opens_another() {
        val s = PhoneState(identity = StoredIdentity("x", "y")).paired(a).paired(b).paired(c)
        assertEquals(c.id, s.unpaired(a.id).current!!.id) // it was not open
        val t = s.unpaired(c.id)
        assertEquals(a.id, t.open)
        assertEquals(listOf(a, b), t.desktops)
        assertEquals(s, s.unpaired("SHA256:nobody"))
        val none = t.unpaired(a.id).unpaired(b.id)
        assertEquals(PhoneState(identity = s.identity, access = b.access), none)
    }

    @Test
    fun saved_keys_serve_only_for_the_same_bucket() {
        val offer = TestDesktop(MemoryBlobStore()).offer
        fun access(key: String, bucket: BucketSettings) = BucketAccess(bucket, StoredCredentials(key, "secret"))
        val other = desktop("SHA256:other", access = access("OTHER", BucketSettings(offer.endpoint, bucket = "other-bucket")))
        assertNull(PhoneState().paired(other).savedCredentials(offer))
        // Another desktop in the same bucket, and rather this one's own.
        val neighbour = desktop("SHA256:neighbour", access = access("NEIGHBOUR", offer.bucketSettings))
        val s = PhoneState().paired(other).paired(neighbour)
        assertEquals("NEIGHBOUR", s.savedCredentials(offer)!!.accessKey)
        val itself = desktop(offer.fingerprintText(), access = access("ITSELF", offer.bucketSettings))
        assertEquals("ITSELF", s.paired(itself).savedCredentials(offer)!!.accessKey)
        // Typed in before pairing, without a bucket.
        assertEquals("TYPED", PhoneState(access = access("TYPED", BucketSettings())).savedCredentials(offer)!!.accessKey)
    }

    @Test
    fun the_ones_that_are_not_open_are_polled_too() {
        val waiting = desktop("SHA256:waiting", status = PairingStatus.Requested)
        val s = PhoneState().paired(a).paired(waiting)
        assertEquals(listOf(60L, 5L), s.desktops.map { s.pollEvery(it) })
        val t = s.opening(a.id)
        assertEquals(listOf(20L, 60L), t.desktops.map { t.pollEvery(it) })
    }

    // Names

    @Test
    fun a_name_is_one_short_line_and_the_fingerprint_shows_without_one() {
        assertEquals("Desktop SHA256:aaaaaaaa…", a.label)
        assertEquals("Laptop", a.copy(name = "Laptop").label)
        assertEquals("SHA256:aaaaaaaa…", a.copy(name = "Laptop").shortFingerprint)

        assertEquals("My laptop at work", cleanName("  My\tlaptop\n at \u0000\u0007work "))
        assertEquals("abcd", cleanName("ab‮cd​﻿")) // text direction, invisible ones
        assertEquals("", cleanName(" \n​ "))
        assertEquals("Bürorechner ✓ 🖥", cleanName("Bürorechner ✓ 🖥"))
        assertEquals(MAX_NAME, cleanName("x".repeat(500)).length)
        // Not half of a character at the end.
        assertContentEquals("x".repeat(MAX_NAME - 1).toCharArray(), cleanName("x".repeat(MAX_NAME - 1) + "🖥🖥").toCharArray())
    }
}
