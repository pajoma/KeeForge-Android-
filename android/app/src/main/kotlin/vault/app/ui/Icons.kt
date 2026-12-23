package vault.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vault.DatabaseLockedException
import vault.DatabaseSession
import vault.Icon as VaultIcon

private const val MAX_ICON_PIXELS = 1024

/** An entry's or group's icon. An entry that kept KeePass's default key shows its first letter, as in KeeForge. */
@Composable
fun ItemIcon(session: DatabaseSession, icon: VaultIcon, name: String, isGroup: Boolean = false) {
    val image = produceState<ImageBitmap?>(null, session, icon.custom) {
        value = icon.custom?.let { id ->
            withContext(Dispatchers.Default) {
                val bytes = try {
                    session.customIcon(id)
                } catch (_: DatabaseLockedException) {
                    null
                }
                bytes?.let(::decode)
            }
        }
    }.value
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val letter = name.trim().firstOrNull()?.uppercase()
        when {
            image != null -> Image(image, null, Modifier.size(28.dp))
            !isGroup && icon.standard == 0 && letter != null ->
                Text(letter, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            else -> Icon(standardIcon(icon.standard), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** Images come from the database file, so their size is checked before decoding. */
private fun decode(bytes: ByteArray): ImageBitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    if (size.outWidth !in 1..MAX_ICON_PIXELS || size.outHeight !in 1..MAX_ICON_PIXELS) return null
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}

/** Material's closest match for each of KeePass's 69 numbered icons. */
private fun standardIcon(id: Int): ImageVector = standardIcons.getOrElse(id) { Icons.Outlined.Key }

private val standardIcons: List<ImageVector> by lazy {
    with(Icons.Outlined) {
        listOf(
            Key, Public, Warning, Dns, Folder, Person, Widgets, Icons.AutoMirrored.Outlined.Note, Power, Badge, Description, PhotoCamera, SettingsRemote,
            VpnKey, Bolt, Scanner, Star, Album, Monitor, Email, Settings, ContentPaste, Icons.AutoMirrored.Outlined.NoteAdd, DesktopWindows, OfflineBolt,
            Inbox, Save, Storage, Icons.AutoMirrored.Outlined.Article, Terminal, Code, Print, Apps, PlayArrow, Tune, Language, Archive, AccountBalance,
            Computer, Schedule, Icons.AutoMirrored.Outlined.ManageSearch, Flag, Memory, Delete, Icons.AutoMirrored.Outlined.StickyNote2, Cancel, Info, Inventory2, Folder, FolderOpen,
            FolderZip, LockOpen, Lock, CheckCircle, Edit, Image, Book, Icons.AutoMirrored.Outlined.FormatListBulleted, ManageAccounts, Build, Home, Star,
            Pets, Draw, PhoneIphone, Icons.AutoMirrored.Outlined.MenuBook, Payments, WorkspacePremium, Smartphone,
        )
    }
}
