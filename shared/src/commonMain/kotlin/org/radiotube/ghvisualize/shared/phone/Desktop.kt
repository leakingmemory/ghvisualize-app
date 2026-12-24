package org.radiotube.ghvisualize.shared.phone

import kotlinx.serialization.Serializable
import org.radiotube.ghvisualize.shared.dropbox.SeenIds
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.RepoSnapshot
import org.radiotube.ghvisualize.shared.s3.BucketSettings

/** A bucket as this phone reaches it: the settings, and the phone's own keys for it. */
@Serializable
data class BucketAccess(val bucket: BucketSettings = BucketSettings(), val credentials: StoredCredentials? = null) {
    /** Whether the keys may be tried for [other]: the same bucket, or none was named. */
    fun isFor(other: BucketSettings) = bucket.bucket.isBlank() || bucket.endpoint == other.endpoint && bucket.bucket == other.bucket
}

/** The folder of a pairing: where a desktop and the phone leave messages for each other. */
@Serializable
data class Folder(val access: BucketAccess, val prefix: String)

/** The longest name for a desktop, in characters. */
const val MAX_NAME = 40

/**
 * A name as it is kept and shown: one line, without control characters
 * (nor those that turn the direction of text), at most [MAX_NAME] long.
 */
fun cleanName(name: String): String = name
    .map { if (it.isWhitespace()) ' ' else it }
    .filter { it.category != CharCategory.CONTROL && it.category != CharCategory.FORMAT }
    .joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    .take(MAX_NAME).trimEnd { it.isHighSurrogate() || it == ' ' }

/**
 * A desktop the phone is paired with, or asked to be, and everything that
 * belongs to it. The ids in here (`q3`, `t2`) are the desktop's own:
 * another one has the same.
 */
@Serializable
data class Desktop(
    val pairing: PairingState,
    val access: BucketAccess,
    /**
     * What the user calls it, on this phone only; may be empty. Desktops
     * send no name: the comment in their public key's line is `ghvisualize`
     * for all, and the pairing code does not vouch for it.
     */
    val name: String = "",
    /**
     * After pairing again: the folder from before. The desktop uses it until
     * it accepts the new pairing, and does not repeat what it sent there.
     */
    val previous: Folder? = null,
    /**
     * The phone's receiving keys for this desktop. Each desktop has its own,
     * so an old one goes only when nothing from this desktop can need it,
     * whatever happens with the others.
     */
    val receivingKeys: List<StoredReceivingKey> = emptyList(),
    /** The key id (hex) of the certificate last published for the desktop. */
    val publishedKeyId: String? = null,
    val seen: SeenIds = SeenIds(),
    val items: List<InboxItem> = emptyList(),
    /** What the user did with drafts here that the desktop has not done; see [drafts]. */
    val draftOps: List<DraftOp> = emptyList(),
    /** The `sentAt` of the repository status that was last looked at for an offer of the drafts. */
    val draftsOfferSeen: Long? = null,
) {
    /** The fingerprint of its key, which was checked against the pairing code. */
    val id: String get() = pairing.desktopFingerprint

    /** The start of the fingerprint, to tell desktops apart whatever they are called. */
    val shortFingerprint: String get() = id.take(15) + "…"

    /** The user's name for it, or the short fingerprint. */
    val label: String get() = name.ifEmpty { "Desktop $shortFingerprint" }

    /**
     * The messages and notes for the inbox: everything but the repository
     * status, the drafts and what is finished. A question or conversation is
     * finished when the desktop's version says so, never by what was sent from
     * here; then what was sent about it goes too, and a reply already when the
     * desktop's version has it. The items themselves stay: a finished one
     * keeps older versions that arrive late out, and comes back here if the
     * desktop opens it again.
     */
    val inbox: List<InboxItem>
        get() {
            val messages = items.filter { it.key !in VIEW_ITEMS }
            val finished = messages.filter { it.finished }.map { it.key }.toSet()
            return messages.filter { it.key !in finished && !it.confirmed && it.about !in finished }
        }

    /** How many messages in the inbox the user has not opened. */
    val unread: Int get() = inbox.count { it.unread }

    /**
     * What was sent about the open questions and conversations, by their
     * keys, that waits for the desktop to confirm it; oldest first. Leaves
     * out replies without [InboxItem.saidBefore]: they may be done already.
     */
    val unconfirmed: Map<String, List<InboxItem>>
        get() = inbox.filter { it.about != null && (it.saidBefore != null || it.envelope().type != Envelope.REPLY) }
            .sortedBy { it.sentAt }.groupBy { it.about!! }

    /** The desktop's latest repository status, if it sent one. */
    fun repoSnapshot(): RepoSnapshot? = items.firstOrNull { it.key == REPOS_ITEM }?.envelope()?.repos

    override fun toString() = "Desktop($shortFingerprint, ${pairing.status}, items=${items.size})"
}
