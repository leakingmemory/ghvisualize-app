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
            else -> error("unknown step $step")
        }
    }
}
