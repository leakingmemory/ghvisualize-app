package org.radiotube.ghvisualize.shared.crypto

import java.security.SecureRandom
import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.digests.SHA3Digest
import org.bouncycastle.crypto.digests.SHAKEDigest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.generators.MLDSAKeyPairGenerator
import org.bouncycastle.crypto.generators.MLKEMKeyPairGenerator
import org.bouncycastle.crypto.kems.MLKEMExtractor
import org.bouncycastle.crypto.kems.MLKEMGenerator
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters
import org.bouncycastle.crypto.params.MLDSAParameters
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters
import org.bouncycastle.crypto.params.MLKEMKeyGenerationParameters
import org.bouncycastle.crypto.params.MLKEMParameters
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters
import org.bouncycastle.crypto.params.ParametersWithContext
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.MLDSASigner
import org.bouncycastle.math.ec.rfc7748.X25519

internal actual fun platformCrypto(): CryptoPrimitives = BouncyCastleCrypto

/**
 * Hands out fixed bytes as "randomness", for the FIPS 203/204 key
 * generators: keys made from seeds go through BouncyCastle's own generators
 * (which draw d then z for ML-KEM, xi for ML-DSA), and encapsulation with a
 * given m goes through its generator, so no internal API is needed.
 */
private class FixedRandom(private val bytes: ByteArray) : SecureRandom() {
    private var pos = 0

    override fun nextBytes(out: ByteArray) {
        check(pos + out.size <= bytes.size) { "more randomness drawn than given" }
        bytes.copyInto(out, 0, pos, pos + out.size)
        pos += out.size
    }

    fun exhausted() = pos == bytes.size
}

/** The primitives from BouncyCastle's lightweight API (no JCA provider needed). */
object BouncyCastleCrypto : CryptoPrimitives {
    private val random = SecureRandom()

    override fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    override fun sha256(data: ByteArray): ByteArray {
        val d = SHA256Digest()
        d.update(data, 0, data.size)
        return ByteArray(32).also { d.doFinal(it, 0) }
    }

    override fun sha3_256(data: ByteArray): ByteArray {
        val d = SHA3Digest(256)
        d.update(data, 0, data.size)
        return ByteArray(32).also { d.doFinal(it, 0) }
    }

    override fun shake256(data: ByteArray, outputLength: Int): ByteArray {
        val d = SHAKEDigest(256)
        d.update(data, 0, data.size)
        return ByteArray(outputLength).also { d.doFinal(it, 0, outputLength) }
    }

    override fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val m = HMac(SHA256Digest())
        m.init(KeyParameter(key))
        m.update(data, 0, data.size)
        return ByteArray(32).also { m.doFinal(it, 0) }
    }

    override fun hkdfSha256(salt: ByteArray, ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val g = HKDFBytesGenerator(SHA256Digest())
        g.init(HKDFParameters(ikm, salt, info))
        return ByteArray(length).also { g.generateBytes(it, 0, length) }
    }

    private fun aead(encrypt: Boolean, key: ByteArray, nonce: ByteArray, aad: ByteArray, input: ByteArray): ByteArray {
        val c = ChaCha20Poly1305()
        c.init(encrypt, AEADParameters(KeyParameter(key), 128, nonce, aad))
        val out = ByteArray(c.getOutputSize(input.size))
        var n = c.processBytes(input, 0, input.size, out, 0)
        n += c.doFinal(out, n)
        return if (n == out.size) out else out.copyOf(n)
    }

    override fun chacha20Poly1305Seal(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray) =
        aead(true, key, nonce, aad, plaintext)

    override fun chacha20Poly1305Open(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertext: ByteArray): ByteArray? =
        try {
            aead(false, key, nonce, aad, ciphertext)
        } catch (_: InvalidCipherTextException) {
            null
        }

    override fun x25519PublicKey(secret: ByteArray): ByteArray =
        ByteArray(X25519.POINT_SIZE).also { X25519.scalarMultBase(secret, 0, it, 0) }

    override fun x25519(secret: ByteArray, publicKey: ByteArray): ByteArray {
        require(publicKey.size == X25519.POINT_SIZE) { "an X25519 key is 32 bytes" }
        return ByteArray(X25519.POINT_SIZE).also { X25519.scalarMult(secret, 0, publicKey, 0, it, 0) }
    }

    override fun ed25519PublicKey(seed: ByteArray): ByteArray =
        Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().encoded

    override fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray {
        val s = Ed25519Signer()
        s.init(true, Ed25519PrivateKeyParameters(seed, 0))
        s.update(message, 0, message.size)
        return s.generateSignature()
    }

    override fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean =
        try {
            val s = Ed25519Signer()
            s.init(false, Ed25519PublicKeyParameters(publicKey, 0))
            s.update(message, 0, message.size)
            s.verifySignature(signature)
        } catch (_: RuntimeException) {
            false
        }

    private val mlDsa65 = MLDSAParameters.ml_dsa_65

    private fun mlDsaPair(seed: ByteArray): Pair<MLDSAPublicKeyParameters, MLDSAPrivateKeyParameters> {
        require(seed.size == 32) { "an ML-DSA seed is 32 bytes" }
        val g = MLDSAKeyPairGenerator()
        val r = FixedRandom(seed)
        g.init(MLDSAKeyGenerationParameters(r, mlDsa65))
        val pair = g.generateKeyPair()
        check(r.exhausted()) { "unexpected ML-DSA key generation" }
        return pair.public as MLDSAPublicKeyParameters to pair.private as MLDSAPrivateKeyParameters
    }

    override fun mlDsa65PublicKey(seed: ByteArray): ByteArray = mlDsaPair(seed).first.encoded

    override fun mlDsa65Sign(seed: ByteArray, message: ByteArray, context: ByteArray): ByteArray {
        val s = MLDSASigner()
        // No randomness given: the deterministic variant (rnd = 0), as the desktop signs.
        s.init(true, ParametersWithContext(mlDsaPair(seed).second, context))
        s.update(message, 0, message.size)
        return s.generateSignature()
    }

    override fun mlDsa65Verify(publicKey: ByteArray, message: ByteArray, context: ByteArray, signature: ByteArray): Boolean =
        try {
            val s = MLDSASigner()
            s.init(false, ParametersWithContext(MLDSAPublicKeyParameters(mlDsa65, publicKey), context))
            s.update(message, 0, message.size)
            s.verifySignature(signature)
        } catch (_: RuntimeException) {
            false
        }

    private val mlKem768 = MLKEMParameters.ml_kem_768

    private fun mlKemPair(d: ByteArray, z: ByteArray): Pair<MLKEMPublicKeyParameters, MLKEMPrivateKeyParameters> {
        require(d.size == 32 && z.size == 32) { "ML-KEM seeds are 32 bytes each" }
        val g = MLKEMKeyPairGenerator()
        val r = FixedRandom(d + z)
        g.init(MLKEMKeyGenerationParameters(r, mlKem768))
        val pair = g.generateKeyPair()
        check(r.exhausted()) { "unexpected ML-KEM key generation" }
        return pair.public as MLKEMPublicKeyParameters to pair.private as MLKEMPrivateKeyParameters
    }

    override fun mlKem768PublicKey(d: ByteArray, z: ByteArray): ByteArray = mlKemPair(d, z).first.encoded

    override fun mlKem768ValidPublicKey(publicKey: ByteArray): Boolean =
        try {
            MLKEMPublicKeyParameters(mlKem768, publicKey)
            publicKey.size == 1184
        } catch (_: RuntimeException) {
            false
        }

    override fun mlKem768Encapsulate(publicKey: ByteArray, m: ByteArray): Pair<ByteArray, ByteArray> {
        require(m.size == 32) { "the ML-KEM message is 32 bytes" }
        val r = FixedRandom(m)
        val enc = MLKEMGenerator(r).generateEncapsulated(MLKEMPublicKeyParameters(mlKem768, publicKey))
        check(r.exhausted()) { "unexpected ML-KEM encapsulation" }
        return enc.encapsulation to enc.secret
    }

    override fun mlKem768Decapsulate(d: ByteArray, z: ByteArray, ciphertext: ByteArray): ByteArray =
        MLKEMExtractor(mlKemPair(d, z).second).extractSecret(ciphertext)
}
