package vault

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A value encrypted under the session key. Unreadable once the session is locked. */
internal class Sealed(val nonce: ByteArray, val ciphertext: ByteArray, val isEmpty: Boolean)

/** A random key that lives as long as one unlocked session. */
internal class SessionKey(random: SecureRandom) {
    private val key = ByteArray(32).also(random::nextBytes)
    private var counter = 0L

    @Volatile
    private var isDestroyed = false

    fun seal(value: String): Sealed = seal(value.toByteArray())

    /** The key is fresh per session, so a counter keeps every nonce unique. */
    @Synchronized
    fun seal(value: ByteArray): Sealed {
        val nonce = ByteArray(12) { index -> (counter ushr (8 * index).coerceAtMost(63)).toByte() }
        counter++
        val ciphertext = cipher(Cipher.ENCRYPT_MODE, nonce).doFinal(value)
        return Sealed(nonce, ciphertext, value.isEmpty()).also { value.fill(0) }
    }

    fun open(sealed: Sealed): String = String(openBytes(sealed), Charsets.UTF_8)

    fun openBytes(sealed: Sealed): ByteArray = try {
        cipher(Cipher.DECRYPT_MODE, sealed.nonce).doFinal(sealed.ciphertext)
    } catch (error: GeneralSecurityException) {
        // A lock can zero the key while another thread reads.
        if (isDestroyed) throw DatabaseLockedException() else throw error
    }

    fun destroy() {
        isDestroyed = true
        key.fill(0)
    }

    private fun cipher(mode: Int, nonce: ByteArray): Cipher {
        if (isDestroyed) throw DatabaseLockedException()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        }
    }
}

class DatabaseLockedException : IllegalStateException("The database is locked")
