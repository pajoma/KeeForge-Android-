package vault.kdbx

/** KeePass's typed dictionary, which holds the key derivation settings of a KDBX 4 header. */
internal class VariantMap(private val entries: Map<String, Value>) {
    class Value(val type: Int, val data: ByteArray)

    /** The value if it is stored as an unsigned integer of the asked width. */
    fun u32(key: String): Long? = of(key, U32)?.littleEndian()?.and(0xFFFFFFFFL)

    fun u64(key: String): Long? = of(key, U64)?.littleEndian()

    fun bytes(key: String): ByteArray? = of(key, BYTES)

    private fun of(key: String, type: Int): ByteArray? = entries[key]?.takeIf { it.type == type }?.data

    companion object {
        private const val U32 = 0x04
        private const val U64 = 0x05
        private const val BYTES = 0x42
        private val widths = mapOf(U32 to 4, U64 to 8, 0x08 to 1, 0x0C to 4, 0x0D to 8)

        fun parse(data: ByteArray): VariantMap {
            val reader = ByteReader(data)
            if (reader.u16() shr 8 > 1) throw KdbxException.Damaged("Unknown key derivation settings version")
            val entries = HashMap<String, Value>()
            while (reader.remaining > 0) {
                val type = reader.u8()
                if (type == 0) break
                val key = String(reader.take(reader.length()), Charsets.UTF_8)
                val value = reader.take(reader.length())
                if (widths[type]?.let { it != value.size } == true) {
                    throw KdbxException.Damaged("Malformed key derivation settings")
                }
                entries[key] = Value(type, value)
            }
            return VariantMap(entries)
        }

        fun aesKdf(rounds: Long, seed: ByteArray) = VariantMap(
            mapOf(
                "\$UUID" to Value(BYTES, KeyDerivation.AES_KDF),
                "R" to Value(U64, ByteArray(8) { (rounds ushr (8 * it)).toByte() }),
                "S" to Value(BYTES, seed),
            ),
        )
    }
}
