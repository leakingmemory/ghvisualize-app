package org.radiotube.ghvisualize.shared.phone

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.dropbox.MemoryBlobStore
import org.radiotube.ghvisualize.shared.pairing.PairingException
import org.radiotube.ghvisualize.shared.pairing.TestDesktop
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.sealed.T
import org.radiotube.ghvisualize.shared.vectors.PHONE_STATE_V1
import org.radiotube.ghvisualize.shared.wire.FormatException

/** The state with several operations at once: what was started for a desktop is done there, wherever the user goes meanwhile. */
class PhoneTest {
    private class MemoryFile(var bytes: ByteArray? = null) : StateFile {
        var aside: ByteArray? = null
        var full = false

        override fun read(): ByteArray? = bytes

        override fun write(bytes: ByteArray) {
            if (full) throw IOException("no space left")
            this.bytes = bytes
        }

        override fun setAside() {
            aside = bytes
            bytes = null
        }

        fun state() = PhoneState.decode(bytes!!)
    }

    /** A bucket that can hold up whoever lists it, or fail. */
    private class SlowStore(val bucket: MemoryBlobStore = MemoryBlobStore()) : BlobStore by bucket {
        @Volatile var gate: CountDownLatch? = null
        @Volatile var failing = false
        val waiting = CountDownLatch(1)

        override fun list(prefix: String): List<String> {
            gate?.let { waiting.countDown(); it.await(10, TimeUnit.SECONDS) }
            if (failing) throw IOException("out of reach")
            return bucket.list(prefix)
        }
    }

    private var now = T
    private val file = MemoryFile()
    private val slow = SlowStore()
    private val buckets = mapOf<String, BlobStore>("my-bucket" to MemoryBlobStore(), "other-bucket" to slow)
    private val threads = Executors.newCachedThreadPool()

    @AfterTest
    fun stop() {
        threads.shutdownNow()
    }

    private fun phone(file: StateFile = this.file, onChange: (PhoneState) -> Unit = {}) =
        Phone(file, { b, _ -> buckets.getValue(b.bucket) }, { now }, onChange)

    /** Desktops see the bucket itself. */
    private fun peer(bucket: String = "my-bucket") = DesktopPeer(buckets + ("other-bucket" to slow.bucket), bucket) { now }

    private fun Phone.poll(id: String): PollResult = onDesktop(id) { d -> poll(d).let { it.desktop to it } }

    private fun Phone.pairWith(peer: DesktopPeer) {
        pair(peer.code())
        peer.accept()
        poll(peer.id)
    }

    private fun <T> Future<T>.result(): T = get(10, TimeUnit.SECONDS)

    @Test
    fun the_open_desktop_and_the_names_survive_a_restart() {
        val phone = phone()
        val (a, b) = peer() to peer()
        phone.pairWith(a)
        phone.pairWith(b)
        assertEquals(b.id, phone.state.current!!.id)
        phone.update { it.opening(a.id) }
        phone.onDesktop(b.id) { it.copy(name = "Tower") to Unit }

        val again = phone()
        assertEquals(a.id, again.state.current!!.id)
        assertEquals("Tower", again.state.desktop(b.id)!!.name)
        assertEquals(phone.fingerprint to phone.state, again.fingerprint to again.state)
        // Only the one that is unpaired goes, and what is left is open.
        again.unpair(a.id)
        assertEquals(listOf(b.id), file.state().desktops.map { it.id })
        assertEquals(b.id, phone().state.current!!.id)
        assertFailsWith<PairingException> { again.poll(a.id) }
    }

    @Test
    fun pairing_adds_a_desktop_or_updates_the_one_with_the_same_key() {
        val phone = phone()
        val (a, b) = peer() to peer()
        phone.pairWith(a)
        a.asks("q3", "Ship it?")
        phone.poll(a.id)
        phone.pairWith(b)
        assertEquals(listOf(a.id, b.id), phone.state.desktops.map { it.id })

        phone.pair(a.code())
        assertEquals(listOf(a.id, b.id), phone.state.desktops.map { it.id })
        assertEquals(a.id, phone.state.current!!.id)
        assertEquals("question:q3", phone.state.current!!.inbox.single().key)

        // A code that does not work changes nothing.
        val before = phone.state
        assertFailsWith<PairingException> { phone.pair(TestDesktop(buckets.getValue("my-bucket"), "AK", "SK").offer) }
        assertEquals(before, phone.state)
        // One without keys gets those that are saved for the bucket, if any.
        val bare = TestDesktop(buckets.getValue("my-bucket")).also { it.publishOffer() }
        phone.pair(bare.offer)
        assertEquals("phone-secret", phone.state.current!!.access.credentials!!.secretKey)
        assertEquals(3, phone.state.desktops.size)
    }

    @Test
    fun an_answer_goes_to_the_desktop_it_was_given_for_after_a_switch() {
        val seen = mutableListOf<PhoneState>()
        val phone = phone { seen += it }
        val slowOne = peer("other-bucket")
        val fast = peer()
        phone.pairWith(slowOne)
        phone.pairWith(fast)
        slowOne.asks("q3", "Of the slow one")
        fast.asks("q3", "Of the fast one")
        phone.update { it.opening(slowOne.id) }

        // A poll of the slow one hangs; the user answers there meanwhile and goes to the other one.
        slow.gate = CountDownLatch(1)
        val poll = threads.submit<PollResult> { phone.poll(slowOne.id) }
        assertTrue(slow.waiting.await(10, TimeUnit.SECONDS))
        val answer = threads.submit { phone.onDesktop(slowOne.id) { send(it, Envelope.reply("t2", "For the slow one")) to Unit } }
        val opened = threads.submit { phone.update { it.opening(fast.id) } }
        opened.result()

        // The other one works as if nothing was the matter.
        assertEquals(1, threads.submit<PollResult> { phone.poll(fast.id) }.result().newItems)
        phone.onDesktop(fast.id) { markRead(it, "question:q3") to Unit }
        assertFalse(poll.isDone || answer.isDone)

        slow.gate!!.countDown()
        slow.gate = null
        poll.result()
        answer.result()
        assertEquals("For the slow one", slowOne.gets().single().body)
        assertTrue(fast.gets().isEmpty())
        val s = phone.state
        assertEquals(fast.id, s.current!!.id)
        assertTrue(s.current!!.items.none { it.outgoing || it.unread })
        val d = s.desktop(slowOne.id)!!
        assertEquals("Of the slow one", d.items.single { it.key == "question:q3" }.envelope().question!!.title)
        assertEquals(1, d.items.count { it.outgoing })
        assertEquals(1, d.unread)
        // Saved, and shown, in the same order.
        assertEquals(s, file.state())
        assertEquals(s, seen.last())
    }

    @Test
    fun one_desktop_that_fails_leaves_the_others_alone() {
        val phone = phone()
        val broken = peer("other-bucket")
        val fine = peer()
        phone.pairWith(broken)
        phone.pairWith(fine)
        fine.asks("q3", "Ship it?")
        val before = phone.state.desktop(broken.id)
        slow.failing = true
        assertFailsWith<IOException> { phone.poll(broken.id) }
        assertEquals(1, phone.poll(fine.id).newItems)
        assertEquals(before, phone.state.desktop(broken.id))
        slow.failing = false
        broken.asks("q3", "Back")
        assertEquals(1, phone.poll(broken.id).newItems)
    }

    @Test
    fun what_runs_for_a_desktop_that_is_unpaired_does_not_bring_it_back() {
        val phone = phone()
        val a = peer("other-bucket")
        val b = peer()
        phone.pairWith(b)
        phone.pairWith(a)
        a.asks("q3", "Ship it?")
        slow.gate = CountDownLatch(1)
        val poll = threads.submit<PollResult> { phone.poll(a.id) }
        assertTrue(slow.waiting.await(10, TimeUnit.SECONDS))
        phone.unpair(a.id) // does not wait for the network
        assertEquals(b.id, phone.state.current!!.id)
        slow.gate!!.countDown()
        slow.gate = null
        poll.result()
        assertEquals(listOf(b.id), phone.state.desktops.map { it.id })
        assertEquals(phone.state, file.state())
    }

    @Test
    fun changes_from_many_threads_are_all_kept() {
        val phone = phone()
        val peers = List(3) { peer() }
        peers.forEach { phone.pairWith(it) }
        val n = 25
        val work = peers.flatMapIndexed { i, p ->
            p.asks("q3", "Of $i")
            List(4) { t ->
                threads.submit {
                    repeat(n) { k ->
                        // As the client does: read, take a while, write.
                        phone.onDesktop(p.id) { d -> Thread.yield(); forgetDraftAction(d, "").copy(items = d.items + note("$i/$t/$k")) to Unit }
                        phone.update { it.opening(peers[(k + t) % 3].id) }
                    }
                }
            } + threads.submit { repeat(5) { phone.poll(p.id) } }
        }
        work.forEach { it.get(60, TimeUnit.SECONDS) }
        peers.forEachIndexed { i, p ->
            val d = phone.state.desktop(p.id)!!
            val notes = d.items.filter { it.key.startsWith("note:") }
            assertEquals(4 * n, notes.map { it.key }.toSet().size)
            assertTrue(notes.all { it.key.startsWith("note:$i/") })
            assertEquals("Of $i", d.items.single { it.key == "question:q3" }.envelope().question!!.title)
        }
        assertEquals(phone.state, file.state())
    }

    private fun note(id: String) = InboxItem("note:$id", true, now, now, "x")

    // Reading and saving

    @Test
    fun the_state_of_the_app_for_one_desktop_is_taken_over() {
        file.bytes = PHONE_STATE_V1.encodeToByteArray()
        val phone = phone()
        val identity = PhoneState.decode(file.bytes!!).identity!!
        assertEquals(identity.key().public.fingerprint(), phone.fingerprint)
        // The file changes with the first change, not by being read.
        assertEquals(PHONE_STATE_V1, file.bytes!!.decodeToString())
        val old = phone.state.current!!
        phone.pairWith(peer())
        assertEquals(old, file.state().desktops.first())
        assertEquals(identity, file.state().identity)
        assertEquals(2, file.state().desktops.size)
    }

    @Test
    fun a_file_that_cannot_be_read_is_not_replaced() {
        for (bad in listOf("{\"version\":3}", "not json", PHONE_STATE_V1.dropLast(100))) {
            val file = MemoryFile(bad.encodeToByteArray())
            assertFailsWith<Exception> { phone(file) }
            assertEquals(bad, file.bytes!!.decodeToString())
            assertNull(file.aside)
            // When the user starts afresh, it is kept.
            file.setAside()
            assertTrue(phone(file).state.desktops.isEmpty())
            assertEquals(bad, file.aside!!.decodeToString())
        }
        assertFailsWith<FormatException> { phone(MemoryFile("{\"version\":3}".encodeToByteArray())) }
        val broken = object : StateFile {
            override fun read() = throw IOException("the key is not in the Keystore")
            override fun write(bytes: ByteArray) = error("written")
            override fun setAside() = error("moved")
        }
        assertFailsWith<IOException> { phone(broken) }
    }

    @Test
    fun a_new_phone_saves_its_identity_at_once() {
        val phone = phone()
        assertEquals(phone.fingerprint, phone().fingerprint)
        assertNotEquals(phone.fingerprint, phone(MemoryFile()).fingerprint)
    }

    /** A message is only deleted from the bucket once it is saved. */
    @Test
    fun what_cannot_be_saved_stays_in_the_bucket() {
        val phone = phone()
        val a = peer()
        phone.pairWith(a)
        a.asks("q3", "Ship it?")
        val before = file.bytes!!
        file.full = true
        assertFailsWith<IOException> { phone.poll(a.id) }
        assertTrue(phone.state.current!!.items.isEmpty())
        assertContentEquals(before, file.bytes)
        file.full = false
        assertEquals(1, phone.poll(a.id).newItems)
    }
}
