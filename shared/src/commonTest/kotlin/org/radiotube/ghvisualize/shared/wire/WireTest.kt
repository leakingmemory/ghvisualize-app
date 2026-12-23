package org.radiotube.ghvisualize.shared.wire

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WireTest {
    @Test
    fun strings_and_integers_round_trip() {
        val bytes = WireWriter().string("abc").u64(1_800_000_000).string(ByteArray(300) { it.toByte() }).toByteArray()
        assertEquals("00000003616263", bytes.copyOfRange(0, 7).toHex())
        assertEquals("000000006b49d200", bytes.copyOfRange(7, 15).toHex())
        val r = WireReader(bytes)
        assertEquals("abc", r.string().decodeToString())
        assertEquals(1_800_000_000, r.u64())
        assertContentEquals(ByteArray(300) { it.toByte() }, r.string())
        r.requireEnd("test")
    }

    @Test
    fun truncation_and_trailing_bytes_are_refused() {
        assertFailsWith<FormatException> { WireReader(byteArrayOf(0, 0, 0, 5, 1)).string() }
        assertFailsWith<FormatException> { WireReader(byteArrayOf(0, 0)).string() }
        assertFailsWith<FormatException> { WireReader(ByteArray(7)).u64() }
        assertFailsWith<FormatException> { WireReader(byteArrayOf(-1, -1, -1, -1)).string() }
        val r = WireReader(byteArrayOf(0, 0, 0, 0, 9))
        r.string()
        assertFailsWith<FormatException> { r.requireEnd("x") }
    }

    @Test
    fun encodings() {
        assertEquals("00ff10", hexToBytes("00ff10").toHex())
        assertEquals("AAE", B64.standardNoPad.encode(byteArrayOf(0, 1)))
        assertEquals("AAE=", B64.standard.encode(byteArrayOf(0, 1)))
        assertEquals("-_8", B64.urlNoPad.encode(byteArrayOf(-5, -1)))
        assertEquals("2026-12-20T18:55:22Z", isoUtc(1797792922))
        assertEquals("1970-01-01T00:00:00Z", isoUtc(0))
        assertEquals("2000-02-29T23:59:59Z", isoUtc(951868799))
        assertEquals(true, constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 2)))
        assertEquals(false, constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 3)))
        assertEquals(false, constantTimeEquals(byteArrayOf(1), byteArrayOf(1, 3)))
    }
}
