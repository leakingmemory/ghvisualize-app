package org.radiotube.ghvisualize.shared.crypto

/** A KEM ciphertext that does not decapsulate (wrong size, or refused). */
class DecapsulationException(message: String) : Exception(message)

/**
 * X-Wing, the hybrid X25519 + ML-KEM-768 KEM (draft-connolly-cfrg-xwing-kem),
 * as the Rust `x-wing` crate 0.1.x implements it and the desktop uses it:
 *
 * - the decapsulation key is a 32-byte seed, expanded with SHAKE256 to 96
 *   bytes: the ML-KEM-768 seeds d and z, then the X25519 secret key;
 * - the encapsulation key is the ML-KEM key (1184 bytes) then the X25519
 *   public key (32 bytes);
 * - encapsulation takes 64 random bytes: the ML-KEM message m, then the
 *   ephemeral X25519 secret; the ciphertext is the ML-KEM ciphertext
 *   (1088 bytes) then the ephemeral X25519 public key;
 * - the shared secret is SHA3-256(ss_M || ss_X || ct_X || pk_X || label),
 *   label being the six bytes `\.//^\`.
 *
 * Decapsulation refuses an all-zero X25519 result (the desktop uses
 * `DecapsulationKeyRejectNonContrib`), which only a malicious sender causes.
 */
object XWing {
    const val SEED_SIZE = 32
    const val PUBLIC_KEY_SIZE = 1216
    const val CIPHERTEXT_SIZE = 1120
    const val ENCAPSULATION_SEED_SIZE = 64
    private const val MLKEM_PUBLIC_KEY_SIZE = 1184
    private const val MLKEM_CIPHERTEXT_SIZE = 1088
    private val LABEL = byteArrayOf(0x5c, 0x2e, 0x2f, 0x2f, 0x5e, 0x5c)

    class Encapsulated(val ciphertext: ByteArray, val sharedSecret: ByteArray)

    private class Expanded(seed: ByteArray) {
        private val bytes = Crypto.shake256(seed, 96)
        val d: ByteArray get() = bytes.copyOfRange(0, 32)
        val z: ByteArray get() = bytes.copyOfRange(32, 64)
        val x25519: ByteArray get() = bytes.copyOfRange(64, 96)

        fun wipe() = bytes.wipe()
    }

    fun publicKey(seed: ByteArray): ByteArray {
        require(seed.size == SEED_SIZE) { "an X-Wing seed is 32 bytes" }
        val e = Expanded(seed)
        try {
            return Crypto.mlKem768PublicKey(e.d, e.z) + Crypto.x25519PublicKey(e.x25519)
        } finally {
            e.wipe()
        }
    }

    /** Whether [publicKey] is an X-Wing encapsulation key this side can use. */
    fun isValidPublicKey(publicKey: ByteArray): Boolean =
        publicKey.size == PUBLIC_KEY_SIZE &&
            Crypto.mlKem768ValidPublicKey(publicKey.copyOfRange(0, MLKEM_PUBLIC_KEY_SIZE))

    fun encapsulate(
        publicKey: ByteArray,
        randomness: ByteArray = Crypto.randomBytes(ENCAPSULATION_SEED_SIZE),
    ): Encapsulated {
        require(publicKey.size == PUBLIC_KEY_SIZE) { "an X-Wing public key is 1216 bytes" }
        require(randomness.size == ENCAPSULATION_SEED_SIZE) { "X-Wing encapsulation takes 64 bytes" }
        val pkM = publicKey.copyOfRange(0, MLKEM_PUBLIC_KEY_SIZE)
        val pkX = publicKey.copyOfRange(MLKEM_PUBLIC_KEY_SIZE, PUBLIC_KEY_SIZE)
        val (ctM, ssM) = Crypto.mlKem768Encapsulate(pkM, randomness.copyOfRange(0, 32))
        val ekX = randomness.copyOfRange(32, 64)
        val ctX = Crypto.x25519PublicKey(ekX)
        val ssX = Crypto.x25519(ekX, pkX)
        val ss = combiner(ssM, ssX, ctX, pkX)
        ekX.wipe()
        ssM.wipe()
        ssX.wipe()
        return Encapsulated(ctM + ctX, ss)
    }

    fun decapsulate(seed: ByteArray, ciphertext: ByteArray): ByteArray {
        require(seed.size == SEED_SIZE) { "an X-Wing seed is 32 bytes" }
        if (ciphertext.size != CIPHERTEXT_SIZE) {
            throw DecapsulationException("the KEM ciphertext has the wrong length")
        }
        val e = Expanded(seed)
        val skX = e.x25519
        try {
            val ctM = ciphertext.copyOfRange(0, MLKEM_CIPHERTEXT_SIZE)
            val ctX = ciphertext.copyOfRange(MLKEM_CIPHERTEXT_SIZE, CIPHERTEXT_SIZE)
            val ssM = Crypto.mlKem768Decapsulate(e.d, e.z, ctM)
            val ssX = Crypto.x25519(skX, ctX)
            if (ssX.all { it == 0.toByte() }) {
                throw DecapsulationException("the KEM ciphertext is invalid")
            }
            val pkX = Crypto.x25519PublicKey(skX)
            val ss = combiner(ssM, ssX, ctX, pkX)
            ssM.wipe()
            ssX.wipe()
            return ss
        } finally {
            skX.wipe()
            e.wipe()
        }
    }

    private fun combiner(ssM: ByteArray, ssX: ByteArray, ctX: ByteArray, pkX: ByteArray): ByteArray {
        val input = ssM + ssX + ctX + pkX + LABEL
        val out = Crypto.sha3_256(input)
        input.wipe()
        return out
    }
}
