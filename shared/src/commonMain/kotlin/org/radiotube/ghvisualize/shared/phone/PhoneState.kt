package org.radiotube.ghvisualize.shared.phone

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.sealed.KemCert
import org.radiotube.ghvisualize.shared.sealed.ReceivingKey
import org.radiotube.ghvisualize.shared.wire.B64
import org.radiotube.ghvisualize.shared.wire.FormatException

/*
 * Everything the phone keeps, in one document. The app stores it encrypted
 * as a whole (Android Keystore), since it holds the instance key's seeds,
 * the receiving keys, the buckets' secret keys and the received messages.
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

/**
 * What the phone keeps: its identity, which is the same for every desktop,
 * and the desktops it is paired with. Everything that belongs to a desktop
 * is in its [Desktop], so nothing of one can get to another.
 */
@Serializable
data class PhoneState(
    val version: Int = VERSION,
    val identity: StoredIdentity? = null,
    /** At most one for each key, in the order they were paired. */
    val desktops: List<Desktop> = emptyList(),
    /** The [Desktop.id] of the one the app shows. */
    val open: String? = null,
    /** The bucket settings while no desktop is paired. */
    val access: BucketAccess = BucketAccess(),
) {
    fun encode(): ByteArray = json.encodeToString(serializer(), this).encodeToByteArray()

    fun desktop(id: String?): Desktop? = desktops.firstOrNull { it.id == id }

    /** The desktop the app shows and acts on; null only if none is paired. */
    val current: Desktop? get() = desktop(open) ?: desktops.firstOrNull()

    /** With [desktop] in place of what is kept of it; nothing changes if it was unpaired meanwhile. */
    fun replacing(desktop: Desktop): PhoneState = copy(desktops = desktops.map { if (it.id == desktop.id) desktop else it })

    /** After pairing with [desktop], for the first time or again: it is open now. */
    fun paired(desktop: Desktop): PhoneState {
        val next = if (desktop(desktop.id) != null) replacing(desktop) else copy(desktops = desktops + desktop)
        return next.copy(open = desktop.id, access = BucketAccess())
    }

    /** Show the desktop [id], if it is still there. */
    fun opening(id: String): PhoneState = if (desktop(id) != null) copy(open = id) else this

    /**
     * Forget the desktop [id] with everything that came from it. If it was
     * open, another one is now. The bucket settings of the last one stay,
     * for pairing again.
     */
    fun unpaired(id: String): PhoneState {
        val gone = desktop(id) ?: return this
        val left = desktops.filter { it.id != id }
        return copy(
            desktops = left,
            open = (current?.takeIf { it.id != id } ?: left.firstOrNull())?.id,
            access = if (left.isEmpty()) gone.access else access,
        )
    }

    /** This phone's keys for the bucket of a pairing code that carries none, if some are saved. */
    fun savedCredentials(offer: PairingOffer): S3Credentials? {
        val known = desktop(offer.fingerprintText())
        return (listOfNotNull(known) + desktops).map { it.access }.plus(access)
            .firstOrNull { it.credentials != null && it.isFor(offer.bucketSettings) }?.credentials?.credentials()
    }

    /**
     * How often to poll [desktop] while the app is on screen, in seconds.
     * The ones that are not open are polled too: a desktop seals only to a
     * certificate of the last 14 days, and what waits in the bucket is
     * accepted for 30.
     */
    fun pollEvery(desktop: Desktop): Long = when {
        desktop.id != current?.id -> 60
        desktop.pairing.status == PairingStatus.Requested -> 5
        else -> 20
    }

    override fun toString() = "PhoneState(open=$open, desktops=$desktops)"

    companion object {
        const val VERSION = 2

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** The state in [bytes]; one saved by an app for a single desktop becomes one with that desktop. */
        fun decode(bytes: ByteArray): PhoneState {
            val saved = json.parseToJsonElement(bytes.decodeToString()).jsonObject
            val version = saved["version"]?.jsonPrimitive?.intOrNull ?: throw FormatException("the data does not say its format")
            return when {
                version !in 1..VERSION -> throw FormatException("the data is in format $version, from another version of the app")
                // Not by the number: such an app that opened a newer state saves its own format with the newer number.
                "desktops" !in saved -> json.decodeFromJsonElement(PhoneStateV1.serializer(), saved).upgrade()
                else -> json.decodeFromJsonElement(serializer(), saved)
            }
        }
    }
}
