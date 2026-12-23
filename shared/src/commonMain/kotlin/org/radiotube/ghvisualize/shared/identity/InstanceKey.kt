package org.radiotube.ghvisualize.shared.identity

import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.wire.B64
import org.radiotube.ghvisualize.shared.wire.FormatException
import org.radiotube.ghvisualize.shared.wire.WireReader
import org.radiotube.ghvisualize.shared.wire.WireWriter
import org.radiotube.ghvisualize.shared.wire.toHex

/** The algorithm's name, in public key lines, key blobs and signatures. */
const val ALGORITHM = "ghvisualize-ed25519-mldsa65"

/** Separates instance-key signatures from any other use of the same keys. */
private val CONTEXT = "ghvisualize-instance-key-v1".encodeToByteArray()

const val ED25519_PUBLIC_KEY_SIZE = 32
const val MLDSA65_PUBLIC_KEY_SIZE = 1952

/**
 * An instance's public key, as the desktop's `instance_key.rs` defines it: a
 * hybrid of Ed25519 and ML-DSA-65; a signature counts only if both verify.
 *
 * The key blob is a sequence of strings (4-byte big-endian length, bytes):
 * the algorithm name, the Ed25519 key, the ML-DSA-65 key. The fingerprint is
 * the SHA-256 of the blob, shown as `SHA256:` and unpadded base64.
 */
class PublicKey(ed25519: ByteArray, mlDsa65: ByteArray) {
    private val ed25519: ByteArray = ed25519.copyOf()
    private val mlDsa65: ByteArray = mlDsa65.copyOf()

    init {
        if (ed25519.size != ED25519_PUBLIC_KEY_SIZE) throw FormatException("the Ed25519 key is not 32 bytes")
        if (mlDsa65.size != MLDSA65_PUBLIC_KEY_SIZE) throw FormatException("the ML-DSA-65 key has the wrong length")
    }

    fun toBlob(): ByteArray =
        WireWriter().string(ALGORITHM).string(ed25519).string(mlDsa65).toByteArray()

    fun fingerprintBytes(): ByteArray = Crypto.sha256(toBlob())

    /** `SHA256:<unpadded base64>`, as OpenSSH prints fingerprints. */
    fun fingerprint(): String = "SHA256:" + B64.standardNoPad.encode(fingerprintBytes())

    /** First 16 bytes of the fingerprint, in hex: this instance's name in the bucket. */
    fun shortId(): String = fingerprintBytes().copyOfRange(0, 16).toHex()

    /** The public key file's line: `<algorithm> <base64 blob>[ <comment>]\n`. */
    fun toLine(comment: String = ""): String {
        val c = comment.trim()
        val line = StringBuilder(ALGORITHM).append(' ').append(B64.standard.encode(toBlob()))
        if (c.isNotEmpty()) line.append(' ').append(c)
        return line.append('\n').toString()
    }

    /** Check a signature made by [InstanceKey.sign]: both halves must hold. */
    fun verify(message: ByteArray, signature: ByteArray): Boolean {
        val r = WireReader(signature)
        val (alg, ed, ml) = try {
            Triple(r.string(), r.string(), r.string())
        } catch (_: FormatException) {
            return false
        }
        if (!alg.contentEquals(ALGORITHM.encodeToByteArray()) || r.remaining != 0) return false
        if (ed.size != 64) return false
        return Crypto.ed25519Verify(ed25519, ed25519Message(message), ed) &&
            Crypto.mlDsa65Verify(mlDsa65, message, CONTEXT, ml)
    }

    override fun equals(other: Any?): Boolean =
        other is PublicKey && ed25519.contentEquals(other.ed25519) && mlDsa65.contentEquals(other.mlDsa65)

    override fun hashCode(): Int = ed25519.contentHashCode()

    override fun toString(): String = "PublicKey(${fingerprint()})"

    companion object {
        fun fromBlob(blob: ByteArray): PublicKey {
            val r = WireReader(blob)
            if (!r.string().contentEquals(ALGORITHM.encodeToByteArray())) {
                throw FormatException("not a $ALGORITHM key")
            }
            val ed = r.string()
            val ml = r.string()
            r.requireEnd("the key")
            return PublicKey(ed, ml)
        }

        fun parseLine(line: String): PublicKey {
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.firstOrNull() != ALGORITHM) throw FormatException("not a $ALGORITHM public key")
            val b64 = parts.getOrNull(1) ?: throw FormatException("no key after the algorithm")
            val blob = try {
                B64.standard.decode(b64)
            } catch (_: IllegalArgumentException) {
                throw FormatException("the key is not base64")
            }
            return fromBlob(blob)
        }
    }
}

/**
 * An instance's key pair, from two 32-byte seeds (Ed25519 and ML-DSA-65's
 * xi), the same form the desktop keeps in its `instance_key` file.
 */
class InstanceKey private constructor(private val ed25519Seed: ByteArray, private val mlDsa65Seed: ByteArray) {
    val public: PublicKey = PublicKey(Crypto.ed25519PublicKey(ed25519Seed), Crypto.mlDsa65PublicKey(mlDsa65Seed))

    /** Sign [message] with both algorithms, over the same context-bound message. */
    fun sign(message: ByteArray): ByteArray {
        val ed = Crypto.ed25519Sign(ed25519Seed, ed25519Message(message))
        val ml = Crypto.mlDsa65Sign(mlDsa65Seed, message, CONTEXT)
        return WireWriter().string(ALGORITHM).string(ed).string(ml).toByteArray()
    }

    /** Copies of the seeds, for storing the key (encrypted). */
    fun ed25519Seed(): ByteArray = ed25519Seed.copyOf()

    fun mlDsa65Seed(): ByteArray = mlDsa65Seed.copyOf()

    override fun toString(): String = "InstanceKey(${public.fingerprint()})"

    companion object {
        fun fromSeeds(ed25519Seed: ByteArray, mlDsa65Seed: ByteArray): InstanceKey {
            require(ed25519Seed.size == 32 && mlDsa65Seed.size == 32) { "the seeds are 32 bytes each" }
            return InstanceKey(ed25519Seed.copyOf(), mlDsa65Seed.copyOf())
        }

        fun generate(): InstanceKey = InstanceKey(Crypto.randomBytes(32), Crypto.randomBytes(32))
    }
}

/** Ed25519 has no context parameter: prefix the context, length first. */
private fun ed25519Message(message: ByteArray): ByteArray =
    byteArrayOf(CONTEXT.size.toByte()) + CONTEXT + message
