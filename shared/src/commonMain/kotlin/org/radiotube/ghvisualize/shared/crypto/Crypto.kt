package org.radiotube.ghvisualize.shared.crypto

/**
 * The cryptographic primitives the protocol is built from. The JVM and
 * Android implementation (jvmShared) uses BouncyCastle's lightweight API;
 * the constructions on top (X-Wing, sealed messages, signatures) are common
 * code. Keys are raw bytes in the encodings the desktop (Rust) uses.
 */
interface CryptoPrimitives {
    fun randomBytes(n: Int): ByteArray

    fun sha256(data: ByteArray): ByteArray

    fun sha3_256(data: ByteArray): ByteArray

    fun shake256(data: ByteArray, outputLength: Int): ByteArray

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray

    /** RFC 5869 extract-and-expand. */
    fun hkdfSha256(salt: ByteArray, ikm: ByteArray, info: ByteArray, length: Int): ByteArray

    /** Ciphertext with the 16-byte tag appended. */
    fun chacha20Poly1305Seal(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray

    /** Null when the tag does not verify. */
    fun chacha20Poly1305Open(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertext: ByteArray): ByteArray?

    fun x25519PublicKey(secret: ByteArray): ByteArray

    /** The raw X25519 function (RFC 7748); all zeros for a non-contributory peer key. */
    fun x25519(secret: ByteArray, publicKey: ByteArray): ByteArray

    fun ed25519PublicKey(seed: ByteArray): ByteArray

    fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray

    fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean

    /** ML-DSA-65 (FIPS 204) public key from the 32-byte seed xi. */
    fun mlDsa65PublicKey(seed: ByteArray): ByteArray

    /** Deterministic ML-DSA-65 signature (pure mode) with a context string. */
    fun mlDsa65Sign(seed: ByteArray, message: ByteArray, context: ByteArray): ByteArray

    fun mlDsa65Verify(publicKey: ByteArray, message: ByteArray, context: ByteArray, signature: ByteArray): Boolean

    /** ML-KEM-768 (FIPS 203) encapsulation key from the seeds d and z. */
    fun mlKem768PublicKey(d: ByteArray, z: ByteArray): ByteArray

    /** Whether an encapsulation key passes FIPS 203's input checks. */
    fun mlKem768ValidPublicKey(publicKey: ByteArray): Boolean

    /** Deterministic encapsulation with the 32-byte message m: (ciphertext, shared secret). */
    fun mlKem768Encapsulate(publicKey: ByteArray, m: ByteArray): Pair<ByteArray, ByteArray>

    fun mlKem768Decapsulate(d: ByteArray, z: ByteArray, ciphertext: ByteArray): ByteArray
}

internal expect fun platformCrypto(): CryptoPrimitives

/** The platform's primitives. */
object Crypto : CryptoPrimitives by platformCrypto()

/** Overwrite secret material that is no longer needed (best effort on the JVM). */
fun ByteArray.wipe() = fill(0)
