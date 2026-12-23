package org.radiotube.ghvisualize.shared.phone

import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.dropbox.Mailbox
import org.radiotube.ghvisualize.shared.dropbox.Received
import org.radiotube.ghvisualize.shared.dropbox.SeenIds
import org.radiotube.ghvisualize.shared.dropbox.SeenIdsStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.identity.PublicKey
import org.radiotube.ghvisualize.shared.pairing.Pairing
import org.radiotube.ghvisualize.shared.pairing.PairingException
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.sealed.KemCert
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.wire.toHex

/** What one [PhoneClient.poll] did. */
class PollResult(
    val state: PhoneState,
    val newItems: Int,
    /** Objects that did not verify or were replays (deleted), with why. */
    val rejected: List<String>,
    /** A status line for the user, if any. */
    val notice: String?,
)

/** Kept at most; the oldest go first. */
const val MAX_ITEMS = 500

/**
 * The phone's side of ghvisualize's drop-box: pairing from a scanned code,
 * keeping its receiving keys rotated and published, taking messages from
 * its inbox, and sending answers.
 *
 * Calls block (network); [persist] is called with the state whenever it
 * must be saved before the bucket changes (accepted message ids before the
 * message is deleted), so a crash cannot let a replay in or lose a message.
 */
class PhoneClient(
    private val storeFor: (BucketSettings, S3Credentials) -> BlobStore,
    private val clock: () -> Long,
    private val persist: (PhoneState) -> Unit = {},
) {
    fun withIdentity(state: PhoneState): PhoneState =
        if (state.identity != null) state else state.copy(identity = StoredIdentity.of(InstanceKey.generate()))

    fun instanceKey(state: PhoneState): InstanceKey =
        (state.identity ?: throw IllegalStateException("no instance key yet")).key()

    /** The phone's fingerprint, for comparing with what the desktop shows. */
    fun fingerprint(state: PhoneState): String = instanceKey(state).public.fingerprint()

    /** The receiving keys, rotated if due; drops stored keys that are not this instance's. */
    fun receivingKeys(state: PhoneState, now: Long): Pair<PhoneState, ReceivingKeys> {
        val me = instanceKey(state)
        val stored = state.receivingKeys.mapNotNull { s ->
            runCatching { s.key() }.getOrNull()?.takeIf { it.belongsTo(me.public) }
        }
        val (keys, created) = ReceivingKeys.rotate(stored, me, now)
        val changed = created || keys.keys.size != state.receivingKeys.size
        val next = if (changed) state.copy(receivingKeys = keys.keys.map { StoredReceivingKey.of(it) }) else state
        return next to keys
    }

    fun store(state: PhoneState): BlobStore {
        val creds = state.credentials ?: throw PairingException("No bucket keys: enter them in Settings.")
        return storeFor(state.bucket, creds.credentials())
    }

    /**
     * Answer a scanned pairing code: pin the desktop's key (checked against
     * the code's fingerprint), drop the pairing request, and publish this
     * phone's receiving key. Bucket keys come from the code if it carries
     * them, else from [credentials], else from the saved settings.
     */
    fun pair(state: PhoneState, offer: PairingOffer, credentials: S3Credentials? = null): PhoneState {
        val creds = offer.phoneCredentials ?: credentials ?: state.credentials?.credentials()
            ?: throw PairingException("The code carries no bucket keys: enter this phone's keys in Settings first.")
        val now = clock()
        val bucket = offer.bucketSettings
        val store = storeFor(bucket, creds)
        val desktop = Pairing.fetchDesktopKey(store, offer)
        var s = withIdentity(state)
        val me = instanceKey(s)
        val (withKeys, keys) = receivingKeys(s, now)
        s = withKeys
        Pairing.makeRequest(store, offer, me)
        val mailbox = Mailbox(store, offer.prefix, me, keys, desktop, NoSeenIds)
        mailbox.publishCert()
        return s.copy(
            bucket = bucket,
            credentials = StoredCredentials(creds.accessKey, creds.secretKey),
            publishedKeyId = keys.current.keyId().toHex(),
            pairing = PairingState(
                prefix = mailbox.prefix,
                desktopKey = desktop.toLine().trim(),
                desktopFingerprint = desktop.fingerprint(),
                requestObject = offer.requestObject(me.public),
                status = PairingStatus.Requested,
                requestedAt = now,
            ),
            seen = SeenIds(),
            items = emptyList(),
        )
    }

    /** Forget the pairing and what came through it; the identity and bucket settings stay. */
    fun unpair(state: PhoneState): PhoneState =
        state.copy(pairing = null, seen = SeenIds(), items = emptyList(), publishedKeyId = null)

    private fun mailbox(state: PhoneState, keys: ReceivingKeys, seen: SeenIdsStore): Mailbox {
        val p = state.pairing ?: throw PairingException("Not paired.")
        return Mailbox(store(state), p.prefix, instanceKey(state), keys, PublicKey.parseLine(p.desktopKey), seen)
    }

    /**
     * Check on the pairing and take new messages: rotates and publishes the
     * receiving key when needed, notices the desktop's acceptance, and
     * receives (verifies, de-duplicates, deletes) what waits in the inbox.
     */
    fun poll(state: PhoneState): PollResult {
        val pairing = state.pairing ?: return PollResult(state, 0, emptyList(), null)
        val now = clock()
        var (s, keys) = receivingKeys(state, now)
        val seenStore = StateSeenIds(s)
        val store = store(s)
        val mailbox = Mailbox(store, pairing.prefix, instanceKey(s), keys, PublicKey.parseLine(pairing.desktopKey), seenStore)
        val keyId = keys.current.keyId().toHex()
        if (s.publishedKeyId != keyId) {
            mailbox.publishCert()
            s = s.copy(publishedKeyId = keyId)
        }
        if (pairing.status == PairingStatus.Requested) {
            val cert = mailbox.peerCertBytes()
            if (cert == null) {
                val notice = if (store.get(pairing.requestObject) != null) {
                    "Waiting for the desktop to trust this phone."
                } else {
                    "The desktop removed this phone's request without trusting it. Pair again if it was rejected."
                }
                persist(s)
                return PollResult(s, 0, emptyList(), notice)
            }
            KemCert.fromBytes(cert).verify(PublicKey.parseLine(pairing.desktopKey), now)
            s = s.copy(pairing = pairing.copy(status = PairingStatus.Paired, pairedAt = now))
        }
        seenStore.state = s
        persist(s)
        val delivery = mailbox.receive(now) { received -> seenStore.state = addReceived(seenStore.state, received, now) }
        s = seenStore.state
        persist(s)
        return PollResult(s, delivery.messages.size, delivery.rejected, null)
    }

    /** Seal [envelope] for the desktop and drop it in its inbox; it is kept as a sent item. */
    fun send(state: PhoneState, envelope: Envelope): PhoneState {
        val now = clock()
        val (s, keys) = receivingKeys(state, now)
        if (s.pairing?.status != PairingStatus.Paired) throw PairingException("The desktop has not trusted this phone yet.")
        val bytes = envelope.encode()
        mailbox(s, keys, NoSeenIds).send(bytes, now)
        val item = InboxItem("sent:${Crypto.randomBytes(8).toHex()}", true, now, now, bytes.decodeToString())
        return s.copy(items = cap(s.items + item))
    }

    /** Writes, lists, reads and deletes a test object (in the pairing's folder when paired). */
    fun testConnection(state: PhoneState): String {
        val store = store(state)
        val prefix = state.pairing?.prefix ?: "ghvisualize"
        val key = "$prefix/connection-test-${Crypto.randomBytes(8).toHex()}"
        store.put(key, "ok".encodeToByteArray())
        val listed = key in store.list("$prefix/connection-test-")
        val read = store.get(key)?.decodeToString() == "ok"
        store.delete(key)
        return if (listed && read) {
            "The bucket works: write, list, read and delete succeeded."
        } else {
            "The bucket answered, but the test object did not come back."
        }
    }

    fun markRead(state: PhoneState, key: String): PhoneState =
        state.copy(items = state.items.map { if (it.key == key && it.unread) it.copy(unread = false) else it })

    /** Keeps the seen ids in the state, saving the state (with the messages so far) each time. */
    private inner class StateSeenIds(var state: PhoneState) : SeenIdsStore {
        override fun load(): SeenIds = state.seen

        override fun save(ids: SeenIds) {
            state = state.copy(seen = ids)
            persist(state)
        }
    }

    private object NoSeenIds : SeenIdsStore {
        override fun load() = SeenIds()

        override fun save(ids: SeenIds) {}
    }

    companion object {
        /**
         * The item a received message becomes; a question, conversation or
         * repository status replaces its older version.
         */
        fun addReceived(state: PhoneState, received: Received, now: Long): PhoneState {
            val payload = received.plaintext.decodeToString()
            val e = Envelope.decode(received.plaintext)
            val key = when {
                e.type == Envelope.QUESTION && e.question != null -> "question:${e.question.id}"
                e.type == Envelope.CONVERSATION && e.conversation != null -> "conversation:${e.conversation.id}"
                e.type == Envelope.REPOS && e.repos != null -> REPOS_ITEM
                else -> "message:${received.messageId.toHex()}"
            }
            val old = state.items.firstOrNull { it.key == key }
            if (old != null && old.sentAt > received.sentAt) return state // an older version arrived late
            // The repository status is a view, not a message to read.
            val item = InboxItem(key, false, received.sentAt, now, payload, unread = key != REPOS_ITEM)
            return state.copy(items = cap(state.items.filter { it.key != key } + item))
        }

        private fun cap(items: List<InboxItem>): List<InboxItem> =
            if (items.size <= MAX_ITEMS) items else items.sortedByDescending { it.sentAt }.take(MAX_ITEMS)
    }
}
