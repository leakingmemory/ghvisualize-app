package org.radiotube.ghvisualize.shared.identity

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.wire.FormatException

class InstanceKeyTest {
    private val key = InstanceKey.fromSeeds(ByteArray(32) { it.toByte() }, ByteArray(32) { (0x20 + it).toByte() })

    @Test
    fun blob_line_and_fingerprint() {
        val pub = key.public
        val blob = pub.toBlob()
        assertEquals(4 + ALGORITHM.length + 4 + 32 + 4 + 1952, blob.size)
        assertEquals(pub, PublicKey.fromBlob(blob))
        val fp = pub.fingerprint()
        assertTrue(fp.startsWith("SHA256:") && fp.length == 7 + 43, fp)
        assertEquals(32, pub.shortId().length)
        val line = pub.toLine("ghvisualize")
        assertTrue(line.startsWith("$ALGORITHM ") && line.endsWith(" ghvisualize\n"))
        assertEquals(pub, PublicKey.parseLine(line))
        assertEquals(pub, PublicKey.parseLine(pub.toLine().trim()))
        assertFailsWith<FormatException> { PublicKey.parseLine("ssh-ed25519 AAAA") }
        assertFailsWith<FormatException> { PublicKey.fromBlob(blob + byteArrayOf(0)) }
        // Same seeds, same key; other seeds, another.
        assertEquals(pub, InstanceKey.fromSeeds(key.ed25519Seed(), key.mlDsa65Seed()).public)
        assertNotEquals(pub, InstanceKey.generate().public)
    }

    @Test
    fun signatures_need_both_halves() {
        val sig = key.sign("hello".encodeToByteArray())
        assertTrue(key.public.verify("hello".encodeToByteArray(), sig))
        assertFalse(key.public.verify("hullo".encodeToByteArray(), sig))
        // Flip a byte in the Ed25519 half, then in the ML-DSA half.
        val edAt = 4 + ALGORITHM.length + 4 + 3
        val bad1 = sig.copyOf().also { it[edAt] = (it[edAt].toInt() xor 1).toByte() }
        assertFalse(key.public.verify("hello".encodeToByteArray(), bad1))
        val mlAt = sig.size - 100
        val bad2 = sig.copyOf().also { it[mlAt] = (it[mlAt].toInt() xor 1).toByte() }
        assertFalse(key.public.verify("hello".encodeToByteArray(), bad2))
        assertFalse(key.public.verify("hello".encodeToByteArray(), sig.copyOf(sig.size - 1)))
        assertFalse(InstanceKey.generate().public.verify("hello".encodeToByteArray(), sig))
        // Deterministic, like the desktop's.
        assertTrue(sig.contentEquals(key.sign("hello".encodeToByteArray())))
    }

    @Test
    fun secrets_stay_out_of_strings() {
        assertFalse(key.toString().contains("seed", ignoreCase = true))
        assertTrue(key.toString().contains("SHA256:"))
    }
}
