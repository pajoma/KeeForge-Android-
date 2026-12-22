package vault

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/** Argon2 with a 32-byte result. Android supplies a native implementation. */
fun interface Argon2 {
    fun hash(
        key: ByteArray,
        salt: ByteArray,
        isId: Boolean,
        version: Int,
        iterations: Int,
        memoryKiB: Int,
        parallelism: Int,
    ): ByteArray

    companion object {
        val Portable = Argon2 { key, salt, isId, version, iterations, memoryKiB, parallelism ->
            val parameters = Argon2Parameters.Builder(if (isId) Argon2Parameters.ARGON2_id else Argon2Parameters.ARGON2_d)
                .withVersion(version)
                .withIterations(iterations)
                .withMemoryAsKB(memoryKiB)
                .withParallelism(parallelism)
                .withSalt(salt)
                .build()
            ByteArray(32).also { Argon2BytesGenerator().apply { init(parameters) }.generateBytes(key, it) }
        }
    }
}

/** What an Argon2 configuration from an untrusted header may use. Settings run as stored or not at all. */
class KdfLimits(
    private val peakMemoryBytes: Long = 1L shl 31,
    private val totalWorkBytes: Long = 64L shl 30,
    private val parallelism: Int = 256,
) {
    constructor(peakMemoryBytes: Int) : this(peakMemoryBytes.toLong())

    internal fun allow(iterations: Long, memoryBytes: Long, lanes: Long): Boolean =
        iterations in 1..totalWorkBytes && memoryBytes in 1..peakMemoryBytes && lanes <= parallelism &&
            memoryBytes <= totalWorkBytes / iterations
}
