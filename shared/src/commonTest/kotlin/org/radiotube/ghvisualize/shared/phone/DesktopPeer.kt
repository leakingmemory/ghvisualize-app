package org.radiotube.ghvisualize.shared.phone

import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.dropbox.Mailbox
import org.radiotube.ghvisualize.shared.dropbox.MemorySeenIdsStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.identity.PublicKey
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.pairing.TestDesktop
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.Question
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys

/**
 * A whole desktop at the other end, for tests with several: it can show a
 * pairing code again, and like the real one it uses the old folder until it
 * accepts the new request (`pairing.rs`, `accept`).
 */
class DesktopPeer(private val buckets: Map<String, BlobStore>, private val bucket: String, private val clock: () -> Long) {
    private val instance = InstanceKey.generate()
    private val seen = MemorySeenIdsStore()
    private var keys = ReceivingKeys.rotate(emptyList(), instance, clock()).first
    private lateinit var shown: TestDesktop
    private var phone: PublicKey? = null
    private var prefix = ""

    /** The bucket it uses now. */
    private var store: BlobStore = buckets.getValue(bucket)

    val id: String = instance.public.fingerprint()

    /** Where it leaves messages now. */
    private val mailbox get() = Mailbox(store, prefix, instance, keys, phone!!, seen)

    /** Show a new pairing code, for a folder in [bucket]. */
    fun code(bucket: String = this.bucket): PairingOffer {
        shown = TestDesktop(buckets.getValue(bucket), "AKIDPHONE", "phone-secret", instance, bucket)
        shown.publishOffer()
        return PairingOffer.fromUri(shown.offer.toUri())
    }

    /** Trust the phone that answered the code. */
    fun accept() {
        val (request, key) = shown.findRequests().single()
        store = shown.store
        store.delete(request)
        phone = key
        prefix = shown.offer.prefix
        mailbox.publishCert()
    }

    private fun rotate() {
        val (next, created) = ReceivingKeys.rotate(keys.keys, instance, clock())
        keys = next
        if (created) mailbox.publishCert()
    }

    fun sends(e: Envelope) {
        rotate()
        mailbox.send(e.encode(), clock())
    }

    fun asks(id: String, title: String) = sends(Envelope(type = Envelope.QUESTION, question = Question(id = id, title = title)))

    /** What the phone sent it. */
    fun gets(): List<Envelope> {
        rotate()
        val delivery = mailbox.receive(clock())
        check(delivery.rejected.isEmpty()) { delivery.rejected }
        return delivery.messages.map { Envelope.decode(it.plaintext) }
    }
}
