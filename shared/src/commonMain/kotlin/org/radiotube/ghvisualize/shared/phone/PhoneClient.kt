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
import org.radiotube.ghvisualize.shared.sealed.KEEP_FOR
import org.radiotube.ghvisualize.shared.sealed.KemCert
import org.radiotube.ghvisualize.shared.sealed.NEEDED_FOR
import org.radiotube.ghvisualize.shared.sealed.ReceivingKey
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.wire.toHex

/** What one [PhoneClient.poll] did. */
class PollResult(
    val desktop: Desktop,
    /** New messages for the inbox: the repository status, the drafts and what is finished do not count. */
    val newItems: Int,
    /** Objects that did not verify or were replays (deleted), with why. */
    val rejected: List<String>,
    /** A status line for the user, if any. */
    val notice: String?,
    /** Why what the user did with drafts could still not be sent, if so. */
    val unsent: Exception? = null,
)

/** Kept at most for each desktop; the oldest go first. */
const val MAX_ITEMS = 500

/** After it accepted a new pairing, a sync the desktop began before that may still use the old folder; this long at most. */
private const val SYNC_ENDS_AFTER = 600L

/**
 * The phone's side of ghvisualize's drop-box: pairing from a scanned code,
 * keeping its receiving keys rotated and published, taking messages from
 * its inbox, and sending answers.
 *
 * Each call is about one [Desktop] and returns it as it is after that; it
 * knows of no other one. Calls block (network); [persist] is called with the
 * desktop whenever it must be saved before the bucket changes (accepted
 * message ids before the message is deleted), so a crash cannot let a replay
 * in or lose a message.
 */
class PhoneClient(
    /** The phone's instance key: the same for all desktops. */
    private val me: InstanceKey,
    private val storeFor: (BucketSettings, S3Credentials) -> BlobStore,
    private val clock: () -> Long,
    private val persist: (Desktop) -> Unit = {},
) {
    /** The phone's fingerprint, for comparing with what the desktop shows. */
    val fingerprint: String get() = me.public.fingerprint()

    /**
     * The receiving keys, rotated if due; drops stored keys that are not this
     * instance's, and those that no message can come for any more. ([poll]
     * drops old ones sooner, once it took what was waiting.)
     */
    fun receivingKeys(desktop: Desktop, now: Long): Pair<Desktop, ReceivingKeys> {
        val stored = desktop.receivingKeys.mapNotNull { s ->
            runCatching { s.key() }.getOrNull()?.takeIf { it.belongsTo(me.public) }
        }
        val (keys, created) = ReceivingKeys.rotate(stored, me, now, NEEDED_FOR)
        val changed = created || keys.keys.size != desktop.receivingKeys.size
        return (if (changed) desktop.with(keys.keys) else desktop) to keys
    }

    private fun Desktop.with(keys: List<ReceivingKey>) = copy(receivingKeys = keys.map { StoredReceivingKey.of(it) })

    private fun store(access: BucketAccess): BlobStore {
        val creds = access.credentials ?: throw PairingException("No bucket keys: enter them in Settings.")
        return storeFor(access.bucket, creds.credentials())
    }

    /**
     * Answer a scanned pairing code: pin the desktop's key (checked against
     * the code's fingerprint), drop the pairing request, and publish this
     * phone's receiving key. Bucket keys come from the code if it carries
     * them, else from [credentials].
     *
     * With a desktop that is [known] already (the same key), what came from it
     * stays: it does not send again what it sent this phone before. The ids
     * of accepted messages stay too, so that nothing old can be replayed into
     * the new folder. What the user did with drafts and is not confirmed is
     * sent again; the desktop does it once.
     */
    fun pair(known: Desktop?, offer: PairingOffer, credentials: S3Credentials? = null): Desktop {
        val creds = offer.phoneCredentials ?: credentials
            ?: throw PairingException("The code carries no bucket keys: enter this phone's keys.")
        val now = clock()
        val access = BucketAccess(offer.bucketSettings, StoredCredentials(creds.accessKey, creds.secretKey))
        val store = store(access)
        val key = Pairing.fetchDesktopKey(store, offer)
        check(known == null || known.id == key.fingerprint()) { "another desktop" }
        Pairing.makeRequest(store, offer, me)
        val pairing = PairingState(
            prefix = offer.prefix.trim('/'),
            desktopKey = key.toLine().trim(),
            desktopFingerprint = key.fingerprint(),
            requestObject = offer.requestObject(me.public),
            status = PairingStatus.Requested,
            requestedAt = now,
        )
        val desktop = if (known == null) {
            Desktop(pairing, access)
        } else {
            val before = if (known.pairing.status == PairingStatus.Paired) Folder(known.access, known.pairing.prefix) else known.previous
            known.copy(
                pairing = pairing,
                access = access,
                previous = before?.takeIf { it.prefix != pairing.prefix || it.access.bucket != access.bucket },
                draftOps = known.draftOps.map { if (it.waiting) it.copy(sentAt = null) else it },
            )
        }
        val (d, keys) = receivingKeys(desktop, now)
        mailbox(access, d, keys, NoSeenIds).publishCert()
        return d.copy(publishedKeyId = keys.current.keyId().toHex())
    }

    /** The mailbox shared with [desktop], in its folder or another one. */
    private fun mailbox(access: BucketAccess, desktop: Desktop, keys: ReceivingKeys, seen: SeenIdsStore, prefix: String = desktop.pairing.prefix) =
        Mailbox(store(access), prefix, me, keys, PublicKey.parseLine(desktop.pairing.desktopKey), seen)

    /**
     * Check on the pairing and take new messages: rotates and publishes the
     * receiving key when needed, notices the desktop's acceptance,
     * receives (verifies, de-duplicates, deletes) what waits in the inbox,
     * asks for the drafts when the desktop offers them, and sends what the
     * user did with drafts while there was no connection.
     */
    fun poll(desktop: Desktop): PollResult {
        val now = clock()
        var (d, keys) = receivingKeys(desktop, now)
        val kept = DesktopSeenIds(d)
        val mailbox = mailbox(d.access, d, keys, kept)
        val keyId = keys.current.keyId().toHex()
        if (d.publishedKeyId != keyId) {
            mailbox.publishCert()
            d = d.copy(publishedKeyId = keyId)
        }
        var notice: String? = null
        val pairing = d.pairing
        if (pairing.status == PairingStatus.Requested) {
            val cert = mailbox.peerCertBytes()
            if (cert != null) {
                KemCert.fromBytes(cert).verify(PublicKey.parseLine(pairing.desktopKey), now)
                d = d.copy(pairing = pairing.copy(status = PairingStatus.Paired, pairedAt = now))
            } else {
                notice = if (store(d.access).get(pairing.requestObject) != null) {
                    "Waiting for the desktop to trust this phone."
                } else {
                    "The desktop removed this phone's request without trusting it. Pair again if it was rejected."
                }
            }
        }
        kept.desktop = d
        persist(d)
        val received = mutableSetOf<String>()
        val rejected = mutableListOf<String>()
        fun take(from: Mailbox) {
            rejected += from.receive(now) { message ->
                received += itemKey(message)
                kept.desktop = addReceived(kept.desktop, message, now)
            }.rejected
        }
        d.previous?.let { old ->
            try {
                val before = mailbox(old.access, d, keys, kept, old.prefix)
                take(before)
                if (d.pairing.pairedAt != null) before.moveUntaken(mailbox)
            } catch (_: Exception) {
                // Out of reach: that may be why they were paired again.
            }
            val pairedAt = d.pairing.pairedAt
            if (pairedAt != null && now - pairedAt >= SYNC_ENDS_AFTER) kept.desktop = kept.desktop.copy(previous = null)
        }
        var unsent: Exception? = null
        if (notice == null) {
            take(mailbox)
            // Now nothing waits for the old keys.
            val needed = keys.keys.filter { now - it.cert.created <= KEEP_FOR }
            if (needed.size != keys.keys.size && kept.desktop.previous == null) kept.desktop = kept.desktop.with(needed)
            val (sent, why) = sendDraftOps(askForDrafts(kept.desktop, mailbox, now))
            kept.desktop = sent
            unsent = why
        }
        d = kept.desktop
        persist(d)
        return PollResult(d, d.inbox.count { it.key in received }, rejected, notice, unsent)
    }

    /**
     * Ask for the drafts if the latest repository status says that the
     * desktop has them for phones but does not send them here. Desktops from
     * before drafts say nothing, and would not understand the question.
     */
    private fun askForDrafts(desktop: Desktop, mailbox: Mailbox, now: Long): Desktop {
        val status = desktop.items.firstOrNull { it.key == REPOS_ITEM } ?: return desktop
        if (status.sentAt == desktop.draftsOfferSeen) return desktop
        if (status.envelope().draftsOn == false) {
            try {
                mailbox.send(Envelope.draftsOn().encode(), now)
            } catch (_: Exception) {
                return desktop // the next poll asks
            }
        }
        return desktop.copy(draftsOfferSeen = status.sentAt)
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
    fun draftAction(desktop: Desktop, envelope: Envelope, replaces: String? = null): Pair<Desktop, Exception?> {
        if (desktop.pairing.status != PairingStatus.Paired) throw PairingException("The desktop has not trusted this phone yet.")
        val about = desktop.draftOps.filter { envelope.conversationId != null && it.envelope().conversationId == envelope.conversationId }
        check(about.none { it.waiting }) { "The desktop has not confirmed your last change to this draft yet." }
        val others = desktop.draftOps.filter { op ->
            // A text that was refused stays until the user goes on from it or discards it.
            op.request != replaces && op.request != envelope.request && (op !in about || op.envelope().type == Envelope.DRAFT_SAVE)
        }
        val d = desktop.copy(draftOps = others + DraftOp.of(envelope, clock()))
        persist(d)
        return sendDraftOps(d)
    }

    /** Send the message of [request] again, in case it got lost; the desktop does it once anyway. */
    fun sendDraftActionAgain(desktop: Desktop, request: String): Pair<Desktop, Exception?> =
        sendDraftOps(desktop.copy(draftOps = desktop.draftOps.map { if (it.request == request && it.waiting) it.copy(sentAt = null) else it }))

    /** Stop showing [request]; a desktop that has its message still carries it out. */
    fun forgetDraftAction(desktop: Desktop, request: String): Desktop =
        desktop.copy(draftOps = desktop.draftOps.filter { it.request != request })

    /** Put what is not in the bucket yet there; stops at the first failure. */
    private fun sendDraftOps(desktop: Desktop): Pair<Desktop, Exception?> {
        var d = desktop
        val unsent = d.draftOps.filter { it.waiting && it.sentAt == null }
        if (unsent.isEmpty()) return d to null
        try {
            val now = clock()
            val (withKeys, keys) = receivingKeys(d, now)
            d = withKeys
            val mailbox = mailbox(d.access, d, keys, NoSeenIds)
            for (op in unsent) {
                mailbox.send(op.payload.encodeToByteArray(), now)
                d = d.copy(draftOps = d.draftOps.map { if (it.request == op.request) it.copy(sentAt = now) else it })
                persist(d)
            }
        } catch (e: Exception) {
            return d to e
        }
        return d to null
    }

    /** Seal [envelope] for the desktop and drop it in its inbox; it is kept as a sent item. */
    fun send(desktop: Desktop, envelope: Envelope): Desktop {
        val now = clock()
        val (d, keys) = receivingKeys(desktop, now)
        if (d.pairing.status != PairingStatus.Paired) throw PairingException("The desktop has not trusted this phone yet.")
        val bytes = envelope.encode()
        mailbox(d.access, d, keys, NoSeenIds).send(bytes, now)
        val item = InboxItem(
            "sent:${Crypto.randomBytes(8).toHex()}", true, now, now, bytes.decodeToString(), saidBefore = saidBefore(d, envelope),
        )
        return d.copy(items = cap(d.items + item))
    }

    /** See [InboxItem.saidBefore]; null if [envelope] is not a reply. */
    private fun saidBefore(desktop: Desktop, envelope: Envelope): Int? {
        if (envelope.type != Envelope.REPLY) return null
        val key = "conversation:${envelope.conversationId}"
        val conversation = desktop.items.firstOrNull { it.key == key }?.envelope()?.conversation ?: return null
        val underWay = desktop.inbox.count { it.about == key && it.envelope().body == envelope.body }
        return conversation.timesSaid(envelope.body.orEmpty()) + underWay
    }

    /** Writes, lists, reads and deletes a test object (in the pairing's folder when paired). */
    fun testConnection(access: BucketAccess, pairing: PairingState? = null): String {
        val store = store(access)
        val prefix = pairing?.prefix ?: "ghvisualize"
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

    fun markRead(desktop: Desktop, key: String): Desktop =
        desktop.copy(items = desktop.items.map { if (it.key == key && it.unread) it.copy(unread = false) else it })

    /** Keeps the seen ids with the desktop, saving it (with the messages so far) each time. */
    private inner class DesktopSeenIds(var desktop: Desktop) : SeenIdsStore {
        override fun load(): SeenIds = desktop.seen

        override fun save(ids: SeenIds) {
            desktop = desktop.copy(seen = ids)
            persist(desktop)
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
        fun addReceived(desktop: Desktop, received: Received, now: Long): Desktop {
            val payload = received.plaintext.decodeToString()
            val e = Envelope.decode(received.plaintext)
            val key = itemKey(received, e)
            val old = desktop.items.firstOrNull { it.key == key }
            if (old != null && old.sentAt > received.sentAt) return desktop // an older version arrived late
            val item = InboxItem(key, false, received.sentAt, now, payload, unread = key !in VIEW_ITEMS)
            return desktop.copy(
                items = cap(desktop.items.filter { it.key != key }.map { if (!it.confirmed && it.about == key) it.settle(old, item) else it } + item),
                draftOps = if (key == DRAFTS_ITEM) DraftOp.settle(desktop.draftOps, e.drafts!!.done) else desktop.draftOps,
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
