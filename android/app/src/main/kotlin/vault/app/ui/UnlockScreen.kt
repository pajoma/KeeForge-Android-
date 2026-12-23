package vault.app.ui

import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import vault.app.Problem
import vault.app.R
import vault.app.UnlockResult
import vault.app.VaultApplication
import vault.app.data.SavedDatabase
import vault.app.security.DeviceOwner

/** Holds a running unlock across rotation. */
class UnlockViewModel : ViewModel() {
    /** Never saved with the instance state, unlike a remembered text field. */
    val password = TextFieldState()
    private val busy = MutableStateFlow(false)
    private val problem = MutableStateFlow<UnlockResult.Failed?>(null)
    val isBusy: StateFlow<Boolean> = busy
    val failure: StateFlow<UnlockResult.Failed?> = problem

    fun unlock(app: VaultApplication, database: SavedDatabase, offline: Boolean = false) = run {
        app.vaults.unlock(database.id, password.text.toString(), database.keyFileUri?.let(Uri::parse), offline)
    }

    fun unlockWithBiometrics(app: VaultApplication, activity: FragmentActivity, database: SavedDatabase, offline: Boolean = false) = run {
        val cipher = app.savedKeys.cipher(database.id)
        if (cipher == null) {
            app.savedKeys.delete(database.id)
            return@run UnlockResult.Failed(Problem.SavedKeyGone, "")
        }
        val unlocked = DeviceOwner.unlock(activity, activity.getString(R.string.unlock_to_fill, database.name), cipher)
            ?: return@run null
        val key = app.savedKeys.open(database.id, unlocked) ?: return@run UnlockResult.Failed(Problem.SavedKeyGone, "")
        app.vaults.unlock(database.id, key, offline)
    }

    private fun run(attempt: suspend () -> UnlockResult?) {
        if (busy.value) return
        busy.value = true
        problem.value = null
        viewModelScope.launch {
            try {
                val result = attempt()
                problem.value = result as? UnlockResult.Failed
                if (result == UnlockResult.Opened) password.clearText()
            } finally {
                busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnlockScreen(id: String, onBack: () -> Unit) {
    val app = app()
    val databases by app.library.databases.collectAsStateWithLifecycle()
    val database = databases.firstOrNull { it.id == id } ?: return
    Scaffold(
        topBar = { TopAppBar(title = { Text(database.name) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        UnlockForm(database, Modifier.padding(padding))
    }
}

/** Shared by the app and Autofill, which passes [offline] to keep every file provider out of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnlockForm(database: SavedDatabase, modifier: Modifier = Modifier, offline: Boolean = false) {
    val app = app()
    val activity = LocalActivity.current as? FragmentActivity
    val model = viewModel<UnlockViewModel>(key = database.id)
    val isBusy by model.isBusy.collectAsStateWithLifecycle()
    val failure by model.failure.collectAsStateWithLifecycle()
    var isShown by remember { mutableStateOf(false) }
    val canUseBiometrics = remember(database, isBusy) { app.vaults.canUseSavedKey(database.id) }
    var waitMillis by remember { mutableLongStateOf(0) }
    LaunchedEffect(isBusy) {
        do {
            waitMillis = app.vaults.waitMillis(database.id)
            delay(250)
        } while (waitMillis > 0)
    }
    LaunchedEffect(database.id) {
        if (activity != null && (app.vaults.takeAutoUnlock(database.id) || offline && canUseBiometrics)) {
            model.unlockWithBiometrics(app, activity, database, offline)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            app.files.keepAccess(uri)
            app.library.update(database.id) { it.copy(keyFileUri = uri.toString(), keyFileName = app.files.describe(uri).fileName) }
        }
    }
    val canUnlock = !isBusy && waitMillis == 0L && (model.password.text.isNotEmpty() || database.keyFileUri != null)
    val unlock = { if (canUnlock) model.unlock(app, database, offline) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OutlinedSecureTextField(
            state = model.password,
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().testTag("master-password"),
            enabled = !isBusy,
            label = { Text(stringResource(R.string.master_password)) },
            textObfuscationMode = if (isShown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            onKeyboardAction = { unlock() },
            trailingIcon = {
                IconButton({ isShown = !isShown }) {
                    Icon(
                        if (isShown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        stringResource(if (isShown) R.string.hide_master_password else R.string.show_master_password),
                    )
                }
            },
        )
        Row(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.key_file), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (!offline) {
                TextButton({ picker.launch(arrayOf("*/*")) }, enabled = !isBusy) {
                    Text(database.keyFileName ?: stringResource(R.string.select_key_file))
                }
            }
            if (database.keyFileUri != null && !offline) {
                IconButton({ app.library.update(database.id) { it.copy(keyFileUri = null, keyFileName = null) } }) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.remove_key_file))
                }
            }
        }
        Button(unlock, Modifier.widthIn(max = 480.dp).fillMaxWidth(), enabled = canUnlock) {
            Text(stringResource(R.string.unlock))
        }
        if (canUseBiometrics && activity != null) {
            OutlinedButton(
                { model.unlockWithBiometrics(app, activity, database, offline) },
                Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                enabled = !isBusy,
            ) {
                Icon(Icons.Outlined.Fingerprint, null, Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.biometric_unlock))
            }
        }
        if (isBusy) {
            CircularProgressIndicator()
            Text(stringResource(R.string.unlocking))
        }
        if (waitMillis > 0) {
            Text(stringResource(R.string.wait_before_retry, ((waitMillis + 999) / 1000).toInt()), color = LocalVaultColors.current.warning)
        }
        failure?.let { FailureCard(it) }
    }
}

@Composable
private fun FailureCard(failure: UnlockResult.Failed) {
    val app = app()
    val (title, message) = when (failure.problem) {
        Problem.WrongCredentials -> R.string.error_credentials_title to R.string.error_credentials
        Problem.NotKeePass -> R.string.error_not_keepass_title to R.string.error_not_keepass
        Problem.UnsupportedFormat -> R.string.error_format_title to R.string.error_format
        Problem.TooDemanding -> R.string.error_kdf_title to R.string.error_kdf
        Problem.Damaged -> R.string.error_damaged_title to R.string.error_damaged
        Problem.NoAccess -> R.string.error_access_title to R.string.error_access
        Problem.KeyFile -> R.string.error_credentials_title to R.string.key_file_unreadable
        Problem.SavedKeyGone -> R.string.key_unavailable_title to R.string.key_unavailable
    }
    Card(Modifier.widthIn(max = 480.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = LocalVaultColors.current.danger)
            Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
            if (failure.problem != Problem.WrongCredentials && failure.problem != Problem.SavedKeyGone) {
                TextButton({ app.clipboard.copy("${failure.problem}: ${failure.detail}") }) {
                    Text(stringResource(R.string.copy_error_details))
                }
            }
        }
    }
}
