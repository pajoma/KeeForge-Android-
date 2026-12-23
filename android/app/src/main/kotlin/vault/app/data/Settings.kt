package vault.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import vault.Sort
import vault.SortKey

enum class AutoLock(val seconds: Long?) { Immediately(0), Seconds30(30), Minute1(60), Minutes5(300), Never(null) }

enum class ClipboardClear(val seconds: Long?) { Seconds10(10), Seconds30(30), Minute1(60), Never(null) }

enum class GracePeriod(val seconds: Long?) { AlwaysAsk(0), Seconds30(30), Minute1(60), Minutes5(300), NeverAsk(null) }

enum class PasswordInterval(val days: Long?) { Always(0), Days14(14), Days30(30), Never(null) }

enum class Tile { All, Codes, Tags, RecycleBin }

/** The app's settings with KeeForge's defaults. */
@Serializable
data class Settings(
    val lockInBackground: Boolean = true,
    val autoLock: AutoLock = AutoLock.Immediately,
    val clipboardClear: ClipboardClear = ClipboardClear.Seconds30,
    val requirePassword: PasswordInterval = PasswordInterval.Never,
    val gracePeriod: GracePeriod = GracePeriod.AlwaysAsk,
    val searchProtected: Boolean = true,
    val blockCapture: Boolean = true,
    val showStrength: Boolean = false,
    val hiddenTiles: Set<Tile> = emptySet(),
    val sortKey: SortKey = SortKey.Title,
    val sortDescending: Boolean = false,
) {
    val sort: Sort get() = Sort(sortKey, sortDescending)
}

internal val storedJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(read())
    val settings: StateFlow<Settings> = mutable.asStateFlow()

    fun update(change: (Settings) -> Settings) {
        val next = change(mutable.value)
        preferences.edit { putString(KEY, storedJson.encodeToString(next)) }
        mutable.value = next
    }

    private fun read(): Settings = preferences.getString(KEY, null)
        ?.let { runCatching { storedJson.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings()

    private companion object {
        const val KEY = "settings"
    }
}
