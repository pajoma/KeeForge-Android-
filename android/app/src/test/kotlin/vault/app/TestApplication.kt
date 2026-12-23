package vault.app

import android.app.ActivityManager
import java.io.File
import javax.crypto.Cipher
import org.robolectric.Shadows.shadowOf
import vault.Argon2
import vault.MasterKey
import vault.app.data.SavedDatabase
import vault.app.security.SavedKeys

/** The app with its two hardware-bound parts replaced. */
class TestApplication : VaultApplication() {
    val keys = MemoryKeys()

    override fun onCreate() {
        // Robolectric's phone has no memory, which would refuse every key derivation.
        val memory = ActivityManager.MemoryInfo().apply { totalMem = 8L shl 30 }
        shadowOf(getSystemService(ActivityManager::class.java)).setMemoryInfo(memory)
        super.onCreate()
    }

    override fun createArgon2(): Argon2 = Argon2.Portable
    override fun createSavedKeys(): SavedKeys = keys
}

class MemoryKeys : SavedKeys {
    val saved = HashMap<String, ByteArray>()

    override fun has(database: String) = database in saved
    override fun save(database: String, key: MasterKey) { saved[database] = key.toBytes() }
    override fun cipher(database: String): Cipher? = null
    override fun open(database: String, cipher: Cipher): MasterKey? = saved[database]?.let(MasterKey::fromBytes)
    override fun delete(database: String) { saved.remove(database) }
}

fun fixture(name: String) = File(System.getProperty("fixtures"), name)

/** The cheapest fixture to unlock, for tests that only need an open database. */
const val QUICK = "compatibility/argon2id.kdbx"

fun saved(name: String) = SavedDatabase(name = fixture(name).nameWithoutExtension, uri = fixture(name).toURI().toString(), fileName = fixture(name).name, source = "Files")
