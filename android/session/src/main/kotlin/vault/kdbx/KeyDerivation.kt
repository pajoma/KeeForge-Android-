package vault.kdbx

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import vault.Argon2
import vault.KdfLimits

/** Turns the composite key into the transformed key with the settings of an untrusted header. */
internal object KeyDerivation {
    val AES_KDF = hex("c9d9f39a628a4460bf740d08c18a4fea")
    private val ARGON2D = hex("ef636ddf8c29444b91f7a9a403e30a0c")
    private val ARGON2ID = hex("9e298b1956db4773b23dfc3ec6f0a1e6")
    private const val MAX_AES_ROUNDS = 100_000_000L

    fun derive(compositeKey: ByteArray, settings: VariantMap, limits: KdfLimits, argon2: Argon2): ByteArray {
        val id = settings.bytes("\$UUID") ?: throw KdbxException.Unsupported("No key derivation named")
        val salt = settings.bytes("S")
        return when {
            id.contentEquals(AES_KDF) -> aesKdf(compositeKey, salt ?: noSalt(), settings.u64("R") ?: 0)
            id.contentEquals(ARGON2D) -> argon2(compositeKey, settings, salt ?: noSalt(), false, limits, argon2)
            id.contentEquals(ARGON2ID) -> argon2(compositeKey, settings, salt ?: noSalt(), true, limits, argon2)
            else -> throw KdbxException.Unsupported("Unknown key derivation")
        }
    }

    private fun noSalt(): Nothing = throw KdbxException.Unsupported("Key derivation without salt")

    /** KeePass's defaults stand in for missing values. */
    private fun argon2(
        key: ByteArray,
        settings: VariantMap,
        salt: ByteArray,
        isId: Boolean,
        limits: KdfLimits,
        argon2: Argon2,
    ): ByteArray {
        val iterations = settings.u64("I") ?: 3L
        val memory = settings.u64("M") ?: (64L shl 20)
        val lanes = settings.u32("P") ?: 1L
        val version = settings.u32("V") ?: 0x13L
        val valid = iterations != 0L && lanes in 1..0xFFFFFF && java.lang.Long.compareUnsigned(memory, 8192) >= 0 &&
            java.lang.Long.divideUnsigned(memory, 1024) >= 8 * lanes && (version == 0x10L || version == 0x13L)
        if (!valid) throw KdbxException.Damaged("Argon2 settings out of range")
        if (!limits.allow(iterations, memory, lanes)) {
            throw KdbxException.KdfTooDemanding("Argon2: iterations=$iterations memoryBytes=$memory parallelism=$lanes")
        }
        return try {
            argon2.hash(key, salt, isId, version.toInt(), iterations.toInt(), (memory / 1024).toInt(), lanes.toInt())
        } catch (_: OutOfMemoryError) {
            throw KdbxException.KdfTooDemanding("Argon2: not enough memory for $memory bytes")
        }
    }

    private fun aesKdf(key: ByteArray, seed: ByteArray, rounds: Long): ByteArray {
        if (rounds !in 1..MAX_AES_ROUNDS || seed.size != 32) throw KdbxException.Damaged("AES-KDF settings out of range")
        // CBC over zero blocks under a zero-based chain equals repeated ECB, and
        // hands the cipher many rounds per call instead of 16 bytes at a time.
        val halves = listOf(key.copyOfRange(0, 16), key.copyOfRange(16, 32))
        halves.parallelStream().forEach { repeatAes(it, seed, rounds) }
        val transformed = halves[0] + halves[1]
        return MessageDigest.getInstance("SHA-256").digest(transformed).also {
            transformed.fill(0)
            halves.forEach { half -> half.fill(0) }
        }
    }

    private fun repeatAes(block: ByteArray, seed: ByteArray, rounds: Long) {
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(seed, "AES"), javax.crypto.spec.IvParameterSpec(block))
        val zeros = ByteArray(BATCH * 16)
        val output = ByteArray(BATCH * 16)
        var left = rounds
        while (left > 0) {
            val count = minOf(left, BATCH.toLong()).toInt()
            cipher.update(zeros, 0, count * 16, output, 0)
            output.copyInto(block, 0, (count - 1) * 16, count * 16)
            left -= count
        }
        output.fill(0)
    }

    private const val BATCH = 1024
}

internal fun hex(text: String) = ByteArray(text.length / 2) { text.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
