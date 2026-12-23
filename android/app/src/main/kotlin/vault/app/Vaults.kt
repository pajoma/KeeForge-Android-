package vault.app

import android.net.Uri
import java.io.IOException
import java.time.Instant
import kotlin.math.min
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import vault.Argon2
import vault.DatabaseLockedException
import vault.DatabaseSession
import vault.Databases
import vault.InvalidKeyFileException
import vault.KdfLimits
import vault.MasterKey
import vault.OpenFailure
import vault.OpenResult
import vault.app.data.DatabaseFile
import vault.app.data.DatabaseFiles
import vault.app.data.DatabaseLibrary
import vault.app.data.PasswordInterval
import vault.app.data.SavedDatabase
import vault.app.data.Settings
import vault.app.data.SuggestionIndex
import vault.app.security.SavedKeys

/** An unlocked database. [copiedAt] is set when it was read from the offline copy. */
class OpenVault(val session: DatabaseSession, val copiedAt: Instant?)

sealed interface UnlockResult {
    data object Opened : UnlockResult

    /** A lock arrived while the database was opening. */
    data object Overtaken : UnlockResult
    data class Failed(val problem: Problem, val detail: String) : UnlockResult
}

enum class Problem { WrongCredentials, NotKeePass, UnsupportedFormat, TooDemanding, Damaged, NoAccess, KeyFile, SavedKeyGone }

/** Unlocks and locks the databases of the app; screens and Autofill share what it holds. */
class Vaults(
    private val library: DatabaseLibrary,
    private val files: DatabaseFiles,
    private val savedKeys: SavedKeys,
    private val suggestions: SuggestionIndex,
    private val settings: () -> Settings,
    private val argon2: Argon2,
    private val limits: KdfLimits,
    private val clock: () -> Long = System::currentTimeMillis,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) {
    private val mutable = MutableStateFlow<Map<String, OpenVault>>(emptyMap())
    val open: StateFlow<Map<String, OpenVault>> = mutable.asStateFlow()

    private val failures = HashMap<String, Attempts>()
    private val lockedByHand = HashSet<String>()
    private val prompted = HashSet<String>()

    /** Counts up with each lock, so an unlock that a lock overtook is dropped. */
    @Volatile
    private var lockCount = 0

    private class Attempts(val count: Int, val retryAt: Long)

    fun session(id: String): DatabaseSession? = mutable.value[id]?.session

    /** Milliseconds until another attempt is allowed, growing after the third wrong one. */
    fun waitMillis(id: String): Long = synchronized(failures) {
        val attempts = failures[id] ?: return 0
        // A clock that was set back must not shorten or stretch the wait.
        (attempts.retryAt - clock()).coerceIn(0, delay(attempts.count))
    }

    suspend fun unlock(id: String, password: String, keyFile: Uri?, offline: Boolean = false): UnlockResult {
        val database = library[id] ?: return failed(Problem.NoAccess, "removed")
        if (waitMillis(id) > 0) return failed(Problem.WrongCredentials, "waiting")
        val key = try {
            val bytes = keyFile?.let { files.read(it) }
            withContext(work) { MasterKey.of(password, bytes) }
        } catch (error: IOException) {
            return failed(Problem.KeyFile, error.message.orEmpty())
        } catch (error: InvalidKeyFileException) {
            return failed(Problem.KeyFile, error.message.orEmpty())
        }
        return try {
            open(database, key, offline).also { result ->
                if (result == UnlockResult.Opened) {
                    library.update(id) { it.copy(passwordUsedAt = clock()) }
                    withContext(work) {
                        if (settings().requirePassword == PasswordInterval.Always) savedKeys.delete(id) else savedKeys.save(id, key)
                    }
                }
            }
        } finally {
            key.wipe()
        }
    }

    /** Unlocks with a key from [SavedKeys]. Autofill passes [offline], because it must never cause network traffic. */
    suspend fun unlock(id: String, key: MasterKey, offline: Boolean = false): UnlockResult {
        val database = library[id] ?: return failed(Problem.NoAccess, "removed")
        val result = try {
            open(database, key, offline)
        } finally {
            key.wipe()
        }
        // The password was changed on another device: the saved key can never work again.
        if (result is UnlockResult.Failed && result.problem == Problem.WrongCredentials) savedKeys.delete(id)
        return result
    }

    /** Whether biometrics may unlock now, by the "Require Master Password" setting. */
    fun canUseSavedKey(id: String): Boolean {
        if (!savedKeys.has(id)) return false
        val days = settings().requirePassword.days ?: return true
        val used = library[id]?.passwordUsedAt ?: return false
        val age = clock() - used
        return age >= 0 && age < days * 24 * 60 * 60 * 1000
    }

    /** True once per lock cycle, and never after the user locked the database by hand. */
    fun takeAutoUnlock(id: String): Boolean =
        library[id]?.autoUnlock == true && canUseSavedKey(id) && id !in lockedByHand && prompted.add(id)

    fun lockByHand(id: String) {
        lockedByHand += id
        lock(setOf(id))
    }

    fun lockAll() = lock(mutable.value.keys)

    private fun lock(ids: Set<String>) {
        lockCount++
        val closing = mutable.value.filterKeys { it in ids }
        prompted.removeAll(ids)
        mutable.update { it - ids }
        closing.values.forEach { it.session.lock() }
    }

    /** Deletes everything the app keeps for a database. The file itself is not touched. */
    fun remove(id: String) {
        val database = library[id] ?: return
        lock(setOf(id))
        savedKeys.delete(id)
        files.deleteOfflineCopy(id)
        suggestions.delete(id)
        library.remove(id)
        val stillUsed = library.databases.value.flatMap { listOfNotNull(it.uri, it.keyFileUri) }
        listOfNotNull(database.uri, database.keyFileUri).filter { it !in stillUsed }.forEach { files.releaseAccess(Uri.parse(it)) }
        synchronized(failures) { failures.remove(id) }
    }

    fun setAutofill(id: String, isIncluded: Boolean, isQuick: Boolean) {
        library.update(id) { it.copy(inAutofill = isIncluded, quickAutofill = isQuick) }
        val session = session(id)
        if (session != null) refreshSuggestions(id, session) else if (!isIncluded || !isQuick) suggestions.delete(id)
    }

    private suspend fun open(database: SavedDatabase, key: MasterKey, offline: Boolean = false): UnlockResult {
        val startedAt = lockCount
        val file: DatabaseFile = try {
            if (offline) files.offlineCopy(database.id) ?: throw IOException("No offline copy") else files.load(database)
        } catch (error: IOException) {
            return failed(Problem.NoAccess, error.message.orEmpty())
        }
        val result = withContext(work) { Databases.open(file.bytes, key, limits, argon2) }
        return when (result) {
            is OpenResult.Failed -> {
                val problem = problem(result.failure.kind)
                if (problem == Problem.WrongCredentials) countFailure(database.id)
                failed(problem, result.failure.detail)
            }
            is OpenResult.Opened -> {
                synchronized(failures) { failures.remove(database.id) }
                if (startedAt != lockCount) {
                    result.session.lock()
                    return UnlockResult.Overtaken
                }
                lockedByHand -= database.id
                mutable.update { it + (database.id to OpenVault(result.session, file.copiedAt.takeUnless { offline })) }
                if (file.copiedAt == null) files.keepOfflineCopy(database.id, file.bytes)
                withContext(work) { refreshSuggestions(database.id, result.session) }
                UnlockResult.Opened
            }
        }
    }

    private fun refreshSuggestions(id: String, session: DatabaseSession) {
        val database = library[id]
        try {
            if (database != null && database.inAutofill && database.quickAutofill) {
                suggestions.store(id, session.suggestions())
            } else {
                suggestions.delete(id)
            }
        } catch (_: DatabaseLockedException) {
            // Locked again already; the last index stays.
        }
    }

    private fun countFailure(id: String) = synchronized(failures) {
        val count = (failures[id]?.count ?: 0) + 1
        failures[id] = Attempts(count, clock() + delay(count))
    }

    /** KeeForge's schedule: 2, 4, 8, 16, then 30 seconds. */
    private fun delay(count: Int): Long = if (count < 3) 0 else min(30L, 1L shl min(count - 2, 5)) * 1000

    private fun failed(problem: Problem, detail: String) = UnlockResult.Failed(problem, detail)

    private fun problem(kind: OpenFailure.Kind) = when (kind) {
        OpenFailure.Kind.WrongCredentials -> Problem.WrongCredentials
        OpenFailure.Kind.NotAKeePassDatabase -> Problem.NotKeePass
        OpenFailure.Kind.UnsupportedFormat -> Problem.UnsupportedFormat
        OpenFailure.Kind.KeyDerivationTooDemanding -> Problem.TooDemanding
        OpenFailure.Kind.DamagedFile -> Problem.Damaged
    }
}
