package vault.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vault.app.R
import vault.app.VaultApplication
import vault.app.data.SavedDatabase

/** Returns the database already listed for the file instead of adding it twice. */
suspend fun VaultApplication.addDatabase(uri: Uri): SavedDatabase? = withContext(Dispatchers.IO) {
    library.sameFile(uri.toString())?.let { return@withContext it }
    files.keepAccess(uri)
    val description = files.describe(uri)
    val name = description.fileName.substringBeforeLast('.').ifEmpty { description.fileName }
    library.add(SavedDatabase(name = name, uri = uri.toString(), fileName = description.fileName, source = description.source))
    null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatabasesScreen(onOpen: (String) -> Unit, onSettings: () -> Unit) {
    val app = app()
    val databases by app.library.databases.collectAsStateWithLifecycle()
    val open by app.vaults.open.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var duplicate by remember { mutableStateOf<SavedDatabase?>(null) }
    var renaming by remember { mutableStateOf<SavedDatabase?>(null) }
    var removing by remember { mutableStateOf<SavedDatabase?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { duplicate = app.addDatabase(uri) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.databases)) },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
                },
            )
        },
        floatingActionButton = {
            // Storage apps report KeePass files under many types, so every file can be picked.
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.add_database)) },
                // Material hides the text from screen readers and reads the icon's label instead.
                icon = { Icon(Icons.Outlined.Add, stringResource(R.string.add_database)) },
                onClick = { picker.launch(arrayOf("*/*")) },
            )
        },
    ) { padding ->
        if (databases.isEmpty()) {
            Box(Modifier.padding(padding)) {
                EmptyMessage(stringResource(R.string.no_databases), stringResource(R.string.no_databases_hint))
            }
            // Even an empty list would cover the message for screen readers.
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)) {
            items(databases, { it.id }) { database ->
                Card(Modifier.padding(bottom = 8.dp)) {
                    ItemRow(
                        headlineContent = { Text(database.name) },
                        supportingContent = { Text(listOf(database.fileName, database.source).filter(String::isNotEmpty).joinToString(" · ")) },
                        overlineContent = if (database.quickLaunch) ({ Text(stringResource(R.string.quick_launch)) }) else null,
                        leadingContent = { Icon(if (database.id in open) Icons.Outlined.LockOpen else Icons.Outlined.Lock, null) },
                        trailingContent = {
                            DatabaseMenu(database, onRename = { renaming = database }, onRemove = { removing = database })
                        },
                        modifier = Modifier.clickable { onOpen(database.id) },
                    )
                }
            }
        }
    }

    duplicate?.let { existing ->
        AlertDialog(
            onDismissRequest = { duplicate = null },
            title = { Text(stringResource(R.string.already_added_title)) },
            text = { Text(stringResource(R.string.already_added, existing.name)) },
            confirmButton = { TextButton({ duplicate = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
    renaming?.let { database ->
        var name by remember(database) { mutableStateOf(database.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.rename_database)) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = {
                        app.library.update(database.id) { it.copy(name = name.trim()) }
                        renaming = null
                    },
                    enabled = name.isNotBlank(),
                ) { Text(stringResource(R.string.rename)) }
            },
            dismissButton = { TextButton({ renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    removing?.let { database ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.remove_database_title)) },
            text = { Text(stringResource(R.string.remove_database, database.name)) },
            confirmButton = {
                TextButton({
                    app.vaults.remove(database.id)
                    removing = null
                }) { Text(stringResource(R.string.remove), color = LocalVaultColors.current.danger) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun DatabaseMenu(database: SavedDatabase, onRename: () -> Unit, onRemove: () -> Unit) {
    val app = app()
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
    DropdownMenu(isOpen, { isOpen = false }) {
        CheckItem(R.string.quick_launch, database.quickLaunch) { app.library.setQuickLaunch(database.id, it) }
        CheckItem(R.string.auto_unlock, database.autoUnlock) { on -> app.library.update(database.id) { it.copy(autoUnlock = on) } }
        CheckItem(R.string.include_in_autofill, database.inAutofill) { app.vaults.setAutofill(database.id, it, database.quickAutofill) }
        if (database.inAutofill) {
            CheckItem(R.string.quick_autofill, database.quickAutofill) { app.vaults.setAutofill(database.id, true, it) }
        }
        DropdownMenuItem({ Text(stringResource(R.string.rename)) }, { isOpen = false; onRename() })
        DropdownMenuItem({ Text(stringResource(R.string.remove)) }, { isOpen = false; onRemove() })
    }
}
