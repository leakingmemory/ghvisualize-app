package org.radiotube.ghvisualize.shared.crypto

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.wire.hexToBytes
import org.radiotube.ghvisualize.shared.wire.toHex

/** Known-answer tests for the platform primitives (published test vectors). */
class PrimitivesTest {
    private fun h(s: String) = hexToBytes(s)

    @Test
    fun sha2_and_sha3() {
        val abc = "abc".encodeToByteArray()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Crypto.sha256(abc).toHex())
        assertEquals("3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532", Crypto.sha3_256(abc).toHex())
        assertEquals(
            "46b9dd2b0ba88d13233b3feb743eeb243fcd52ea62b81b82b50c27646ed5762f",
            Crypto.shake256(ByteArray(0), 32).toHex(),
        )
    }

    @Test
    fun hmac_rfc4231_case2() {
        assertEquals(
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            Crypto.hmacSha256("Jefe".encodeToByteArray(), "what do ya want for nothing?".encodeToByteArray()).toHex(),
        )
    }

    @Test
    fun hkdf_rfc5869_case1() {
        val okm = Crypto.hkdfSha256(
            salt = h("000102030405060708090a0b0c"),
            ikm = ByteArray(22) { 0x0b },
            info = h("f0f1f2f3f4f5f6f7f8f9"),
            length = 42,
        )
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865", okm.toHex())
    }

    @Test
    fun chacha20poly1305_rfc8439() {
        val key = ByteArray(32) { (0x80 + it).toByte() }
        val nonce = h("070000004041424344454647")
        val aad = h("50515253c0c1c2c3c4c5c6c7")
        val pt = ("Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the " +
            "future, sunscreen would be it.").encodeToByteArray()
        val expected = "d31a8d34648e60db7b86afbc53ef7ec2a4aded51296e08fea9e2b5a736ee62d63dbea45e8ca9671282fafb69da92728b" +
            "1a71de0a9e060b2905d6a5b67ecd3b3692ddbd7f2d778b8c9803aee328091b58fab324e4fad675945585808b4831d7bc3ff4def08e4b" +
            "7a9de576d26586cec64b6116" + "1ae10b594f09e26a7e902ecbd0600691"
        val sealed = Crypto.chacha20Poly1305Seal(key, nonce, aad, pt)
        assertEquals(expected, sealed.toHex())
        assertContentEquals(pt, Crypto.chacha20Poly1305Open(key, nonce, aad, sealed))
        sealed[3] = (sealed[3].toInt() xor 1).toByte()
        assertNull(Crypto.chacha20Poly1305Open(key, nonce, aad, sealed))
    }

    @Test
    fun x25519_rfc7748() {
        val a = h("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val b = h("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        val aPub = Crypto.x25519PublicKey(a)
        val bPub = Crypto.x25519PublicKey(b)
        assertEquals("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a", aPub.toHex())
        assertEquals("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f", bPub.toHex())
        val shared = "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742"
        assertEquals(shared, Crypto.x25519(a, bPub).toHex())
        assertEquals(shared, Crypto.x25519(b, aPub).toHex())
        assertTrue(Crypto.x25519(a, ByteArray(32)).all { it == 0.toByte() }) // non-contributory
    }

    @Test
    fun ed25519_rfc8032_test1() {
        val seed = h("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val pub = Crypto.ed25519PublicKey(seed)
        assertEquals("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a", pub.toHex())
        val sig = Crypto.ed25519Sign(seed, ByteArray(0))
        assertEquals(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
            sig.toHex(),
        )
        assertTrue(Crypto.ed25519Verify(pub, ByteArray(0), sig))
        assertFalse(Crypto.ed25519Verify(pub, byteArrayOf(1), sig))
        assertFalse(Crypto.ed25519Verify(ByteArray(31), ByteArray(0), sig))
    }

    @Test
    fun mldsa65_is_deterministic_and_bound_to_its_context() {
        val seed = ByteArray(32) { it.toByte() }
        val pub = Crypto.mlDsa65PublicKey(seed)
        assertEquals(1952, pub.size)
        val ctx = "ctx".encodeToByteArray()
        val sig = Crypto.mlDsa65Sign(seed, "m".encodeToByteArray(), ctx)
        assertEquals(3309, sig.size)
        assertContentEquals(sig, Crypto.mlDsa65Sign(seed, "m".encodeToByteArray(), ctx))
        assertTrue(Crypto.mlDsa65Verify(pub, "m".encodeToByteArray(), ctx, sig))
        assertFalse(Crypto.mlDsa65Verify(pub, "m".encodeToByteArray(), "other".encodeToByteArray(), sig))
        assertFalse(Crypto.mlDsa65Verify(pub, "n".encodeToByteArray(), ctx, sig))
        assertFalse(Crypto.mlDsa65Verify(pub, "m".encodeToByteArray(), ctx, sig.copyOf(100)))
    }

    @Test
    fun mlkem768_round_trips() {
        val d = ByteArray(32) { 1 }
        val z = ByteArray(32) { 2 }
        val pk = Crypto.mlKem768PublicKey(d, z)
        assertEquals(1184, pk.size)
        assertTrue(Crypto.mlKem768ValidPublicKey(pk))
        assertFalse(Crypto.mlKem768ValidPublicKey(pk.copyOf(1183)))
        val (ct, ss) = Crypto.mlKem768Encapsulate(pk, ByteArray(32) { 3 })
        assertEquals(1088, ct.size)
        assertContentEquals(ss, Crypto.mlKem768Decapsulate(d, z, ct))
        // Implicit rejection: a changed ciphertext gives another secret.
        ct[0] = (ct[0].toInt() xor 1).toByte()
        assertNotEquals(ss.toHex(), Crypto.mlKem768Decapsulate(d, z, ct).toHex())
    }
}
