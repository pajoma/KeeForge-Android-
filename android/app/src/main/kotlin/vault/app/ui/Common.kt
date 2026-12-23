package vault.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vault.DatabaseLockedException
import vault.DatabaseSession
import vault.FieldId
import vault.app.R
import vault.app.VaultApplication

/** Reads from the session off the main thread; null while loading and after a lock. */
@Composable
fun <T> DatabaseSession.load(vararg keys: Any?, read: DatabaseSession.() -> T): T? =
    produceState<T?>(null, this, *keys) {
        value = withContext(Dispatchers.Default) {
            try {
                read()
            } catch (_: DatabaseLockedException) {
                null
            }
        }
    }.value

@Composable
fun app(): VaultApplication = VaultApplication.of(LocalContext.current)

/** Reveals and copies protected values, each behind the device-owner check. */
class SecretActions(private val app: VaultApplication, private val activity: FragmentActivity?) {
    suspend fun reveal(session: DatabaseSession, entry: UUID, field: FieldId, version: Int? = null): String? {
        if (activity == null || !app.deviceOwner.confirm(activity)) return null
        return read { session.reveal(entry, field, version) }
    }

    suspend fun copy(session: DatabaseSession, entry: UUID, field: FieldId, version: Int? = null): Boolean =
        reveal(session, entry, field, version)?.let(::copyPlain) != null

    suspend fun copyCode(session: DatabaseSession, entry: UUID): Boolean {
        if (activity == null || !app.deviceOwner.confirm(activity)) return false
        return read { session.code(entry)?.code }?.let(::copyPlain) != null
    }

    fun copyPlain(value: String) = app.clipboard.copy(value)

    private suspend fun <T> read(block: () -> T): T? = withContext(Dispatchers.Default) {
        try {
            block()
        } catch (_: DatabaseLockedException) {
            null
        }
    }
}

@Composable
fun rememberSecretActions(): SecretActions {
    val app = app()
    val activity = LocalActivity.current as? FragmentActivity
    return remember(app, activity) { SecretActions(app, activity) }
}

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Column(content = content)
    }
}

/** A list item on a [Card], which already paints the ground. */
@Composable
fun ItemRow(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) = ListItem(
    modifier = modifier,
    overlineContent = overlineContent,
    supportingContent = supportingContent,
    leadingContent = leadingContent,
    trailingContent = trailingContent,
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    content = headlineContent,
)

@Composable
fun EmptyMessage(text: String, detail: String? = null) {
    Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, style = MaterialTheme.typography.titleLarge)
            if (detail != null) {
                Text(
                    detail,
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

fun Instant.shown(time: Boolean = false): String {
    val format = if (time) DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    return format.format(atZone(ZoneId.systemDefault()))
}

/** Digits and symbols in their own colours, so `0` and `O` do not get mixed up. */
@Composable
fun colouredPassword(password: String): AnnotatedString {
    val colours = LocalVaultColors.current
    return remember(password, colours) {
        buildAnnotatedString {
            password.forEach { char ->
                when {
                    char.isLetter() || char.isWhitespace() || char.isSurrogate() -> append(char)
                    char.isDigit() -> withStyle(SpanStyle(colours.digit)) { append(char) }
                    else -> withStyle(SpanStyle(colours.symbol)) { append(char) }
                }
            }
        }
    }
}

/** `123456` as `123 456`. */
fun groupedCode(code: String): String = if (code.length == 8) code.chunked(4).joinToString(" ") else code.chunked(3).joinToString(" ")
