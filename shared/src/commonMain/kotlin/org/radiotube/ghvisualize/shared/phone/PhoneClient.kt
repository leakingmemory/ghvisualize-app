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
    /** New messages for the inbox: the repository status, the drafts and what is finished do not count. */
    val newItems: Int,
    /** Objects that did not verify or were replays (deleted), with why. */
    val rejected: List<String>,
    /** A status line for the user, if any. */
    val notice: String?,
    /** Why what the user did with drafts could still not be sent, if so. */
    val unsent: Exception? = null,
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
            draftOps = emptyList(),
            draftsOfferSeen = null,
        )
    }

    /** Forget the pairing and what came through it; the identity and bucket settings stay. */
    fun unpair(state: PhoneState): PhoneState =
        state.copy(
            pairing = null, seen = SeenIds(), items = emptyList(), publishedKeyId = null,
            draftOps = emptyList(), draftsOfferSeen = null,
        )

    private fun mailbox(state: PhoneState, keys: ReceivingKeys, seen: SeenIdsStore): Mailbox {
        val p = state.pairing ?: throw PairingException("Not paired.")
        return Mailbox(store(state), p.prefix, instanceKey(state), keys, PublicKey.parseLine(p.desktopKey), seen)
    }

    /**
     * Check on the pairing and take new messages: rotates and publishes the
     * receiving key when needed, notices the desktop's acceptance,
     * receives (verifies, de-duplicates, deletes) what waits in the inbox,
     * asks for the drafts when the desktop offers them, and sends what the
     * user did with drafts while there was no connection.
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
        val received = mutableSetOf<String>()
        val delivery = mailbox.receive(now) { message ->
            received += itemKey(message)
            seenStore.state = addReceived(seenStore.state, message, now)
        }
        s = askForDrafts(seenStore.state, mailbox, now)
        val (sent, unsent) = sendDraftOps(s)
        persist(sent)
        return PollResult(sent, sent.inbox.count { it.key in received }, delivery.rejected, null, unsent)
    }

    /**
     * Ask for the drafts if the latest repository status says that the
     * desktop has them for phones but does not send them here. Desktops from
     * before drafts say nothing, and would not understand the question.
     */
    private fun askForDrafts(state: PhoneState, mailbox: Mailbox, now: Long): PhoneState {
        val status = state.items.firstOrNull { it.key == REPOS_ITEM } ?: return state
        if (status.sentAt == state.draftsOfferSeen) return state
        if (status.envelope().draftsOn == false) {
            try {
                mailbox.send(Envelope.draftsOn().encode(), now)
            } catch (_: Exception) {
                return state // the next poll asks
            }
        }
        return state.copy(draftsOfferSeen = status.sentAt)
    }

    /**
     * What the user did with a draft: a message made by [Envelope.newDraft],
     * [Envelope.changeDraft], [Envelope.sendDraft] or [Envelope.deleteDraft].
     * It is saved first and then sent, and kept until the desktop says it is
     * done; the exception, if any, is why it could not be sent now ([poll]
     * tries again). [replaces] is the refused request the user went on from,
     * which is over. One change to a draft at a time: the next one is made to
     * the version that the desktop sends back.
     */
    fun draftAction(state: PhoneState, envelope: Envelope, replaces: String? = null): Pair<PhoneState, Exception?> {
        if (state.pairing?.status != PairingStatus.Paired) throw PairingException("The desktop has not trusted this phone yet.")
        val about = state.draftOps.filter { envelope.conversationId != null && it.envelope().conversationId == envelope.conversationId }
        check(about.none { it.waiting }) { "The desktop has not confirmed your last change to this draft yet." }
        val others = state.draftOps.filter { op ->
            // A text that was refused stays until the user goes on from it or discards it.
            op.request != replaces && op.request != envelope.request && (op !in about || op.envelope().type == Envelope.DRAFT_SAVE)
        }
        val s = state.copy(draftOps = others + DraftOp.of(envelope, clock()))
        persist(s)
        return sendDraftOps(s)
    }

    /** Send the message of [request] again, in case it got lost; the desktop does it once anyway. */
    fun sendDraftActionAgain(state: PhoneState, request: String): Pair<PhoneState, Exception?> =
        sendDraftOps(state.copy(draftOps = state.draftOps.map { if (it.request == request && it.waiting) it.copy(sentAt = null) else it }))

    /** Stop showing [request]; a desktop that has its message still carries it out. */
    fun forgetDraftAction(state: PhoneState, request: String): PhoneState =
        state.copy(draftOps = state.draftOps.filter { it.request != request })

    /** Put what is not in the bucket yet there; stops at the first failure. */
    private fun sendDraftOps(state: PhoneState): Pair<PhoneState, Exception?> {
        var s = state
        val unsent = s.draftOps.filter { it.waiting && it.sentAt == null }
        if (unsent.isEmpty()) return s to null
        try {
            val now = clock()
            val (withKeys, keys) = receivingKeys(s, now)
            s = withKeys
            val mailbox = mailbox(s, keys, NoSeenIds)
            for (op in unsent) {
                mailbox.send(op.payload.encodeToByteArray(), now)
                s = s.copy(draftOps = s.draftOps.map { if (it.request == op.request) it.copy(sentAt = now) else it })
                persist(s)
            }
        } catch (e: Exception) {
            return s to e
        }
        return s to null
    }

    /** Seal [envelope] for the desktop and drop it in its inbox; it is kept as a sent item. */
    fun send(state: PhoneState, envelope: Envelope): PhoneState {
        val now = clock()
        val (s, keys) = receivingKeys(state, now)
        if (s.pairing?.status != PairingStatus.Paired) throw PairingException("The desktop has not trusted this phone yet.")
        val bytes = envelope.encode()
        mailbox(s, keys, NoSeenIds).send(bytes, now)
        val item = InboxItem(
            "sent:${Crypto.randomBytes(8).toHex()}", true, now, now, bytes.decodeToString(), saidBefore = saidBefore(s, envelope),
        )
        return s.copy(items = cap(s.items + item))
    }

    /** See [InboxItem.saidBefore]; null if [envelope] is not a reply. */
    private fun saidBefore(state: PhoneState, envelope: Envelope): Int? {
        if (envelope.type != Envelope.REPLY) return null
        val key = "conversation:${envelope.conversationId}"
        val conversation = state.items.firstOrNull { it.key == key }?.envelope()?.conversation ?: return null
        val underWay = state.inbox.count { it.about == key && it.envelope().body == envelope.body }
        return conversation.timesSaid(envelope.body.orEmpty()) + underWay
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
        /** An id for a new request to the desktop. */
        fun newRequest(): String = Crypto.randomBytes(16).toHex()

        private fun itemKey(received: Received, e: Envelope = Envelope.decode(received.plaintext)): String = when {
            e.type == Envelope.QUESTION && e.question != null -> "question:${e.question.id}"
            e.type == Envelope.CONVERSATION && e.conversation != null -> "conversation:${e.conversation.id}"
            e.type == Envelope.REPOS && e.repos != null -> REPOS_ITEM
            e.type == Envelope.DRAFTS && e.drafts != null -> DRAFTS_ITEM
            else -> "message:${received.messageId.toHex()}"
        }

        /**
         * The item a received message becomes; a question, conversation,
         * repository status or list of drafts replaces its older version.
         * The latter also ends what the desktop did of the user's changes, and
         * a question or conversation confirms what was sent about it.
         */
        fun addReceived(state: PhoneState, received: Received, now: Long): PhoneState {
            val payload = received.plaintext.decodeToString()
            val e = Envelope.decode(received.plaintext)
            val key = itemKey(received, e)
            val old = state.items.firstOrNull { it.key == key }
            if (old != null && old.sentAt > received.sentAt) return state // an older version arrived late
            val item = InboxItem(key, false, received.sentAt, now, payload, unread = key !in VIEW_ITEMS)
            return state.copy(
                items = cap(state.items.filter { it.key != key }.map { if (!it.confirmed && it.about == key) it.settle(old, item) else it } + item),
                draftOps = if (key == DRAFTS_ITEM) DraftOp.settle(state.draftOps, e.drafts!!.done) else state.draftOps,
            )
        }

        private fun cap(items: List<InboxItem>): List<InboxItem> {
            if (items.size <= MAX_ITEMS) return items
            // The desktop does not send the views again unless they change.
            val (views, messages) = items.partition { it.key in VIEW_ITEMS }
            return views + messages.sortedByDescending { it.sentAt }.take(MAX_ITEMS - views.size)
        }
    }
}
