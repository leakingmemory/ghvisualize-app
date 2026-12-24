package org.radiotube.ghvisualize.shared.phone

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.radiotube.ghvisualize.shared.dropbox.SeenIds
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.RepoSnapshot
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.sealed.KemCert
import org.radiotube.ghvisualize.shared.sealed.ReceivingKey
import org.radiotube.ghvisualize.shared.wire.B64

/*
 * Everything the phone keeps, in one document. The app stores it encrypted
 * as a whole (Android Keystore), since it holds the instance key's seeds,
 * the receiving keys, the bucket's secret key and the received messages.
 */

@Serializable
data class StoredIdentity(val ed25519Seed: String, val mlDsa65Seed: String) {
    fun key(): InstanceKey = InstanceKey.fromSeeds(B64.standard.decode(ed25519Seed), B64.standard.decode(mlDsa65Seed))

    override fun toString() = "StoredIdentity(…)"

    companion object {
        fun of(key: InstanceKey) =
            StoredIdentity(B64.standard.encode(key.ed25519Seed()), B64.standard.encode(key.mlDsa65Seed()))
    }
}

@Serializable
data class StoredReceivingKey(val seed: String, val cert: String) {
    fun key(): ReceivingKey = ReceivingKey(B64.standard.decode(seed), KemCert.fromBytes(B64.standard.decode(cert)))

    override fun toString() = "StoredReceivingKey(…)"

    companion object {
        fun of(key: ReceivingKey) = StoredReceivingKey(B64.standard.encode(key.seed()), B64.standard.encode(key.cert.toBytes()))
    }
}

@Serializable
data class StoredCredentials(val accessKey: String, val secretKey: String) {
    fun credentials() = S3Credentials(accessKey, secretKey)

    override fun toString() = "StoredCredentials(accessKey=$accessKey, secretKey=…)"
}

@Serializable
enum class PairingStatus {
    /** The request is in the bucket; the desktop has not trusted this phone yet. */
    Requested,

    /** The desktop published its receiving key: it trusted this phone. */
    Paired,
}

@Serializable
data class PairingState(
    /** The pairing's folder in the bucket. */
    val prefix: String,
    /** The desktop's public key line, pinned when pairing. */
    val desktopKey: String,
    val desktopFingerprint: String,
    val requestObject: String,
    val status: PairingStatus,
    val requestedAt: Long,
    val pairedAt: Long? = null,
)

/** The key of the desktop's repository status among the items. */
const val REPOS_ITEM = "repos"

/** The key of the desktop's list of drafts among the items. */
const val DRAFTS_ITEM = "drafts"

/** The items that are views of the desktop's state rather than messages to read. */
val VIEW_ITEMS = setOf(REPOS_ITEM, DRAFTS_ITEM)

/**
 * A received or sent message. Questions, conversations, the repository
 * status and the list of drafts are kept once, newest version.
 */
@Serializable
data class InboxItem(
    /** `question:q3`, `conversation:t2`, `repos`, `drafts`, `message:<id>` or `sent:<id>`. */
    val key: String,
    val outgoing: Boolean,
    val sentAt: Long,
    val receivedAt: Long,
    /** The plaintext: an [Envelope] as JSON, or any text. */
    val payload: String,
    val unread: Boolean = false,
    /**
     * For an answer, reply or dismissal sent from here: the desktop's version
     * of the question or conversation showed that it was done, or was
     * finished anyway. It stays so when the desktop opens it again.
     */
    val confirmed: Boolean = false,
    /**
     * For a reply sent from here: how often the user had said the same in the
     * conversation, with what was on its way. The desktop's version has this
     * reply once it says so more often. Null if unknown (sent by a version of
     * the app that did not keep it).
     */
    val saidBefore: Int? = null,
) {
    fun envelope(): Envelope = Envelope.decode(payload.encodeToByteArray())

    /** A question or conversation that is finished in the desktop's version. */
    val finished: Boolean
        get() {
            if (outgoing) return false
            val e = envelope()
            return e.question?.finished ?: e.conversation?.finished ?: false
        }

    /** The key of the question or conversation that this answer, reply or dismissal is about; null for anything else. */
    val about: String?
        get() {
            if (!outgoing) return null
            val e = envelope()
            return when (e.type) {
                Envelope.ANSWER -> "question:${e.questionId}"
                Envelope.REPLY, Envelope.DISMISS -> "conversation:${e.conversationId}"
                else -> null
            }
        }

    /** This sent item after the desktop's version [now] replaced [before] of what it is [about]. */
    fun settle(before: InboxItem?, now: InboxItem): InboxItem {
        // What was finished before this version of the app came has no marks yet.
        val finished = now.finished || before?.finished == true
        return if (finished || isIn(now)) copy(confirmed = true) else this
    }

    /** Whether this is a reply that the [conversation] has. */
    private fun isIn(conversation: InboxItem): Boolean {
        val said = saidBefore ?: return false
        return (conversation.envelope().conversation?.timesSaid(envelope().body.orEmpty()) ?: 0) > said
    }
}

@Serializable
data class PhoneState(
    val version: Int = 1,
    val identity: StoredIdentity? = null,
    val receivingKeys: List<StoredReceivingKey> = emptyList(),
    /** The key id (hex) of the certificate last published for the desktop. */
    val publishedKeyId: String? = null,
    val bucket: BucketSettings = BucketSettings(),
    val credentials: StoredCredentials? = null,
    val pairing: PairingState? = null,
    val seen: SeenIds = SeenIds(),
    val items: List<InboxItem> = emptyList(),
    /** What the user did with drafts here that the desktop has not done; see [drafts]. */
    val draftOps: List<DraftOp> = emptyList(),
    /** The `sentAt` of the repository status that was last looked at for an offer of the drafts. */
    val draftsOfferSeen: Long? = null,
) {
    fun encode(): ByteArray = json.encodeToString(serializer(), this).encodeToByteArray()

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

    override fun toString() = "PhoneState(paired=${pairing?.status}, items=${items.size})"

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun decode(bytes: ByteArray): PhoneState = json.decodeFromString(serializer(), bytes.decodeToString())
    }
}
