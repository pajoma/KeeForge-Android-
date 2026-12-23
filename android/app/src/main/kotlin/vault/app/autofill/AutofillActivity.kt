package vault.app.autofill

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vault.DatabaseLockedException
import vault.DatabaseSession
import vault.EntryRow
import vault.FieldId
import vault.SiteMatches
import vault.app.R
import vault.app.VaultApplication
import vault.app.protectScreen
import vault.app.ui.BackButton
import vault.app.ui.Card
import vault.app.ui.EntryItem
import vault.app.ui.ItemRow
import vault.app.ui.SectionTitle
import vault.app.ui.UnlockForm
import vault.app.ui.VaultTheme
import vault.app.ui.app
import vault.app.ui.load

/** Unlocks if needed, lets the user pick if needed, and hands one login to the asking screen. */
class AutofillActivity : FragmentActivity() {
    private val form: LoginForm<AutofillId> by lazy {
        fun id(name: String) = IntentCompat.getParcelableExtra(intent, name, AutofillId::class.java)
        LoginForm(id(USERNAME), id(PASSWORD), id(CODE), null)
    }
    private val requester: Requester by lazy {
        intent.getStringExtra(ORIGIN)?.let(Requester::Site) ?: Requester.App(intent.getStringExtra(PACKAGE).orEmpty())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        protectScreen()
        val database = intent.getStringExtra(DATABASE).orEmpty()
        val entry = intent.getStringExtra(ENTRY)?.let(UUID::fromString)
        setContent { VaultTheme { Content(database, entry) } }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        VaultApplication.of(this).autoLocker.onActivity()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Content(suggested: String, entry: UUID?) {
        val app = app()
        val open by app.vaults.open.collectAsStateWithLifecycle()
        val databases = app.library.databases.value.filter { it.inAutofill && app.files.hasOfflineCopy(it.id) }
        var chosen by remember { mutableStateOf(suggested.ifEmpty { databases.singleOrNull()?.id }) }
        val database = databases.firstOrNull { it.id == chosen }
        val session = database?.let { open[it.id]?.session }
        var isPicking by remember { mutableStateOf(entry == null) }

        if (session != null && entry != null && !isPicking) {
            LaunchedEffect(session) {
                // The index may be older than the database: fill only what still belongs to the requester.
                val stillMatches = session.read { matches().exact.any { it.id == entry } } == true
                if (!stillMatches || !fill(session, entry)) isPicking = true
            }
            return
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(database?.name ?: stringResource(R.string.databases)) },
                    navigationIcon = { BackButton(::finish) },
                )
            },
        ) { padding ->
            when {
                database == null -> LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp)) {
                    items(databases, { it.id }) {
                        Card(Modifier.padding(bottom = 8.dp)) {
                            ItemRow(headlineContent = { Text(it.name) }, modifier = Modifier.clickable { chosen = it.id })
                        }
                    }
                }
                session == null -> UnlockForm(database, Modifier.padding(padding), offline = true)
                else -> Picker(session, Modifier.padding(padding))
            }
        }
    }

    @Composable
    private fun Picker(session: DatabaseSession, modifier: Modifier) {
        var query by remember { mutableStateOf("") }
        var picked by remember { mutableStateOf<UUID?>(null) }
        val matches = session.load { matches() }
        val logins = session.load(query) { logins(query) }.orEmpty()
        LaunchedEffect(picked) { picked?.let { fill(session, it) } }
        Column(modifier) {
            OutlinedTextField(
                query,
                {
                    query = it
                    VaultApplication.of(this@AutofillActivity).autoLocker.onActivity()
                },
                Modifier.fillMaxWidth().padding(16.dp),
                label = { Text(stringResource(R.string.search)) },
                singleLine = true,
            )
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp)) {
                fun section(title: Int, key: String, rows: List<EntryRow>) {
                    if (rows.isEmpty()) return
                    item { SectionTitle(stringResource(title)) }
                    items(rows, { "$key-${it.id}" }) { row -> EntryItem(session, row, showStrength = false) { picked = row.id } }
                }
                if (query.isBlank() && matches != null) {
                    section(R.string.matches, "exact", matches.exact)
                    section(R.string.other_matches, "possible", matches.possible)
                }
                section(R.string.all_entries, "all", logins)
            }
        }
    }

    private fun DatabaseSession.matches(): SiteMatches<EntryRow> = when (val asking = requester) {
        is Requester.Site -> loginsFor(asking.origin)
        is Requester.App -> loginsForApp(asking.packageName)
    }

    private suspend fun <T> DatabaseSession.read(block: DatabaseSession.() -> T): T? = withContext(Dispatchers.Default) {
        try {
            block()
        } catch (_: DatabaseLockedException) {
            null
        }
    }

    /** Hands the login over and closes; false when the entry has nothing for this form. */
    private suspend fun fill(session: DatabaseSession, entry: UUID): Boolean {
        val values = session.read {
            listOf(
                form.username to reveal(entry, FieldId.UserName),
                form.password to reveal(entry, FieldId.Password),
                form.code to code(entry)?.code.orEmpty(),
            )
        }.orEmpty().filter { (id, value) -> id != null && value.isNotEmpty() }
        if (values.isEmpty()) return false
        @Suppress("DEPRECATION") // The replacement needs Android 13.
        val dataset = Dataset.Builder(RemoteViews(packageName, R.layout.autofill_item)).apply {
            values.forEach { (id, value) -> id?.let { setValue(it, AutofillValue.forText(value)) } }
        }.build()
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
        finish()
        return true
    }

    companion object {
        private const val USERNAME = "username"
        private const val PASSWORD = "password"
        private const val CODE = "code"
        private const val ORIGIN = "origin"
        private const val PACKAGE = "package"
        private const val DATABASE = "database"
        private const val ENTRY = "entry"

        internal fun intent(context: Context, form: LoginForm<AutofillId>, requester: Requester, offer: Offer): Intent =
            Intent(context, AutofillActivity::class.java).apply {
                putExtra(USERNAME, form.username)
                putExtra(PASSWORD, form.password)
                putExtra(CODE, form.code)
                when (requester) {
                    is Requester.Site -> putExtra(ORIGIN, requester.origin)
                    is Requester.App -> putExtra(PACKAGE, requester.packageName)
                }
                putExtra(DATABASE, offer.database)
                putExtra(ENTRY, offer.entry)
            }
    }
}
