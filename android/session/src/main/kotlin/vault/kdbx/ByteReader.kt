package vault.kdbx

/** Little-endian reads that report a cut file instead of running past its end. */
internal class ByteReader(val bytes: ByteArray, var position: Int = 0, private val end: Int = bytes.size) {
    val remaining: Int get() = end - position

    fun u8(): Int = bytes[advance(1)].toInt() and 0xFF

    fun u16(): Int = u8() or (u8() shl 8)

    fun i32(): Int = u16() or (u16() shl 16)

    /** A 32-bit length. More than [Int.MAX_VALUE] cannot fit in the file. */
    fun length(): Int = i32().also { if (it < 0) throw truncated() }

    fun take(count: Int): ByteArray {
        val start = advance(count)
        return bytes.copyOfRange(start, start + count)
    }

    fun skip(count: Int) {
        advance(count)
    }

    private fun advance(count: Int): Int {
        if (count < 0 || count > remaining) throw truncated()
        return position.also { position += count }
    }

    private fun truncated() = KdbxException.Damaged("The file ends too early")
}

/** Little-endian integer of 4 or 8 bytes, as header fields store them. */
internal fun ByteArray.littleEndian(): Long {
    if (size != 4 && size != 8) throw KdbxException.Damaged("Unexpected integer size $size")
    return foldIndexed(0L) { index, value, byte -> value or ((byte.toLong() and 0xFF) shl (8 * index)) }
}
