package org.radiotube.ghvisualize.shared.phone

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.dropbox.Mailbox
import org.radiotube.ghvisualize.shared.dropbox.MemoryBlobStore
import org.radiotube.ghvisualize.shared.dropbox.MemorySeenIdsStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.pairing.PairingException
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.pairing.TestDesktop
import org.radiotube.ghvisualize.shared.protocol.ConvKind
import org.radiotube.ghvisualize.shared.protocol.Conversation
import org.radiotube.ghvisualize.shared.protocol.DoneRequest
import org.radiotube.ghvisualize.shared.protocol.Draft
import org.radiotube.ghvisualize.shared.protocol.DraftList
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.RepoSnapshot
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.sealed.T

class PhoneDraftsTest {
    private class Offline : Exception("no connection")

    /** The bucket as the phone reaches it: puts fail when [offline], or fail after they arrived when [lossy]. */
    private class PhoneStore(val bucket: BlobStore) : BlobStore by bucket {
        var offline = false
        var lossy = false

        override fun put(key: String, data: ByteArray) {
            if (offline) throw Offline()
            bucket.put(key, data)
            if (lossy) throw Offline()
        }
    }

    private var now = T
    private val bucket = MemoryBlobStore()
    private val store = PhoneStore(bucket)
    private var saved: Desktop? = null
    private val me = InstanceKey.generate()
    private val client = PhoneClient(me, { _, _ -> store }, { now }, { saved = it })
    private lateinit var desktop: Mailbox

    /** A phone that a desktop trusts. */
    private fun paired(): Desktop {
        val d = TestDesktop(bucket, "AKIDPHONE", "phone-secret")
        d.publishOffer()
        val s = client.pair(null, PairingOffer.fromUri(d.offer.toUri()))
        assertFailsWith<PairingException> { client.draftAction(s, new("too early")) }
        val keys = ReceivingKeys.rotate(emptyList(), d.instance, now).first
        desktop = Mailbox(bucket, d.offer.prefix, d.instance, keys, me.public, MemorySeenIdsStore())
        desktop.publishCert()
        return client.poll(s).desktop
    }

    private fun new(text: String, send: Boolean = false) = Envelope.newDraft(PhoneClient.newRequest(), ConvKind.Task, text, null, null, send)

    private fun status(draftsOn: Boolean?) = Envelope(type = Envelope.REPOS, repos = RepoSnapshot(), draftsOn = draftsOn)

    private fun desktopSends(e: Envelope) {
        now += 1
        desktop.send(e.encode(), now)
    }

    /** The desktop's list, as after handling the requests [done]. */
    private fun desktopHas(vararg drafts: Draft, done: List<DoneRequest> = emptyList()) =
        desktopSends(Envelope(type = Envelope.DRAFTS, drafts = DraftList(drafts.toList(), 0, done)))

    private fun desktopGets(): List<Envelope> = desktop.receive(now).messages.map { Envelope.decode(it.plaintext) }

    /** A phone that has the draft t1 from the desktop. */
    private fun withDraft(draft: Draft = T1): Desktop {
        val s = paired()
        desktopSends(status(true))
        desktopHas(draft)
        return client.poll(s).desktop
    }

    private fun Drafts.single() = entries.single()

    @Test
    fun it_asks_for_the_drafts_once_the_desktop_offers_them() {
        var s = paired()
        assertNull(s.drafts().supported)

        // A desktop from before drafts would refuse the question.
        desktopSends(status(null))
        s = client.poll(s).desktop
        assertTrue(desktopGets().isEmpty())
        assertEquals(false, s.drafts().supported)
        assertNull(s.drafts().list)

        // The desktop is updated. The question does not get through at first.
        desktopSends(status(false))
        store.offline = true
        s = client.poll(s).desktop
        assertTrue(desktopGets().isEmpty())
        store.offline = false
        s = client.poll(s).desktop
        assertEquals(listOf(Envelope.draftsOn()), desktopGets())
        assertEquals(true, s.drafts().supported)
        assertNull(s.drafts().list)

        // Once for each offer: the desktop offers them again if it forgot.
        s = client.poll(s).desktop
        assertTrue(desktopGets().isEmpty())
        desktopSends(status(true))
        s = client.poll(s).desktop
        assertTrue(desktopGets().isEmpty())
        desktopSends(status(false))
        s = client.poll(s).desktop
        assertEquals(1, desktopGets().size)

        desktopHas(T1)
        val r = client.poll(s)
        assertEquals(0, r.newItems)
        assertEquals(T1, r.desktop.drafts().single().draft)

        // Put back to a version without drafts: what the phone has is outdated.
        desktopSends(status(null))
        val old = client.poll(r.desktop).desktop.drafts()
        assertEquals(false to 0, old.supported to old.entries.size)
    }

    @Test
    fun an_offer_that_came_before_the_app_was_updated_is_answered() {
        // Saved without the fields for drafts.
        var s = paired()
        desktopSends(status(false))
        s = client.poll(s).desktop
        desktopGets()
        val before = PhoneState(desktops = listOf(s.copy(draftsOfferSeen = null))).encode().decodeToString()
            .replace(",\"draftOps\":[]", "").replace(",\"draftsOfferSeen\":null", "")
        assertFalse("draftOps" in before || "draftsOfferSeen" in before)
        client.poll(PhoneState.decode(before.encodeToByteArray()).current!!)
        assertEquals(listOf(Envelope.draftsOn()), desktopGets())
    }

    @Test
    fun the_newest_list_replaces_the_drafts_and_is_no_message_to_read() {
        var s = withDraft()
        assertTrue(s.inbox.isEmpty() && s.items.none { it.unread })
        // Changed there, then sent: it comes back as a conversation, not a draft.
        desktopHas(T1.copy(rev = "r2", text = "Two"), Draft("t2", "r1"))
        s = client.poll(s).desktop
        assertEquals(listOf("Two", ""), s.drafts().entries.map { it.text })
        desktopSends(Envelope(type = Envelope.CONVERSATION, conversation = Conversation(id = "t1", title = "Two")))
        desktopHas(Draft("t2", "r1"))
        s = client.poll(s).desktop
        assertEquals(listOf("t2"), s.drafts().entries.map { it.key })
        assertEquals(listOf("conversation:t1"), s.inbox.map { it.key })

        // An older list arriving late changes nothing.
        desktop.send(Envelope(type = Envelope.DRAFTS, drafts = DraftList(listOf(T1))).encode(), now - 1)
        s = client.poll(s).desktop
        assertEquals(listOf("t2"), s.drafts().entries.map { it.key })

        // Many newer messages do not push the list out: it only comes again when it changes.
        val full = s.copy(items = s.items + List(MAX_ITEMS) { InboxItem("message:$it", false, now + 10, now + 10, "x") })
        desktopSends(Envelope.text("one more"))
        val after = client.poll(full).desktop
        assertEquals(MAX_ITEMS, after.items.size)
        assertEquals(1, after.drafts().entries.size)
        val state = PhoneState(desktops = listOf(after))
        assertEquals(state, PhoneState.decode(state.encode()))
    }

    @Test
    fun a_draft_written_offline_is_kept_and_sent_later() {
        var s = paired()
        desktopSends(status(true))
        desktopHas()
        s = client.poll(s).desktop
        store.offline = true
        val e = new("Fix it\nand test it")
        val (kept, why) = client.draftAction(s, e)
        assertIs<Offline>(why)
        // On the phone's disk already, and plainly not on the desktop.
        assertEquals(kept, saved)
        val entry = kept.drafts().single()
        assertTrue(entry.waiting && entry.draft == null && entry.op!!.sentAt == null)
        assertEquals("Fix it" to ConvKind.Task, entry.title to entry.kind)
        assertEquals(entry, kept.drafts().find(e.request!!))
        assertTrue(kept.inbox.isEmpty())

        // Polls try again; the status says that it is still here.
        var r = client.poll(kept)
        assertIs<Offline>(r.unsent)
        assertEquals(kept.draftOps, r.desktop.draftOps)
        store.offline = false
        now += 60
        r = client.poll(r.desktop)
        assertNull(r.unsent)
        assertEquals(now, r.desktop.draftOps.single().sentAt)
        assertEquals(listOf(e), desktopGets())
        // Sent, but still not shown as done.
        assertTrue(r.desktop.drafts().single().waiting)
        client.poll(r.desktop)
        assertTrue(desktopGets().isEmpty())

        // The desktop did it.
        desktopHas(Draft("t4", "r1", ConvKind.Task, "Fix it", text = "Fix it\nand test it"), done = listOf(DoneRequest(e.request)))
        s = client.poll(r.desktop).desktop
        assertTrue(s.draftOps.isEmpty())
        assertEquals("t4", s.drafts().single().key)
        assertFalse(s.drafts().single().waiting)
    }

    /** The desktop makes one draft of two messages with one request id. */
    @Test
    fun sending_again_repeats_the_same_request() {
        val s = paired()
        store.lossy = true // the message arrives, the answer does not
        val e = new("Once")
        val (kept, why) = client.draftAction(s, e)
        assertIs<Offline>(why)
        store.lossy = false
        val sent = client.poll(kept).desktop
        val (again, none) = client.sendDraftActionAgain(sent, e.request!!)
        assertNull(none)
        assertEquals(listOf(e, e, e), desktopGets())
        assertEquals(1, again.draftOps.size)
        // A second press of the button is the same request, too.
        assertEquals(1, client.draftAction(again, e).first.draftOps.size)

        // Given up: gone here (a desktop that has it still does it).
        val gone = client.forgetDraftAction(again, e.request)
        assertTrue(gone.drafts().entries.isEmpty())
        assertTrue(client.sendDraftActionAgain(gone, e.request).first.draftOps.isEmpty())
    }

    @Test
    fun a_change_shows_until_the_desktop_made_it() {
        var s = withDraft()
        val e = Envelope.changeDraft(PhoneClient.newRequest(), "t1", "r1", ConvKind.Question, "Why?", send = false)
        s = client.draftAction(s, e).first
        val entry = s.drafts().single()
        assertEquals("t1" to T1, entry.key to entry.draft)
        assertEquals("Why?" to ConvKind.Question, entry.text to entry.kind)
        assertEquals("The parser", entry.title) // the user's own title
        assertEquals(1, s.drafts().waiting)
        // One change at a time: the next one is to the version that comes back.
        assertFailsWith<IllegalStateException> { client.draftAction(s, Envelope.sendDraft(PhoneClient.newRequest(), T1)) }
        assertEquals("r1", desktopGets().single().rev)

        val done = listOf(DoneRequest(e.request!!))
        desktopHas(T1.copy(rev = "r2", kind = ConvKind.Question, text = "Why?"), done = done)
        s = client.poll(s).desktop
        assertNull(s.drafts().single().op)

        // Sent: over with a list without it.
        val send = Envelope.sendDraft(PhoneClient.newRequest(), s.drafts().single().draft!!)
        s = client.draftAction(s, send).first
        assertEquals("r2", desktopGets().single().rev)
        assertNull(s.drafts().single().written)
        assertEquals("Why?", s.drafts().single().text)
        desktopHas(done = done + DoneRequest(send.request!!))
        s = client.poll(s).desktop
        assertTrue(s.drafts().entries.isEmpty() && s.draftOps.isEmpty())
    }

    @Test
    fun what_the_desktop_refuses_is_not_lost() {
        var s = withDraft()
        val e = Envelope.changeDraft(PhoneClient.newRequest(), "t1", "r1", ConvKind.Task, "Mine", send = true)
        s = client.draftAction(s, e).first
        // Changed on the desktop meanwhile.
        val theirs = T1.copy(rev = "r2", text = "Theirs")
        val refused = DoneRequest(e.request!!, "changed meanwhile.")
        desktopHas(theirs, done = listOf(refused))
        s = client.poll(s).desktop
        var entry = s.drafts().single()
        assertEquals("changed meanwhile.", entry.op!!.refused)
        assertFalse(entry.waiting)
        assertEquals("Mine" to "Theirs", entry.written!!.body to entry.draft!!.text)
        // It is not sent again by itself.
        desktopGets()
        assertNull(client.poll(s).unsent)
        assertTrue(client.sendDraftActionAgain(s, e.request).first.draftOps.single().refused != null)
        assertTrue(desktopGets().isEmpty())

        // Deleting theirs does not throw away mine.
        val delete = Envelope.deleteDraft(PhoneClient.newRequest(), theirs)
        val deleting = client.draftAction(s, delete).first
        assertEquals(listOf(null, "Mine"), deleting.drafts().entries.map { it.written?.body })
        desktopHas(done = listOf(refused, DoneRequest(delete.request!!)))
        entry = client.poll(deleting).desktop.drafts().single()
        assertEquals(null to "Mine", entry.draft to entry.text)
        assertNotNull(client.poll(deleting).desktop.drafts().find("t1"))

        // Going on from it replaces it, and is a change to their version.
        val next = Envelope.changeDraft(PhoneClient.newRequest(), "t1", "r2", ConvKind.Task, "Both", send = false)
        s = client.draftAction(s, next, replaces = e.request).first
        assertEquals("Both", s.drafts().single().text)
        assertEquals(listOf(next.request), s.draftOps.map { it.request })
    }

    @Test
    fun unpairing_forgets_the_drafts() {
        val s = client.draftAction(withDraft(), new("Mine")).first
        assertEquals(2, s.drafts().entries.size)
        val u = PhoneState().paired(s).unpaired(s.id)
        assertTrue(u.desktops.isEmpty())
    }

    private companion object {
        val T1 = Draft("t1", "r1", ConvKind.Task, "The parser", text = "Rewrite it", attachments = listOf("/a/shot.png"))
    }
}
