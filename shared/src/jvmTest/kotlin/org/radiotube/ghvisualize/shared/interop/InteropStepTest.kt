package org.radiotube.ghvisualize.shared.interop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue
import org.radiotube.ghvisualize.shared.dropbox.DirBlobStore
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.phone.PhoneClient
import org.radiotube.ghvisualize.shared.phone.PhoneState
import org.radiotube.ghvisualize.shared.phone.REPOS_ITEM
import org.radiotube.ghvisualize.shared.phone.drafts
import org.radiotube.ghvisualize.shared.protocol.ConvKind
import org.radiotube.ghvisualize.shared.protocol.ConvStatus
import org.radiotube.ghvisualize.shared.protocol.Envelope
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
 */
class InteropStepTest {
    private val step = System.getenv("GHV_INTEROP_STEP")
    private val storeDir = System.getenv("GHV_INTEROP_STORE")?.let(::File)
    private val workDir = System.getenv("GHV_INTEROP_WORK")?.let(::File)

    private fun client() = PhoneClient({ _, _ -> DirBlobStore(storeDir!!) }, { System.currentTimeMillis() / 1000 })

    private val stateFile get() = File(workDir, "phone-state.json")

    @Test
    fun phoneStep() {
        assumeTrue(step != null && storeDir != null && workDir != null)
        when (step) {
            "phone-pair" -> {
                val offer = PairingOffer.fromUri(File(workDir, "offer.uri").readText())
                val s = client().pair(PhoneState(), offer, S3Credentials("unused", "unused"))
                stateFile.writeBytes(s.encode())
                println("phone ${client().fingerprint(s)} requested pairing")
            }
            "phone-poll" -> {
                val r = client().poll(PhoneState.decode(stateFile.readBytes()))
                assertEquals(PairingStatus.Paired, r.state.pairing!!.status, r.notice)
                assertTrue(r.rejected.isEmpty(), r.rejected.toString())
                assertTrue(r.newItems > 0)
                r.state.items.forEach { println("received: ${it.payload}") }
                val s = client().send(r.state, Envelope.text("hello from the phone"))
                stateFile.writeBytes(s.encode())
            }
            "phone-repos" -> {
                val r = client().poll(PhoneState.decode(stateFile.readBytes()))
                assertEquals(PairingStatus.Paired, r.state.pairing!!.status, r.notice)
                assertTrue(r.rejected.isEmpty(), r.rejected.toString())
                val snapshot = r.state.repoSnapshot() ?: error("no repository status received")
                for (repo in snapshot.repos) {
                    println("repo ${repo.name}: ${repo.openPrs} open, alerts ${repo.alertPrs.map { it.number }}, local ${repo.local}")
                }
                // The desktop's sample (phone_sync.rs, sample_snapshot), sent for real.
                val expected = Envelope.decode(REPOS_VECTOR.encodeToByteArray()).repos!!
                assertEquals(expected.repos, snapshot.repos)
                assertEquals(listOf("o/app"), snapshot.alerts.map { it.name })
                assertTrue(r.state.inbox.none { it.key == REPOS_ITEM })
                stateFile.writeBytes(r.state.encode())
            }
            "phone-drafts" -> {
                val r = client().poll(PhoneState.decode(stateFile.readBytes()))
                assertTrue(r.rejected.isEmpty() && r.unsent == null, "${r.rejected} ${r.unsent}")
                var s = r.state
                val drafts = s.drafts()
                assertEquals(true, drafts.supported)
                assertEquals(0 to 0, drafts.waiting to drafts.refused, drafts.entries.toString())
                for (d in drafts.entries) println("${d.key}: ${d.draft}")
                fun act(e: Envelope) {
                    val (next, unsent) = client().draftAction(s, e)
                    assertEquals(null, unsent)
                    s = next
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
                        val c = s.inbox.single { it.key.startsWith("conversation:") }.envelope().conversation!!
                        assertEquals(ConvStatus.Open to "Changed on the phone ✓", c.status to c.messages.single().body)
                        println("${c.id} is open, and there are no drafts left")
                    }
                }
                stateFile.writeBytes(s.encode())
            }
            else -> error("unknown step $step")
        }
    }
}
