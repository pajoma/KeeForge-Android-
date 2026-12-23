package vault.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.launch
import vault.DatabaseSession
import vault.EntryDetail
import vault.FieldId
import vault.FieldValue
import vault.Strength
import vault.Websites
import vault.app.R

/** [onBack] is null beside a list, where nothing covers the way back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(session: DatabaseSession, id: UUID, version: Int?, onBack: (() -> Unit)?, onVersion: (Int) -> Unit) {
    val entry = session.load(id, version) { entry(id, version) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.copied)
    val showCopied: () -> Unit = {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(copied)
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(entry?.title?.ifEmpty { stringResource(R.string.untitled) }.orEmpty()) },
                navigationIcon = { onBack?.let { BackButton(it) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (entry != null) {
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
                EntryBody(session, entry, version, showCopied, onVersion)
            }
        }
    }
}

@Composable
private fun EntryBody(session: DatabaseSession, entry: EntryDetail, version: Int?, onCopied: () -> Unit, onVersion: (Int) -> Unit) {
    val colours = LocalVaultColors.current
    if (entry.isExpired) {
        Card(Modifier.padding(bottom = 12.dp)) {
            Text(stringResource(R.string.entry_expired), Modifier.padding(16.dp), color = colours.danger)
        }
    }
    Card {
        entry.username?.let { Field(session, entry.id, version, stringResource(R.string.username), FieldId.UserName, it, onCopied) }
        entry.password?.let {
            Field(session, entry.id, version, stringResource(R.string.password), FieldId.Password, it, onCopied, isPassword = true)
        }
        if (entry.hasCode && version == null) CodeRow(session, entry.id, onCopied)
        entry.websites.forEach { Website(it.address, onCopied) }
        if (entry.protectedUrl) {
            Field(session, entry.id, version, stringResource(R.string.website), FieldId.Url, FieldValue.Protected, onCopied)
        }
    }
    entry.notes?.let {
        SectionTitle(stringResource(R.string.notes))
        Card { Field(session, entry.id, version, stringResource(R.string.notes), FieldId.Notes, it, onCopied) }
    }
    if (entry.customFields.isNotEmpty()) {
        SectionTitle(stringResource(R.string.custom_fields))
        Card {
            entry.customFields.forEach { Field(session, entry.id, version, it.name, FieldId.Custom(it.name), it.value, onCopied) }
        }
    }
    if (entry.attachments.isNotEmpty()) {
        SectionTitle(stringResource(R.string.attachments))
        Card { entry.attachments.forEach { Text(it, Modifier.padding(16.dp, 12.dp)) } }
    }
    SectionTitle(stringResource(R.string.about))
    Card {
        if (entry.groupPath.isNotEmpty()) Fact(R.string.group, entry.groupPath.joinToString(" / "))
        if (entry.tags.isNotEmpty()) Fact(R.string.tags, entry.tags.joinToString(", "))
        entry.created?.let { Fact(R.string.created, it.shown(time = true)) }
        entry.modified?.let { Fact(R.string.modified, it.shown(time = true)) }
        entry.expires?.let { Fact(R.string.expires, it.shown(time = true)) }
    }
    if (entry.versions.isNotEmpty()) {
        SectionTitle(stringResource(R.string.earlier_versions))
        Card {
            entry.versions.forEachIndexed { index, modified ->
                Text(
                    modified?.shown(time = true) ?: (index + 1).toString(),
                    Modifier.fillMaxWidth().clickable { onVersion(index) }.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun Fact(label: Int, value: String) = ItemRow(
    overlineContent = { Text(stringResource(label)) },
    headlineContent = { Text(value) },
)

@Composable
private fun Field(
    session: DatabaseSession,
    entry: UUID,
    version: Int?,
    label: String,
    field: FieldId,
    value: FieldValue,
    onCopied: () -> Unit,
    isPassword: Boolean = false,
) {
    val actions = rememberSecretActions()
    val scope = rememberCoroutineScope()
    var revealed by remember(session, entry, version, field) { mutableStateOf<String?>(null) }
    val visible = (value as? FieldValue.Visible)?.text
    ItemRow(
        overlineContent = { Text(label) },
        headlineContent = {
            val text = visible ?: revealed
            // Outside a selection container, so the system's copy menu cannot skip the sensitive mark.
            DisableSelection {
                when {
                    text == null -> Text("•".repeat(12))
                    isPassword || visible == null -> Text(colouredPassword(text), fontFamily = FontFamily.Monospace)
                    else -> Text(text)
                }
            }
        },
        supportingContent = if (isPassword && revealed != null) ({ Strength.of(revealed.orEmpty())?.let { StrengthText(it) } }) else null,
        trailingContent = {
            Row {
                if (visible == null) {
                    IconButton({
                        if (revealed != null) revealed = null else scope.launch { revealed = actions.reveal(session, entry, field, version) }
                    }) {
                        Icon(
                            if (revealed == null) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            stringResource(if (revealed == null) R.string.show_field else R.string.hide_field, label),
                        )
                    }
                }
                CopyButton(label) {
                    scope.launch {
                        val isCopied = if (visible != null) { actions.copyPlain(visible); true } else actions.copy(session, entry, field, version)
                        if (isCopied) onCopied()
                    }
                }
            }
        },
    )
}

@Composable
private fun CodeRow(session: DatabaseSession, entry: UUID, onCopied: () -> Unit) {
    val actions = rememberSecretActions()
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.verification_code)
    ItemRow(
        overlineContent = { Text(label) },
        headlineContent = { CodeText(session, entry) },
        trailingContent = { CopyButton(label) { scope.launch { if (actions.copyCode(session, entry)) onCopied() } } },
    )
}

@Composable
private fun Website(address: String, onCopied: () -> Unit) {
    val actions = rememberSecretActions()
    val context = LocalContext.current
    val target = Websites.openable(address)
    val label = stringResource(R.string.website)
    ItemRow(
        overlineContent = { Text(label) },
        headlineContent = { Text(address, color = if (target != null) MaterialTheme.colorScheme.primary else Color.Unspecified) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (target != null) {
                    IconButton({
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addCategory(Intent.CATEGORY_BROWSABLE))
                        } catch (_: ActivityNotFoundException) {
                            // No browser installed; the address can still be copied.
                        }
                    }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_url)) }
                }
                CopyButton(label) {
                    actions.copyPlain(address)
                    onCopied()
                }
            }
        },
    )
}

@Composable
private fun CopyButton(label: String, onCopy: () -> Unit) {
    IconButton(onCopy) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.copy_field, label)) }
}

@Composable
fun StrengthText(strength: Strength) {
    val colours = LocalVaultColors.current
    val (label, color) = when (strength) {
        Strength.VeryWeak -> R.string.strength_very_weak to colours.danger
        Strength.Weak -> R.string.strength_weak to colours.warning
        Strength.Good -> R.string.strength_good to colours.success
        Strength.VeryGood -> R.string.strength_very_good to colours.success
    }
    Text(stringResource(R.string.password_strength, stringResource(label)), color = color, style = MaterialTheme.typography.labelMedium)
}
