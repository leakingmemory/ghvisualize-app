package org.radiotube.ghvisualize.shared.interop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue
import org.radiotube.ghvisualize.shared.dropbox.DirBlobStore
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.phone.Phone
import org.radiotube.ghvisualize.shared.phone.PhoneClient
import org.radiotube.ghvisualize.shared.phone.PollResult
import org.radiotube.ghvisualize.shared.phone.REPOS_ITEM
import org.radiotube.ghvisualize.shared.phone.StateFile
import org.radiotube.ghvisualize.shared.phone.drafts
import org.radiotube.ghvisualize.shared.protocol.ConvKind
import org.radiotube.ghvisualize.shared.protocol.ConvStatus
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus
import org.radiotube.ghvisualize.shared.protocol.REPOS_VECTOR
import org.radiotube.ghvisualize.shared.s3.S3Credentials

/**
 * The phone's steps of a live interop run against the desktop's Rust code,
 * through a folder both use as the bucket (the desktop's `DirStore`). Driven
 * by the xcheck tool (see the README); skipped unless GHV_INTEROP_STEP is set:
 *
 *   xcheck desktop-offer   <store> <work>   # desktop: QR code, key in the store
 *   GHV_INTEROP_STEP=phone-pair  …          # phone: pins the key, drops the request
 *   xcheck desktop-accept  <store> <work>   # desktop: trusts the phone, sends a message
 *   GHV_INTEROP_STEP=phone-poll  …          # phone: sees the acceptance, receives, replies
 *   xcheck desktop-receive <store> <work>   # desktop: opens the reply
 *
 * The repository status, with the desktop's own phone sync (its
 * `phone_sync::tests::interop_step`, steps desktop-offer, desktop-accept,
 * desktop-repos, desktop-sync) in place of xcheck:
 *
 *   GHV_INTEROP_STEP=phone-repos …          # phone: receives the status, checks it
 *
 * Drafts, after desktop-repos and desktop-draft; each run does what the
 * desktop's last sync makes possible (see the README):
 *
 *   GHV_INTEROP_STEP=phone-drafts …         # phone: asks for them, changes, sends and deletes some
 *
 * Each step is about the desktop whose code is in `<work>/offer.uri`. For
 * several desktops, give each a work folder and make the `phone-state.json`
 * in them links to one file:
 *
 *   GHV_INTEROP_STEP=phone-answer …         # phone: answers q1 and replies in t1 (desktop-ask)
 */
class InteropStepTest {
    private val step = System.getenv("GHV_INTEROP_STEP")
    private val storeDir = System.getenv("GHV_INTEROP_STORE")?.let(::File)
    private val workDir = System.getenv("GHV_INTEROP_WORK")?.let(::File)

    /** The app's own holder of the state, saved in `<work>/phone-state.json`. */
    private fun phone() = Phone(
        object : StateFile {
            private val file = File(workDir, "phone-state.json")

            override fun read() = file.takeIf { it.exists() }?.readBytes()

            override fun write(bytes: ByteArray) = file.writeBytes(bytes)

            override fun setAside() = error("not used")
        },
        { _, _ -> DirBlobStore(storeDir!!) },
        { System.currentTimeMillis() / 1000 },
    )

    @Test
    fun phoneStep() {
        assumeTrue(step != null && storeDir != null && workDir != null)
        val phone = phone()
        val offer = PairingOffer.fromUri(File(workDir, "offer.uri").readText())
        val id = offer.fingerprintText()
        fun poll(): PollResult {
            val r = phone.onDesktop(id) { d -> poll(d).let { it.desktop to it } }
            assertEquals(PairingStatus.Paired, r.desktop.pairing.status, r.notice)
            assertTrue(r.rejected.isEmpty() && r.unsent == null, "${r.rejected} ${r.unsent}")
            return r
        }
        fun send(e: Envelope) = phone.onDesktop(id) { send(it, e) to Unit }
        when (step) {
            "phone-pair" -> {
                phone.pair(offer, S3Credentials("unused", "unused"))
                println("phone ${phone.fingerprint} requested pairing; ${phone.state}")
            }
            "phone-poll" -> {
                val r = poll()
                assertTrue(r.newItems > 0)
                r.desktop.items.forEach { println("received: ${it.payload}") }
                send(Envelope.text("hello from the phone"))
            }
            "phone-answer" -> {
                val r = poll()
                println("${r.desktop.label} has ${r.desktop.inbox.map { it.key }}, ${r.desktop.unread} unread")
                val q = r.desktop.inbox.single { it.key == "question:q1" }.envelope().question!!
                send(Envelope.answer(q.id, QuestionStatus.Answered, listOf(q.options.first().label), "for $id"))
                send(Envelope.reply("t1", "for $id"))
            }
            "phone-repos" -> {
                val d = poll().desktop
                val snapshot = d.repoSnapshot() ?: error("no repository status received")
                for (repo in snapshot.repos) {
                    println("repo ${repo.name}: ${repo.openPrs} open, alerts ${repo.alertPrs.map { it.number }}, local ${repo.local}")
                }
                // The desktop's sample (phone_sync.rs, sample_snapshot), sent for real.
                val expected = Envelope.decode(REPOS_VECTOR.encodeToByteArray()).repos!!
                assertEquals(expected.repos, snapshot.repos)
                assertEquals(listOf("o/app"), snapshot.alerts.map { it.name })
                assertTrue(d.inbox.none { it.key == REPOS_ITEM })
            }
            "phone-drafts" -> {
                val d = poll().desktop
                val drafts = d.drafts()
                assertEquals(true, drafts.supported)
                assertEquals(0 to 0, drafts.waiting to drafts.refused, drafts.entries.toString())
                for (e in drafts.entries) println("${e.key}: ${e.draft}")
                fun act(e: Envelope) {
                    assertEquals(null, phone.onDesktop(id) { draftAction(it, e) })
                    println("sent ${e.encode().decodeToString()}")
                }
                val mine = drafts.entries.firstOrNull { it.text == "Written on the phone" }?.draft
                val theirs = drafts.entries.firstOrNull { it.draft != mine }?.draft
                when {
                    drafts.list == null -> println("asked for the drafts")
                    mine != null && theirs != null -> {
                        assertEquals("Changed on the phone ✓", theirs.text)
                        assertEquals(theirs.text, theirs.title)
                        assertEquals(listOf("/home/u/shot.png") to 7L, theirs.attachments to theirs.context!!.pr)
                        assertEquals("/home/u/src/app" to ConvKind.Question, mine.context!!.path to mine.kind)
                        act(Envelope.sendDraft(PhoneClient.newRequest(), theirs))
                        act(Envelope.deleteDraft(PhoneClient.newRequest(), mine))
                    }
                    theirs != null -> {
                        act(Envelope.changeDraft(PhoneClient.newRequest(), theirs.id, theirs.rev, theirs.kind, "Changed on the phone ✓", send = false))
                        act(Envelope.newDraft(PhoneClient.newRequest(), ConvKind.Question, "Written on the phone", "o/app", null, send = false))
                    }
                    else -> {
                        val c = d.inbox.single { it.key.startsWith("conversation:") }.envelope().conversation!!
                        assertEquals(ConvStatus.Open to "Changed on the phone ✓", c.status to c.messages.single().body)
                        println("${c.id} is open, and there are no drafts left")
                    }
                }
            }
            else -> error("unknown step $step")
        }
    }
}
