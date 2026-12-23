package vault.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A database file's bytes. [copiedAt] is set when they come from the offline copy. */
class DatabaseFile(val bytes: ByteArray, val copiedAt: Instant? = null)

/** Access to the files the user picked, and the copies that keep them readable offline. */
class DatabaseFiles(private val context: Context, private val readTimeoutMillis: Long = 15_000) {
    private val copies = File(context.noBackupFilesDir, "offline")

    /** A provider can hang on a dead connection; its read is left behind rather than waited for. */
    private val reads = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    data class Description(val fileName: String, val source: String)

    /** Keeps read access to a picked file across restarts. */
    fun keepAccess(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Some providers grant access for this session only; the offline copy covers the rest.
        }
    }

    fun releaseAccess(uri: Uri) {
        try {
            context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
        }
    }

    fun describe(uri: Uri): Description {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        val source = uri.authority?.let { context.packageManager.resolveContentProvider(it, 0) }
            ?.loadLabel(context.packageManager)?.toString()
        return Description(name, source ?: uri.authority.orEmpty())
    }

    /** The file itself or, when its provider does not answer, the offline copy. */
    suspend fun load(database: SavedDatabase): DatabaseFile {
        val failure = try {
            return DatabaseFile(read(Uri.parse(database.uri)))
        } catch (error: IOException) {
            error
        }
        return offlineCopy(database.id) ?: throw failure
    }

    suspend fun read(uri: Uri): ByteArray {
        val read = reads.async {
            try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (error: IOException) {
                throw error
            } catch (error: Exception) {
                // Providers answer with SecurityException, IllegalArgumentException and others of their own.
                throw IOException(error.javaClass.simpleName, error)
            }
        }
        return withTimeoutOrNull(readTimeoutMillis) { read.await() } ?: throw IOException("No answer from the file's provider")
    }

    suspend fun offlineCopy(id: String): DatabaseFile? = withContext(Dispatchers.IO) {
        val file = File(copies, id)
        try {
            DatabaseFile(AtomicFile(file).readFully(), Instant.ofEpochMilli(file.lastModified()))
        } catch (_: IOException) {
            null
        }
    }

    fun hasOfflineCopy(id: String): Boolean = File(copies, id).exists()

    /** Keeps the file as it is, encrypted by its master password. Only for bytes that just opened. */
    suspend fun keepOfflineCopy(id: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        copies.mkdirs()
        writeAtomically(File(copies, id), bytes)
    }

    fun deleteOfflineCopy(id: String) = AtomicFile(File(copies, id)).delete()
}

internal fun writeAtomically(file: File, bytes: ByteArray) {
    val target = AtomicFile(file)
    val stream = target.startWrite()
    try {
        stream.write(bytes)
        target.finishWrite(stream)
    } catch (error: IOException) {
        target.failWrite(stream)
        throw error
    }
}
