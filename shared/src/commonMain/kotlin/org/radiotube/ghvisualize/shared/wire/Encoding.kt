package org.radiotube.ghvisualize.shared.wire

import kotlin.io.encoding.Base64

private const val HEX = "0123456789abcdef"

fun ByteArray.toHex(): String {
    val out = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xff
        out.append(HEX[v ushr 4]).append(HEX[v and 0xf])
    }
    return out.toString()
}

fun hexToBytes(hex: String): ByteArray {
    require(hex.length % 2 == 0) { "odd hex length" }
    return ByteArray(hex.length / 2) { i ->
        val hi = hex[2 * i].digitToInt(16)
        val lo = hex[2 * i + 1].digitToInt(16)
        ((hi shl 4) or lo).toByte()
    }
}

/** Comparison whose time does not depend on where the arrays differ. */
fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
    if (a.size != b.size) return false
    var diff = 0
    for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
    return diff == 0
}

/** The base64 flavours the desktop uses (the Rust `base64` crate engines). */
object B64 {
    /** STANDARD: padded. */
    val standard: Base64 = Base64.Default

    /** STANDARD_NO_PAD, for fingerprints. */
    val standardNoPad: Base64 = Base64.Default.withPadding(Base64.PaddingOption.ABSENT)

    /** URL_SAFE_NO_PAD, for the pairing code. */
    val urlNoPad: Base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
}

/** Seconds since the epoch as `2026-12-20T18:55:22Z` (UTC), for display and records. */
fun isoUtc(epochSeconds: Long): String {
    val c = civil(epochSeconds)
    return "${c.year.pad(4)}-${c.month.pad(2)}-${c.day.pad(2)}T" +
        "${c.hour.pad(2)}:${c.minute.pad(2)}:${c.second.pad(2)}Z"
}

internal fun Int.pad(n: Int) = toString().padStart(n, '0')

internal class Civil(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val second: Int)

/** UTC calendar fields of a Unix time (Howard Hinnant's days-to-civil). */
internal fun civil(epochSeconds: Long): Civil {
    val days = floorDiv(epochSeconds, 86400)
    val secs = (epochSeconds - days * 86400).toInt()
    val z = days + 719468
    val era = floorDiv(z, 146097)
    val doe = z - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
    val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
    return Civil(y, m, d, secs / 3600, secs / 60 % 60, secs % 60)
}

private fun floorDiv(a: Long, b: Long): Long {
    val q = a / b
    return if ((a % b != 0L) && ((a < 0) != (b < 0))) q - 1 else q
}
