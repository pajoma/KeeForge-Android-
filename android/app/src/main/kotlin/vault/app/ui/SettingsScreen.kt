package vault.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE
import android.view.autofill.AutofillManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vault.app.R
import vault.app.data.AutoLock
import vault.app.data.ClipboardClear
import vault.app.data.GracePeriod
import vault.app.data.PasswordInterval
import vault.app.data.Settings
import vault.app.data.Tile

private const val SOURCE_CODE = "https://github.com/KeeForge/KeeForge"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val app = app()
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val databases by app.library.databases.collectAsStateWithLifecycle()
    fun change(block: (Settings) -> Settings) = app.settings.update(block)

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            SectionTitle(stringResource(R.string.security))
            Card {
                Toggle(R.string.lock_in_background, settings.lockInBackground) { on -> change { it.copy(lockInBackground = on) } }
                Choice(R.string.auto_lock_timeout, settings.autoLock, AutoLock.entries, ::label) { value ->
                    change { it.copy(autoLock = value) }
                    app.autoLocker.onActivity()
                }
                Choice(R.string.clipboard_clear_timeout, settings.clipboardClear, ClipboardClear.entries, ::label) { value ->
                    change { it.copy(clipboardClear = value) }
                }
                Choice(R.string.require_master_password, settings.requirePassword, PasswordInterval.entries, ::label) { value ->
                    change { it.copy(requirePassword = value) }
                    if (value == PasswordInterval.Always) databases.forEach { app.savedKeys.delete(it.id) }
                }
                Choice(R.string.grace_period, settings.gracePeriod, GracePeriod.entries, ::label) { value -> change { it.copy(gracePeriod = value) } }
                Toggle(R.string.block_capture, settings.blockCapture) { on -> change { it.copy(blockCapture = on) } }
            }

            SectionTitle(stringResource(R.string.autofill))
            Card {
                AutofillServiceRow()
                databases.forEach { database ->
                    Toggle(stringResource(R.string.include_in_autofill), database.inAutofill, database.name) {
                        app.vaults.setAutofill(database.id, it, database.quickAutofill)
                    }
                    if (database.inAutofill) {
                        Toggle(stringResource(R.string.quick_autofill), database.quickAutofill, stringResource(R.string.quick_autofill_note)) {
                            app.vaults.setAutofill(database.id, true, it)
                        }
                    }
                }
            }

            SectionTitle(stringResource(R.string.display))
            Card {
                Toggle(R.string.search_protected, settings.searchProtected) { on -> change { it.copy(searchProtected = on) } }
                Toggle(R.string.show_password_strength, settings.showStrength) { on -> change { it.copy(showStrength = on) } }
            }
            SectionTitle(stringResource(R.string.show_tiles))
            Card {
                listOf(
                    Tile.All to R.string.all,
                    Tile.Codes to R.string.codes,
                    Tile.Tags to R.string.tags,
                    Tile.RecycleBin to R.string.recycle_bin,
                ).forEach { (tile, label) ->
                    Toggle(label, tile !in settings.hiddenTiles) { on ->
                        change { it.copy(hiddenTiles = if (on) it.hiddenTiles - tile else it.hiddenTiles + tile) }
                    }
                }
            }

            SectionTitle(stringResource(R.string.about))
            Card {
                val context = LocalContext.current
                val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                Row(stringResource(R.string.version), version)
                Row(stringResource(R.string.acknowledgments), stringResource(R.string.open_source_note))
                Row(stringResource(R.string.source_code), SOURCE_CODE) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_CODE)))
                    } catch (_: ActivityNotFoundException) {
                    }
                }
            }
        }
    }
}

/** Android alone decides which service is active; the switch only opens its dialog. */
@Composable
private fun AutofillServiceRow() {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(AutofillManager::class.java) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    val isActive = remember(refresh) { manager?.hasEnabledAutofillServices() == true }
    Toggle(stringResource(R.string.autofill_service), isActive) { on ->
        if (on) {
            try {
                context.startActivity(Intent(ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${context.packageName}")))
            } catch (_: ActivityNotFoundException) {
            }
        } else {
            manager?.disableAutofillServices()
            refresh++
        }
    }
}

private fun label(value: AutoLock) = when (value) {
    AutoLock.Immediately -> R.string.immediately
    AutoLock.Seconds30 -> R.string.seconds_30
    AutoLock.Minute1 -> R.string.minute_1
    AutoLock.Minutes5 -> R.string.minutes_5
    AutoLock.Never -> R.string.never
}

private fun label(value: ClipboardClear) = when (value) {
    ClipboardClear.Seconds10 -> R.string.seconds_10
    ClipboardClear.Seconds30 -> R.string.seconds_30
    ClipboardClear.Minute1 -> R.string.minute_1
    ClipboardClear.Never -> R.string.never
}

private fun label(value: PasswordInterval) = when (value) {
    PasswordInterval.Always -> R.string.always
    PasswordInterval.Days14 -> R.string.every_14_days
    PasswordInterval.Days30 -> R.string.every_30_days
    PasswordInterval.Never -> R.string.never
}

private fun label(value: GracePeriod) = when (value) {
    GracePeriod.AlwaysAsk -> R.string.always_ask
    GracePeriod.Seconds30 -> R.string.seconds_30
    GracePeriod.Minute1 -> R.string.minute_1
    GracePeriod.Minutes5 -> R.string.minutes_5
    GracePeriod.NeverAsk -> R.string.never_ask
}

@Composable
private fun Row(title: String, detail: String, onClick: (() -> Unit)? = null) = ItemRow(
    headlineContent = { Text(title) },
    supportingContent = { Text(detail) },
    modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
)

@Composable
private fun Toggle(label: Int, isOn: Boolean, onChange: (Boolean) -> Unit) = Toggle(stringResource(label), isOn, null, onChange)

@Composable
private fun Toggle(label: String, isOn: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) = ItemRow(
    headlineContent = { Text(label) },
    supportingContent = detail?.let { { Text(it) } },
    trailingContent = { Switch(isOn, null) },
    modifier = Modifier.toggleable(isOn, role = Role.Switch, onValueChange = onChange),
)

@Composable
private fun <T> Choice(label: Int, value: T, options: List<T>, name: (T) -> Int, onChange: (T) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    ItemRow(
        headlineContent = { Text(stringResource(label)) },
        trailingContent = {
            Box {
                Text(stringResource(name(value)), color = MaterialTheme.colorScheme.primary)
                DropdownMenu(isOpen, { isOpen = false }) {
                    options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(name(option))) },
                            leadingIcon = { RadioButton(option == value, null) },
                            onClick = {
                                isOpen = false
                                onChange(option)
                            },
                        )
                    }
                }
            }
        },
        modifier = Modifier.clickable { isOpen = true },
    )
}

/** A menu item with a check mark. */
@Composable
fun CheckItem(label: Int, isOn: Boolean, onChange: (Boolean) -> Unit) = DropdownMenuItem(
    text = { Text(stringResource(label)) },
    leadingIcon = { Checkbox(isOn, null) },
    onClick = { onChange(!isOn) },
)
