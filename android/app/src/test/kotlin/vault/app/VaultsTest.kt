package vault.app

import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import vault.Argon2
import vault.KdfLimits
import vault.app.data.DatabaseLibrary
import vault.app.data.PasswordInterval
import vault.app.data.SavedDatabase

@RunWith(RobolectricTestRunner::class)
class VaultsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private var time = 1_000_000_000_000L
    private val vaults = Vaults(app.library, app.files, app.keys, app.suggestions, { app.settings.settings.value }, Argon2.Portable, KdfLimits(), { time })

    private fun add(name: String = QUICK): SavedDatabase {
        val copy = File(folder.root, File(name).name).apply { writeBytes(fixture(name).readBytes()) }
        return saved(name).copy(uri = Uri.fromFile(copy).toString()).also(app.library::add)
    }

    private fun file(database: SavedDatabase) = File(Uri.parse(database.uri).path!!)

    private fun unlock(id: String, password: String = "argon2id") = runBlocking { vaults.unlock(id, password, null) }

    private fun problem(result: UnlockResult) = (result as UnlockResult.Failed).problem

    @Test
    fun `a password unlock opens, keeps an offline copy, an index and a key`() {
        val database = add()
        assertEquals(UnlockResult.Opened, unlock(database.id))
        assertNotNull(vaults.session(database.id))
        assertNull(vaults.open.value.getValue(database.id).copiedAt)
        assertTrue(app.files.hasOfflineCopy(database.id))
        assertEquals(listOf("argon2id.example.com"), app.suggestions.read(database.id).single().sites)
        assertTrue(app.keys.has(database.id))
    }

    @Test
    fun `an unreachable file opens from the offline copy and says so`() {
        val database = add()
        unlock(database.id)
        vaults.lockAll()
        file(database).delete()
        assertEquals(UnlockResult.Opened, unlock(database.id))
        assertNotNull(vaults.open.value.getValue(database.id).copiedAt)
    }

    @Test
    fun `failures name their cause and never replace the offline copy`() {
        val database = add()
        assertEquals(Problem.WrongCredentials, problem(unlock(database.id, "wrong")))
        assertFalse(app.files.hasOfflineCopy(database.id))
        file(database).writeText("no database")
        assertEquals(Problem.NotKeePass, problem(unlock(database.id)))
        file(database).delete()
        assertEquals(Problem.NoAccess, problem(unlock(database.id)))
    }

    @Test
    fun `wrong passwords slow down after the third, and only for a while`() {
        val database = add()
        repeat(2) { unlock(database.id, "wrong") }
        assertEquals(0, vaults.waitMillis(database.id))
        unlock(database.id, "wrong")
        assertEquals(2000, vaults.waitMillis(database.id))
        assertTrue("even the right password waits", unlock(database.id) is UnlockResult.Failed)
        time += 2000
        unlock(database.id, "wrong")
        assertEquals(4000, vaults.waitMillis(database.id))
        time += 4000
        assertEquals(UnlockResult.Opened, unlock(database.id))
        assertEquals(0, vaults.waitMillis(database.id))
    }

    @Test
    fun `the saved key expires with the master password interval`() {
        val database = add()
        unlock(database.id)
        assertTrue(vaults.canUseSavedKey(database.id))
        app.settings.update { it.copy(requirePassword = PasswordInterval.Days14) }
        time += 13 * DAY
        assertTrue(vaults.canUseSavedKey(database.id))
        time += DAY
        assertFalse(vaults.canUseSavedKey(database.id))
        time -= 20 * DAY
        assertFalse("a clock set back counts as expired", vaults.canUseSavedKey(database.id))
        app.settings.update { it.copy(requirePassword = PasswordInterval.Always) }
        unlock(database.id)
        assertFalse(app.keys.has(database.id))
    }

    @Test
    fun `auto-unlock asks once per lock and never after a manual lock`() {
        val database = add()
        assertFalse(vaults.takeAutoUnlock(database.id))
        app.library.update(database.id) { it.copy(autoUnlock = true) }
        unlock(database.id)
        vaults.lockAll()
        assertTrue(vaults.takeAutoUnlock(database.id))
        assertFalse(vaults.takeAutoUnlock(database.id))
        unlock(database.id)
        vaults.lockByHand(database.id)
        assertFalse(vaults.takeAutoUnlock(database.id))
    }

    @Test
    fun `a lock closes the session everyone holds`() {
        val database = add()
        unlock(database.id)
        val session = vaults.session(database.id)!!
        vaults.lockAll()
        assertTrue(session.isLocked)
        assertNull(vaults.session(database.id))
    }

    @Test
    fun `removing a database deletes all the app kept, but not the file`() {
        val database = add()
        unlock(database.id)
        vaults.remove(database.id)
        assertFalse(app.files.hasOfflineCopy(database.id))
        assertFalse(app.keys.has(database.id))
        assertTrue(app.suggestions.read(database.id).isEmpty())
        assertNull(app.library[database.id])
        assertFalse(File(app.noBackupFilesDir, "suggestions").list().orEmpty().any { database.id in it })
        assertTrue(file(database).exists())
    }

    @Test
    fun `turning quick autofill off deletes the index`() {
        val database = add()
        unlock(database.id)
        vaults.setAutofill(database.id, isIncluded = true, isQuick = false)
        assertTrue(app.suggestions.read(database.id).isEmpty())
        vaults.setAutofill(database.id, isIncluded = true, isQuick = true)
        assertEquals(1, app.suggestions.read(database.id).size)
        vaults.lockAll()
        vaults.setAutofill(database.id, isIncluded = false, isQuick = true)
        assertTrue(app.suggestions.read(database.id).isEmpty())
    }

    @Test
    fun `the library survives a restart and keeps one quick launch`() {
        val first = add()
        val second = add("test.kdbx")
        app.library.setQuickLaunch(first.id, true)
        app.library.setQuickLaunch(second.id, true)
        val restarted = DatabaseLibrary(app)
        assertEquals(listOf(false, true), restarted.databases.value.map { it.quickLaunch })
        assertEquals(first.id, restarted.sameFile(first.uri)?.id)
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
