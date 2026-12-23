package org.radiotube.ghvisualize.shared.crypto

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.vectors.X_WING_VECTORS
import org.radiotube.ghvisualize.shared.wire.hexToBytes
import org.radiotube.ghvisualize.shared.wire.toHex

class XWingTest {
    @Test
    fun spec_test_vectors() {
        assertEquals(3, X_WING_VECTORS.size)
        for (v in X_WING_VECTORS) {
            val sk = hexToBytes(v.seed).copyOfRange(0, XWing.SEED_SIZE)
            assertEquals(v.sk, sk.toHex())
            val pk = XWing.publicKey(sk)
            assertEquals(v.pk, pk.toHex())
            val enc = XWing.encapsulate(pk, hexToBytes(v.eseed))
            assertEquals(v.ct, enc.ciphertext.toHex())
            assertEquals(v.ss, enc.sharedSecret.toHex())
            assertEquals(v.ss, XWing.decapsulate(sk, hexToBytes(v.ct)).toHex())
        }
    }

    @Test
    fun random_round_trip_and_checks() {
        val sk = Crypto.randomBytes(32)
        val pk = XWing.publicKey(sk)
        assertTrue(XWing.isValidPublicKey(pk))
        assertFalse(XWing.isValidPublicKey(pk.copyOf(1215)))
        val enc = XWing.encapsulate(pk)
        assertContentEquals(enc.sharedSecret, XWing.decapsulate(sk, enc.ciphertext))
        assertFailsWith<DecapsulationException> { XWing.decapsulate(sk, enc.ciphertext.copyOf(1119)) }
    }

    @Test
    fun non_contributory_x25519_is_refused() {
        // As the desktop's DecapsulationKeyRejectNonContrib: an all-zero
        // X25519 share (here the point 0) does not decapsulate.
        val sk = Crypto.randomBytes(32)
        val enc = XWing.encapsulate(XWing.publicKey(sk))
        val ct = enc.ciphertext.copyOf()
        for (i in 1088 until 1120) ct[i] = 0
        assertFailsWith<DecapsulationException> { XWing.decapsulate(sk, ct) }
    }
}
