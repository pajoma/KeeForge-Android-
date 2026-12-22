package vault.kdbx

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import vault.Argon2
import vault.KdfLimits

/** A decrypted file: the database XML, its protected values still masked by the inner stream. */
internal class Payload(val xml: ByteArray, val innerStream: InnerStream)

/** Reads the encrypted container of KDBX 3.1 and 4.x files. */
internal object Container {
    private const val SIGNATURE_1 = 0x9AA2D903.toInt()
    private const val SIGNATURE_2 = 0xB54BFB67.toInt()
    private const val MAX_XML_BYTES = 256 shl 20

    fun read(file: ByteArray, compositeKey: ByteArray, limits: KdfLimits, argon2: Argon2): Payload {
        val reader = ByteReader(file)
        if (file.size < 12 || reader.i32() != SIGNATURE_1 || reader.i32() != SIGNATURE_2) throw KdbxException.NotKdbx()
        val minor = reader.u16()
        val major = reader.u16()
        val transform = { settings: VariantMap -> KeyDerivation.derive(compositeKey, settings, limits, argon2) }
        return when {
            major == 4 -> readKdbx4(reader, transform)
            major == 3 && minor == 1 -> readKdbx3(reader, transform)
            else -> throw KdbxException.Unsupported("KDBX $major.$minor")
        }
    }

    // MARK: KDBX 4

    private fun readKdbx4(reader: ByteReader, transform: (VariantMap) -> ByteArray): Payload {
        val fields = HashMap<Int, ByteArray>()
        do {
            val id = reader.u8()
            fields[id] = reader.take(reader.length())
        } while (id != 0)
        val header = reader.bytes.copyOf(reader.position)
        val storedHash = reader.take(32)
        val storedMac = reader.take(32)
        if (!MessageDigest.isEqual(storedHash, sha256(header))) throw KdbxException.Damaged("Header hash mismatch")

        val settings = VariantMap.parse(fields[11] ?: ByteArray(0))
        val masterSeed = fields[4] ?: ByteArray(0)
        val transformed = transform(settings)
        val masterKey = sha256(masterSeed, transformed)
        val macKey = sha512(masterSeed, transformed, byteArrayOf(1))
        transformed.fill(0)
        try {
            if (!MessageDigest.isEqual(storedMac, hmac(blockKey(-1L, macKey), header))) {
                throw KdbxException.WrongKey("Header authentication failed")
            }
            val cipher = PayloadCipher.of(fields[2] ?: ByteArray(0))
            val encrypted = readMacBlocks(reader, macKey)
            val payload = cipher.decrypt(encrypted, masterKey, fields[7] ?: ByteArray(0))
                ?: throw KdbxException.Damaged("Payload decryption failed")
            return splitInnerHeader(payload, isCompressed(fields[3]))
        } finally {
            masterKey.fill(0)
            macKey.fill(0)
        }
    }

    /** Some writers compress only the XML, or write plain XML despite the flag; both read. */
    private fun splitInnerHeader(payload: ByteArray, compressed: Boolean): Payload {
        val whole = if (compressed) gunzipOrNull(payload) else null
        val content = whole ?: payload
        val inner = ByteReader(content)
        var streamId = 0
        var streamKey = ByteArray(0)
        while (inner.remaining > 0) {
            val id = inner.u8()
            val length = inner.length()
            when (id) {
                0 -> { inner.skip(length); break }
                1 -> streamId = inner.take(length).littleEndian().toInt()
                2 -> streamKey = inner.take(length)
                else -> inner.skip(length)
            }
        }
        var xml = content.copyOfRange(inner.position, content.size)
        if (compressed && whole == null) xml = gunzipOrNull(xml) ?: xml
        return Payload(xml, InnerStream(streamId, streamKey))
    }

    private fun readMacBlocks(reader: ByteReader, macKey: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(reader.remaining)
        var index = 0L
        while (true) {
            val stored = reader.take(32)
            val sizeAt = reader.position
            val size = reader.length()
            reader.skip(size)
            val mac = mac(blockKey(index, macKey))
            mac.update(littleEndian(index))
            mac.update(reader.bytes, sizeAt, 4 + size)
            if (!MessageDigest.isEqual(stored, mac.doFinal())) throw KdbxException.Damaged("Block $index authentication failed")
            if (size == 0) return output.toByteArray()
            output.write(reader.bytes, sizeAt + 4, size)
            index++
        }
    }

    // MARK: KDBX 3.1

    private fun readKdbx3(reader: ByteReader, transform: (VariantMap) -> ByteArray): Payload {
        val fields = HashMap<Int, ByteArray>()
        do {
            val id = reader.u8()
            fields[id] = reader.take(reader.u16())
        } while (id != 0)
        val innerStream = InnerStream((fields[10] ?: ByteArray(4)).littleEndian().toInt(), fields[8] ?: ByteArray(0))
        val cipher = PayloadCipher.of(fields[2] ?: ByteArray(0))
        if (cipher == PayloadCipher.ChaCha20) throw KdbxException.Unsupported("ChaCha20 in KDBX 3.1")

        val settings = VariantMap.aesKdf((fields[6] ?: ByteArray(8)).littleEndian(), fields[5] ?: ByteArray(0))
        val transformed = transform(settings)
        val masterKey = sha256(fields[4] ?: ByteArray(0), transformed)
        transformed.fill(0)
        val start = fields[9] ?: ByteArray(0)
        val decrypted = cipher.decrypt(reader.take(reader.remaining), masterKey, fields[7] ?: ByteArray(0))
        masterKey.fill(0)
        // A wrong key usually shows as bad padding before the start bytes can be compared.
        if (decrypted == null || decrypted.size < start.size || !MessageDigest.isEqual(decrypted.copyOf(start.size), start)) {
            throw KdbxException.WrongKey("Stream start bytes do not match")
        }
        val blocks = readHashedBlocks(ByteReader(decrypted, start.size))
        val xml = if (isCompressed(fields[3])) {
            gunzipOrNull(blocks) ?: throw KdbxException.Damaged("Decompression failed")
        } else {
            blocks
        }
        return Payload(xml, innerStream)
    }

    private fun readHashedBlocks(reader: ByteReader): ByteArray {
        val output = ByteArrayOutputStream(reader.remaining)
        var index = 0
        while (true) {
            if (reader.i32() != index) throw KdbxException.Damaged("Unexpected block number")
            val stored = reader.take(32)
            val block = reader.take(reader.length())
            val expected = if (block.isEmpty()) ByteArray(32) else sha256(block)
            if (!MessageDigest.isEqual(stored, expected)) throw KdbxException.Damaged("Block $index hash mismatch")
            if (block.isEmpty()) return output.toByteArray()
            output.write(block)
            index++
        }
    }

    // MARK: Shared

    private fun isCompressed(flags: ByteArray?): Boolean = when (val value = flags?.littleEndian() ?: 0L) {
        0L -> false
        1L -> true
        else -> throw KdbxException.Unsupported("Unknown compression $value")
    }

    /** Null when [data] is not compressed. Too large a result still fails, so it is not read as plain XML. */
    private fun gunzipOrNull(data: ByteArray): ByteArray? = try {
        GZIPInputStream(ByteArrayInputStream(data), 1 shl 16).use { input ->
            val output = ByteArrayOutputStream(data.size * 4)
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > MAX_XML_BYTES) throw KdbxException.Unsupported("Database too large")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    } catch (_: IOException) {
        null
    }

    private fun blockKey(index: Long, macKey: ByteArray) = sha512(littleEndian(index), macKey)

    private fun littleEndian(value: Long) = ByteArray(8) { (value ushr (8 * it)).toByte() }

    private fun mac(key: ByteArray): Mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray = mac(key).doFinal(data)
}

internal fun sha256(vararg parts: ByteArray): ByteArray = digest("SHA-256", parts)

internal fun sha512(vararg parts: ByteArray): ByteArray = digest("SHA-512", parts)

private fun digest(algorithm: String, parts: Array<out ByteArray>): ByteArray =
    MessageDigest.getInstance(algorithm).run {
        parts.forEach(::update)
        digest()
    }
