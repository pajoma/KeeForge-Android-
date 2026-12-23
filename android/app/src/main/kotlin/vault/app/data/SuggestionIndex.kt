package vault.app.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.serialization.Serializable
import vault.Suggestion

/**
 * Lets Autofill suggest logins while a database is locked. Lives outside the encrypted database,
 * so it holds only what [Suggestion] does and never leaves the app's private storage.
 */
class SuggestionIndex(context: Context) {
    private val folder = File(context.noBackupFilesDir, "suggestions")

    @Serializable
    private class Stored(val entry: String, val label: String, val title: String, val sites: List<String>)

    fun store(database: String, suggestions: List<Suggestion>) {
        folder.mkdirs()
        val stored = suggestions.map { Stored(it.entry.toString(), it.label, it.title, it.sites) }
        writeAtomically(File(folder, database), storedJson.encodeToString(stored).toByteArray())
    }

    fun read(database: String): List<Suggestion> = try {
        storedJson.decodeFromString<List<Stored>>(String(AtomicFile(File(folder, database)).readFully()))
            .map { Suggestion(UUID.fromString(it.entry), it.label, it.title, it.sites) }
    } catch (_: IOException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    fun delete(database: String) = AtomicFile(File(folder, database)).delete()
}
