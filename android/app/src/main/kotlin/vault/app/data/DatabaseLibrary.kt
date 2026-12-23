package vault.app.data

import android.content.Context
import androidx.core.content.edit
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** A database the user added. Holds references and choices, never a secret. */
@Serializable
data class SavedDatabase(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val uri: String,
    val fileName: String,
    /** The app that provides the file, such as Google Drive. */
    val source: String,
    val keyFileUri: String? = null,
    val keyFileName: String? = null,
    val quickLaunch: Boolean = false,
    val autoUnlock: Boolean = false,
    val inAutofill: Boolean = true,
    val quickAutofill: Boolean = true,
    /** Wall-clock milliseconds of the last unlock with the master password. */
    val passwordUsedAt: Long? = null,
)

class DatabaseLibrary(context: Context) {
    private val preferences = context.getSharedPreferences("databases", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(read())
    val databases: StateFlow<List<SavedDatabase>> = mutable.asStateFlow()

    operator fun get(id: String): SavedDatabase? = mutable.value.firstOrNull { it.id == id }

    /** The database already listed for the same file, if any. */
    fun sameFile(uri: String): SavedDatabase? = mutable.value.firstOrNull { it.uri == uri }

    fun add(database: SavedDatabase) = store(mutable.value + database)

    fun remove(id: String) = store(mutable.value.filterNot { it.id == id })

    fun update(id: String, change: (SavedDatabase) -> SavedDatabase) =
        store(mutable.value.map { if (it.id == id) change(it) else it })

    /** At most one database opens at app start. */
    fun setQuickLaunch(id: String, isOn: Boolean) =
        store(mutable.value.map { it.copy(quickLaunch = isOn && it.id == id) })

    @Synchronized
    private fun store(databases: List<SavedDatabase>) {
        preferences.edit { putString(KEY, storedJson.encodeToString(databases)) }
        mutable.value = databases
    }

    private fun read(): List<SavedDatabase> = preferences.getString(KEY, null)
        ?.let { runCatching { storedJson.decodeFromString<List<SavedDatabase>>(it) }.getOrNull() } ?: emptyList()

    private companion object {
        const val KEY = "databases"
    }
}
