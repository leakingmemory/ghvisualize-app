package org.radiotube.ghvisualize.shared.dropbox

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.sealed.KEEP_FOR
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.sealed.T

/** The desktop's dropbox.rs tests, against the Kotlin implementation. */
class MailboxTest {
    class Side {
        val instance = InstanceKey.generate()
        val keys = ReceivingKeys.rotate(emptyList(), instance, T).first
        val seen = MemorySeenIdsStore()
    }

    private fun mailbox(me: Side, peer: Side, store: BlobStore) =
        Mailbox(store, "pair/abc", me.instance, me.keys, peer.instance.public, me.seen)

    @Test
    fun messages_travel_both_ways_and_are_taken_out() {
        val store = MemoryBlobStore()
        val desktop = Side()
        val phone = Side()
        val d = mailbox(desktop, phone, store)
        val p = mailbox(phone, desktop, store)
        assertFailsWith<PeerKeyMissingException> { d.send("x".encodeToByteArray(), T) }
        d.publishCert()
        p.publishCert()
        assertTrue(store.get("pair/abc/certs/${phone.instance.public.shortId()}.cert") != null)

        d.send("first".encodeToByteArray(), T)
        d.send("second".encodeToByteArray(), T + 1)
        p.send("reply".encodeToByteArray(), T + 2)
        assertEquals(2, store.list("pair/abc/to-${phone.instance.public.shortId()}/").size)

        val seenByCallback = mutableListOf<String>()
        val got = p.receive(T + 10) { seenByCallback += it.plaintext.decodeToString() }
        assertEquals(listOf("first", "second"), got.messages.map { it.plaintext.decodeToString() })
        assertEquals(listOf("first", "second"), seenByCallback.sorted())
        assertTrue(got.rejected.isEmpty())
        val again = p.receive(T + 11)
        assertTrue(again.messages.isEmpty() && again.rejected.isEmpty()) // taken out

        assertEquals("reply", d.receive(T + 10).messages.single().plaintext.decodeToString())
    }

    @Test
    fun replays_forgeries_and_stale_messages_are_rejected() {
        val store = MemoryBlobStore()
        val desktop = Side()
        val phone = Side()
        val mallory = Side()
        val d = mailbox(desktop, phone, store)
        val p = mailbox(phone, desktop, store)
        p.publishCert()

        d.send("once".encodeToByteArray(), T)
        val inbox = p.inboxOf(phone.instance.public)
        val copy = store.get(store.list(inbox).single())!!
        assertEquals(1, p.receive(T + 5).messages.size)

        // Replayed under another name: rejected and deleted.
        store.put("${inbox}replay.bin", copy)
        val got = p.receive(T + 6)
        assertTrue(got.messages.isEmpty())
        assertTrue(got.rejected.single().contains("replayed"), got.rejected.toString())
        assertTrue(store.get("${inbox}replay.bin") == null)

        // From someone else posing as the desktop: rejected.
        mailbox(mallory, phone, store).send("evil".encodeToByteArray(), T)
        val forged = p.receive(T + 7)
        assertTrue(forged.messages.isEmpty())
        assertTrue(forged.rejected.single().contains("another instance"), forged.rejected.toString())

        // Garbage: rejected. A forged receiving key: the desktop won't send.
        store.put("${inbox}junk.bin", "junk".encodeToByteArray())
        assertEquals(1, p.receive(T + 8).rejected.size)
        mailbox(mallory, desktop, store).publishCert()
        store.put(p.certKey(phone.instance.public), store.get(p.certKey(mallory.instance.public))!!)
        assertFailsWith<Exception> { d.send("to a fake key".encodeToByteArray(), T) }
    }

    @Test
    fun seen_ids_bound_time_and_replays() {
        val seen = SeenIds()
        assertTrue(seen.accept(ByteArray(16) { 1 }, T + MAX_SKEW + 1, T).isFailure)
        assertTrue(seen.accept(ByteArray(16) { 2 }, T - KEEP_FOR - 1, T).isFailure)
        val next = seen.accept(ByteArray(16) { 3 }, T, T).getOrThrow()
        assertTrue(next.accept(ByteArray(16) { 3 }, T, T + 1).isFailure)
        // Forgotten after KEEP_FOR plus a day.
        val later = next.accept(ByteArray(16) { 4 }, T + KEEP_FOR + 86400 + 10, T + KEEP_FOR + 86400 + 10).getOrThrow()
        assertEquals(1, later.ids.size)
    }

    @Test
    fun the_seen_ids_are_saved_before_each_object_is_deleted() {
        val store = MemoryBlobStore()
        val desktop = Side()
        val phone = Side()
        mailbox(phone, desktop, store).publishCert()
        mailbox(desktop, phone, store).send("a".encodeToByteArray(), T)
        val inbox = "pair/abc/to-${phone.instance.public.shortId()}/"
        val order = mutableListOf<String>()
        val tracking = object : BlobStore by store {
            override fun delete(key: String) {
                order += "delete"
                store.delete(key)
            }
        }
        val seen = object : SeenIdsStore {
            var ids = SeenIds()
            override fun load() = ids
            override fun save(ids: SeenIds) {
                order += "save:${ids.ids.size}"
                this.ids = ids
            }
        }
        Mailbox(tracking, "pair/abc", phone.instance, phone.keys, desktop.instance.public, seen).receive(T)
        assertEquals(listOf("save:1", "delete"), order)
        assertTrue(store.list(inbox).isEmpty())
    }
}
