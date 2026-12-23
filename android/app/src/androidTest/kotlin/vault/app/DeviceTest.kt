package vault.app

import android.content.ClipboardManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import vault.Argon2
import vault.app.data.ClipboardClear
import vault.app.data.SavedDatabase
import vault.app.data.Settings

/** What the JVM cannot show: native code, Android's own XML parser, and the real clipboard. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = VaultApplication.of(instrumentation.targetContext)
    private val added = ArrayList<String>()

    private fun add(fixture: String): SavedDatabase {
        val file = File(app.cacheDir, File(fixture).name)
        instrumentation.context.assets.open(fixture).use { input -> file.outputStream().use(input::copyTo) }
        return SavedDatabase(name = file.name, uri = Uri.fromFile(file).toString(), fileName = file.name, source = "Test")
            .also { app.library.add(it); added += it.id }
    }

    @After
    fun removeAdded() {
        added.forEach(app.vaults::remove)
        app.settings.update { Settings() }
    }

    @Test
    fun nativeArgon2AgreesWithThePortableOne() {
        val key = ByteArray(32) { it.toByte() }
        val salt = ByteArray(16) { (it * 3).toByte() }
        for (isId in listOf(false, true)) for (version in listOf(0x10, 0x13)) {
            assertArrayEquals(
                "id=$isId version=$version",
                Argon2.Portable.hash(key, salt, isId, version, 2, 1024, 2),
                NativeArgon2.hash(key, salt, isId, version, 2, 1024, 2),
            )
        }
    }

    @Test
    fun everyFormatOpens() = runBlocking {
        val passwords = mapOf(
            "kitchen-sink.kdbx" to "testpassword123",
            "demo.kdbx" to "demo",
            "compatibility/legacy-kdbx31.kdbx" to "testpassword123",
            "compatibility/foreign-chacha20.kdbx" to "foreign-chacha20",
            "compatibility/foreign-twofish.kdbx" to "foreign-twofish",
            "compatibility/argon2id.kdbx" to "argon2id",
        )
        for ((name, password) in passwords) {
            val database = add(name)
            val start = SystemClock.elapsedRealtime()
            assertEquals(name, UnlockResult.Opened, app.vaults.unlock(database.id, password, null))
            Log.i("DeviceTest", "$name opened in ${SystemClock.elapsedRealtime() - start} ms")
            assertTrue(name, app.vaults.session(database.id)!!.allEntries().isNotEmpty())
            app.vaults.lockAll()
        }
    }

    @Test
    fun aCopyLeavesTheClipboardInTime() {
        app.settings.update { it.copy(clipboardClear = ClipboardClear.Seconds10) }
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // The clipboard can only be read by the focused window.
            SystemClock.sleep(1_000)
            scenario.onActivity { app.clipboard.copy("secret") }
            SystemClock.sleep(500)
            scenario.onActivity { assertNotNull(clipboard.primaryClip) }
            SystemClock.sleep(11_000)
            scenario.onActivity { assertFalse(clipboard.hasPrimaryClip()) }
        }
    }
}
