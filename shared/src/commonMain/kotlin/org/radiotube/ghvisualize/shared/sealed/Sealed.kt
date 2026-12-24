package org.radiotube.ghvisualize.shared.sealed

import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.crypto.DecapsulationException
import org.radiotube.ghvisualize.shared.crypto.XWing
import org.radiotube.ghvisualize.shared.crypto.wipe
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.identity.PublicKey
import org.radiotube.ghvisualize.shared.wire.FormatException
import org.radiotube.ghvisualize.shared.wire.WireReader
import org.radiotube.ghvisualize.shared.wire.WireWriter
import org.radiotube.ghvisualize.shared.wire.constantTimeEquals

/*
 * Sealed messages between paired instances, byte for byte as the desktop's
 * `sealed.rs` makes and checks them.
 *
 * Wire format (strings are a 4-byte big-endian length and the bytes):
 *   string "ghvisualize-sealed-v1"
 *   string sender fingerprint     (32 bytes, SHA-256 of the instance key blob)
 *   string recipient key id       (16 bytes, see KemCert.keyId)
 *   u64    sent at                (Unix seconds)
 *   string message id             (16 random bytes)
 *   string X-Wing ciphertext      (1120 bytes)
 *   string ChaCha20-Poly1305 ciphertext and tag
 *   string signature              (over everything above)
 *
 * The message key is HKDF-SHA256(salt = the label, ikm = the X-Wing shared
 * secret, info = header || SHA-256(KEM ciphertext)); the nonce is zero (the
 * key is used once); the header is the associated data.
 */

private const val MESSAGE_LABEL = "ghvisualize-sealed-v1"
private const val CERT_LABEL = "ghvisualize-kem-cert-v1"

/** A new receiving key is made when the newest is this old (7 days). */
const val ROTATE_AFTER: Long = 7L * 24 * 3600

/** Receiving keys are kept this long (30 days), then deleted. */
const val KEEP_FOR: Long = 30L * 24 * 3600

/** How long peers may seal to a certificate: created + ROTATE_AFTER + 7 days. */
const val VALID_FOR: Long = ROTATE_AFTER + 7L * 24 * 3600

/**
 * How long a message can still come for a receiving key (44 days): sealed on
 * its certificate's last day, and accepted for [KEEP_FOR] after that.
 */
const val NEEDED_FOR: Long = VALID_FOR + KEEP_FOR

/** Something wrong with a certificate or a message; the text says what. */
class SealedException(message: String) : Exception(message)

/** A receiving key's public half, signed by its owner's instance key. */
class KemCert(
    /** X-Wing encapsulation key, 1216 bytes. */
    val public: ByteArray,
    val created: Long,
    val expires: Long,
    internal val signature: ByteArray,
) {
    /** The first 16 bytes of the SHA-256 of the public key. */
    fun keyId(): ByteArray = keyId(public)

    fun toBytes(): ByteArray = WireWriter().raw(body(public, created, expires)).string(signature).toByteArray()

    /**
     * Check the certificate against its owner's pinned instance key and the
     * time; returns the key to seal messages to.
     */
    fun verify(owner: PublicKey, now: Long): ByteArray {
        if (!owner.verify(body(public, created, expires), signature)) {
            throw SealedException("the receiving key is not signed by this instance")
        }
        if (now >= expires) throw SealedException("the receiving key expired; fetch the peer's current one")
        if (created > now + 600) throw SealedException("the receiving key claims to be created in the future")
        if (!XWing.isValidPublicKey(public)) throw SealedException("invalid X-Wing key")
        return public.copyOf()
    }

    override fun equals(other: Any?): Boolean = other is KemCert && toBytes().contentEquals(other.toBytes())

    override fun hashCode(): Int = public.contentHashCode()

    companion object {
        internal fun body(public: ByteArray, created: Long, expires: Long): ByteArray =
            WireWriter().string(CERT_LABEL).string(public).u64(created).u64(expires).toByteArray()

        fun fromBytes(bytes: ByteArray): KemCert {
            val r = WireReader(bytes)
            if (!r.string().contentEquals(CERT_LABEL.encodeToByteArray())) {
                throw FormatException("not a receiving key certificate")
            }
            val public = r.string()
            val created = r.u64()
            val expires = r.u64()
            val signature = r.string()
            r.requireEnd("the certificate")
            return KemCert(public, created, expires, signature)
        }
    }
}

internal fun keyId(public: ByteArray): ByteArray = Crypto.sha256(public).copyOfRange(0, 16)

/** One receiving key: the X-Wing seed and its certificate. */
class ReceivingKey(seed: ByteArray, val cert: KemCert) {
    private val seed = seed.copyOf()

    fun seed(): ByteArray = seed.copyOf()

    internal fun decapsulate(ciphertext: ByteArray): ByteArray = XWing.decapsulate(seed, ciphertext)

    /** Whether this key belongs to [instance]: the seed makes the certified key, which it signed. */
    fun belongsTo(instance: PublicKey): Boolean =
        XWing.publicKey(seed).contentEquals(cert.public) &&
            instance.verify(KemCert.body(cert.public, cert.created, cert.expires), cert.signature)

    companion object {
        /** A new receiving key for [instance], certified from [now]. */
        fun create(instance: InstanceKey, now: Long, seed: ByteArray = Crypto.randomBytes(XWing.SEED_SIZE)): ReceivingKey {
            val public = XWing.publicKey(seed)
            val expires = now + VALID_FOR
            val signature = instance.sign(KemCert.body(public, now, expires))
            return ReceivingKey(seed, KemCert(public, now, expires, signature))
        }
    }
}

/** This instance's receiving keys, newest first. */
class ReceivingKeys(keys: List<ReceivingKey>) {
    val keys: List<ReceivingKey> = keys.sortedByDescending { it.cert.created }

    init {
        require(this.keys.isNotEmpty()) { "no receiving keys" }
    }

    /** The certificate peers should seal to now. */
    val current: KemCert get() = keys[0].cert

    fun find(id: ByteArray): ReceivingKey? = keys.firstOrNull { it.cert.keyId().contentEquals(id) }

    companion object {
        /**
         * Like the desktop's `load_or_rotate`: drop keys past [keepFor], and
         * make a new one when the newest is due for rotation (or there is none).
         * Returns the keys and whether a new one was made (to be published).
         */
        fun rotate(existing: List<ReceivingKey>, instance: InstanceKey, now: Long, keepFor: Long = KEEP_FOR): Pair<ReceivingKeys, Boolean> {
            val kept = existing.filter { now - it.cert.created <= keepFor }.sortedByDescending { it.cert.created }
            val due = kept.firstOrNull()?.let { now - it.cert.created >= ROTATE_AFTER } ?: true
            val keys = if (due) listOf(ReceivingKey.create(instance, now)) + kept else kept
            return ReceivingKeys(keys) to due
        }
    }
}

/** An opened message. */
class Opened(val plaintext: ByteArray, val messageId: ByteArray, val sentAt: Long)

object Sealed {
    private fun header(sender: ByteArray, keyId: ByteArray, sentAt: Long, messageId: ByteArray): ByteArray =
        WireWriter().string(MESSAGE_LABEL).string(sender).string(keyId).u64(sentAt).string(messageId).toByteArray()

    private fun messageKey(shared: ByteArray, header: ByteArray, kemCt: ByteArray): ByteArray =
        Crypto.hkdfSha256(MESSAGE_LABEL.encodeToByteArray(), shared, header + Crypto.sha256(kemCt), 32)

    private val NONCE = ByteArray(12)

    /**
     * Seal [plaintext] from [sender] to the owner of [recipientCert], whose
     * key the caller got from [KemCert.verify]. [messageId] and
     * [kemRandomness] are only given by tests.
     */
    fun seal(
        sender: InstanceKey,
        recipientCert: KemCert,
        recipientKey: ByteArray,
        plaintext: ByteArray,
        sentAt: Long,
        messageId: ByteArray = Crypto.randomBytes(16),
        kemRandomness: ByteArray = Crypto.randomBytes(XWing.ENCAPSULATION_SEED_SIZE),
    ): ByteArray {
        val header = header(sender.public.fingerprintBytes(), recipientCert.keyId(), sentAt, messageId)
        val kem = XWing.encapsulate(recipientKey, kemRandomness)
        val key = messageKey(kem.sharedSecret, header, kem.ciphertext)
        val sealed = Crypto.chacha20Poly1305Seal(key, NONCE, header, plaintext)
        key.wipe()
        kem.sharedSecret.wipe()
        val signed = WireWriter().raw(header).string(kem.ciphertext).string(sealed).toByteArray()
        return WireWriter().raw(signed).string(sender.sign(signed)).toByteArray()
    }

    /**
     * Open a message from [sender] (the peer's pinned instance key) with this
     * instance's receiving keys. Nothing is decrypted unless the sender's
     * signature holds.
     */
    fun open(keys: ReceivingKeys, sender: PublicKey, message: ByteArray): Opened {
        val r = WireReader(message)
        if (!r.string().contentEquals(MESSAGE_LABEL.encodeToByteArray())) {
            throw SealedException("not a sealed ghvisualize message")
        }
        val senderFp = r.string()
        val keyId = r.string()
        val sentAt = r.u64()
        val messageId = r.string()
        val kemCt = r.string()
        val sealed = r.string()
        val signedLength = r.position
        val signature = r.string()
        r.requireEnd("the message")
        if (!constantTimeEquals(senderFp, sender.fingerprintBytes())) {
            throw SealedException("the message is from another instance")
        }
        if (!sender.verify(message.copyOfRange(0, signedLength), signature)) {
            throw SealedException("the sender's signature does not verify")
        }
        val key = keys.find(keyId)
            ?: throw SealedException("the message is for a receiving key this instance no longer has")
        if (messageId.size != 16) throw SealedException("the message id is not 16 bytes")
        val header = header(senderFp, keyId, sentAt, messageId)
        val shared = try {
            key.decapsulate(kemCt)
        } catch (e: DecapsulationException) {
            throw SealedException(e.message ?: "the KEM ciphertext is invalid")
        }
        val msgKey = messageKey(shared, header, kemCt)
        shared.wipe()
        val plaintext = Crypto.chacha20Poly1305Open(msgKey, NONCE, header, sealed)
        msgKey.wipe()
        return Opened(plaintext ?: throw SealedException("the message does not decrypt"), messageId, sentAt)
    }
}
