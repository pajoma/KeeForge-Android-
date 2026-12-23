package vault.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import vault.MasterKey
import vault.app.data.writeAtomically

/** Keeps master keys for biometric unlock. Tests replace it, because no key store runs on the JVM. */
interface SavedKeys {
    fun has(database: String): Boolean

    /** Does nothing on a phone without strong biometrics. */
    fun save(database: String, key: MasterKey)

    /** A cipher the biometric prompt has to unlock, or null when the key was invalidated or lost. */
    fun cipher(database: String): Cipher?

    fun open(database: String, cipher: Cipher): MasterKey?

    fun delete(database: String)
}

/**
 * One RSA key pair per database in the Android Keystore. Saving needs only the public key, so it
 * asks for nothing right after a password unlock; reading needs a strong biometric for every use.
 * Enrolling another finger or face destroys the private key.
 */
class KeystoreSavedKeys(private val context: Context) : SavedKeys {
    private val folder = File(context.noBackupFilesDir, "keys")
    private val store: KeyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    override fun has(database: String): Boolean = File(folder, database).exists()

    override fun save(database: String, key: MasterKey) {
        if (!DeviceOwner.hasStrongBiometrics(context)) return
        val bytes = key.toBytes()
        try {
            // An old pair may belong to biometrics that have changed since.
            delete(database)
            val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, PROVIDER).run {
                initialize(
                    KeyGenParameterSpec.Builder(alias(database), KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(2048)
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                        .setUserAuthenticationRequired(true)
                        .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                        .setInvalidatedByBiometricEnrollment(true)
                        .build(),
                )
                generateKeyPair()
            }
            // The key store's own public key object carries the private key's restrictions.
            val publicKey: PublicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(pair.public.encoded))
            val encrypted = Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.ENCRYPT_MODE, publicKey, padding)
                doFinal(bytes)
            }
            folder.mkdirs()
            writeAtomically(File(folder, database), encrypted)
        } catch (_: GeneralSecurityException) {
            delete(database)
        } catch (_: IOException) {
            delete(database)
        } finally {
            bytes.fill(0)
        }
    }

    override fun cipher(database: String): Cipher? = try {
        (store.getKey(alias(database), null) as? PrivateKey)?.let { key ->
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, padding) }
        }
    } catch (_: KeyPermanentlyInvalidatedException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    }

    override fun open(database: String, cipher: Cipher): MasterKey? = try {
        val bytes = cipher.doFinal(AtomicFile(File(folder, database)).readFully())
        MasterKey.fromBytes(bytes).also { bytes.fill(0) }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IOException) {
        null
    }

    override fun delete(database: String) {
        AtomicFile(File(folder, database)).delete()
        try {
            store.deleteEntry(alias(database))
        } catch (_: GeneralSecurityException) {
        }
    }

    private fun alias(database: String) = "master-key-$database"

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"

        /** The key store supports only SHA-1 for the mask function on older versions. */
        val padding = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
    }
}
