package vault.kdbx

import java.security.GeneralSecurityException
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.CryptoException
import org.bouncycastle.crypto.StreamCipher
import org.bouncycastle.crypto.engines.ChaCha7539Engine
import org.bouncycastle.crypto.engines.Salsa20Engine
import org.bouncycastle.crypto.engines.TwofishEngine
import org.bouncycastle.crypto.modes.CBCBlockCipher
import org.bouncycastle.crypto.paddings.PKCS7Padding
import org.bouncycastle.crypto.paddings.PaddedBufferedBlockCipher
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV

internal enum class PayloadCipher(private val id: ByteArray) {
    Aes256(hex("31c1f2e6bf714350be5805216afc5aff")),
    ChaCha20(hex("d6038a2b8b6f4cb5a524339a31dbb59a")),
    Twofish(hex("ad68f29f576f4bb9a36ad47af965346c"));

    /** Null when the key does not fit the data: bad padding or a cut payload. */
    fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray? {
        if (iv.size != if (this == ChaCha20) 12 else 16) throw KdbxException.Damaged("Unexpected IV size")
        return when (this) {
            Aes256 -> try {
                Cipher.getInstance("AES/CBC/PKCS5Padding").run {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
                    doFinal(data)
                }
            } catch (_: GeneralSecurityException) {
                null
            }

            ChaCha20 -> ChaCha7539Engine().run {
                init(true, ParametersWithIV(KeyParameter(key), iv))
                ByteArray(data.size).also { processBytes(data, 0, data.size, it, 0) }
            }

            Twofish -> try {
                val cipher = PaddedBufferedBlockCipher(CBCBlockCipher.newInstance(TwofishEngine()), PKCS7Padding())
                cipher.init(false, ParametersWithIV(KeyParameter(key), iv))
                val output = ByteArray(cipher.getOutputSize(data.size))
                val length = cipher.processBytes(data, 0, data.size, output, 0)
                output.copyOf(length + cipher.doFinal(output, length))
            } catch (_: CryptoException) {
                null
            }
        }
    }

    companion object {
        fun of(id: ByteArray): PayloadCipher =
            entries.firstOrNull { it.id.contentEquals(id) } ?: throw KdbxException.Unsupported("Unknown cipher")
    }
}

/** One keystream that masks every protected value of a database, in document order. */
internal class InnerStream(id: Int, key: ByteArray) {
    private val engine: StreamCipher? = when (id) {
        0 -> null
        2 -> Salsa20Engine().apply {
            val hashed = MessageDigest.getInstance("SHA-256").digest(key)
            init(true, ParametersWithIV(KeyParameter(hashed), hex("e830094b97205d2a")))
        }
        3 -> ChaCha7539Engine().apply {
            val hashed = MessageDigest.getInstance("SHA-512").digest(key)
            init(true, ParametersWithIV(KeyParameter(hashed, 0, 32), hashed, 32, 12))
        }
        else -> throw KdbxException.Unsupported("Unknown protected value stream $id")
    }

    fun unmask(data: ByteArray): ByteArray {
        val engine = engine ?: return data
        return ByteArray(data.size).also { engine.processBytes(data, 0, data.size, it, 0) }
    }
}
