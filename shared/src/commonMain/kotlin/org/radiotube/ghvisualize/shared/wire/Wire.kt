package org.radiotube.ghvisualize.shared.wire

/** Data that does not parse: truncated, wrong labels, trailing bytes. */
class FormatException(message: String) : Exception(message)

/**
 * The binary format the desktop uses for keys, certificates and messages,
 * like SSH's wire format: a string is a 4-byte big-endian length and the
 * bytes; integers are big-endian.
 */
class WireWriter {
    private var data = ByteArray(256)
    private var size = 0

    private fun ensure(n: Int) {
        if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n))
    }

    fun raw(bytes: ByteArray): WireWriter {
        ensure(bytes.size)
        bytes.copyInto(data, size)
        size += bytes.size
        return this
    }

    fun u32(v: Int): WireWriter {
        ensure(4)
        for (i in 0 until 4) data[size + i] = (v ushr (24 - 8 * i)).toByte()
        size += 4
        return this
    }

    fun u64(v: Long): WireWriter {
        ensure(8)
        for (i in 0 until 8) data[size + i] = (v ushr (56 - 8 * i)).toByte()
        size += 8
        return this
    }

    fun string(bytes: ByteArray): WireWriter = u32(bytes.size).raw(bytes)

    fun string(text: String): WireWriter = string(text.encodeToByteArray())

    fun toByteArray(): ByteArray = data.copyOf(size)
}

class WireReader(private val data: ByteArray) {
    var position = 0
        private set

    val remaining: Int get() = data.size - position

    fun string(): ByteArray {
        if (remaining < 4) throw FormatException("truncated data")
        var len = 0L
        for (i in 0 until 4) len = (len shl 8) or (data[position + i].toLong() and 0xff)
        if (remaining - 4 < len) throw FormatException("truncated data")
        val start = position + 4
        position = start + len.toInt()
        return data.copyOfRange(start, position)
    }

    /** A u64 the desktop wrote; values above Long.MAX_VALUE are refused. */
    fun u64(): Long {
        if (remaining < 8) throw FormatException("truncated data")
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (data[position + i].toLong() and 0xff)
        position += 8
        if (v < 0) throw FormatException("a time out of range")
        return v
    }

    fun requireEnd(what: String) {
        if (remaining != 0) throw FormatException("trailing bytes after $what")
    }
}
