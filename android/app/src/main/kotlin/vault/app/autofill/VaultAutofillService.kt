package vault.app.autofill

import android.app.PendingIntent
import android.content.Context
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import vault.DatabaseLockedException
import vault.Suggestion
import vault.app.R
import vault.app.VaultApplication

/** A login offered below a field. */
data class Offer(val database: String, val entry: String?, val label: String, val detail: String)

/**
 * Offers logins by name only. Every choice opens [AutofillActivity], which alone reads a password,
 * so nothing secret reaches Android before the user picks it.
 */
class VaultAutofillService : AutofillService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onFillRequest(request: FillRequest, cancellation: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.last().structure
        val asking = structure.activityComponent.packageName
        val form = if (asking == packageName) null else LoginForms.find(LoginForms.fields(structure))
        if (form == null) {
            callback.onSuccess(null)
            return
        }
        val domain = form.domain
        val requester = if (domain != null && Browsers.isTrusted(this, asking)) Requester.Site(domain) else Requester.App(asking)
        val job = scope.launch {
            val offers = offers(VaultApplication.of(this@VaultAutofillService), requester)
            callback.onSuccess(if (offers == null) null else response(this@VaultAutofillService, form, requester, offers))
        }
        cancellation.setOnCancelListener { job.cancel() }
    }

    /** Saving logins comes with the editing milestone; the response never asks for it. */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()

    companion object {
        private const val MAX_OFFERS = 6
        private val requestCodes = AtomicInteger()

        /** Null when no database takes part. Reads the offline copies' state only, never a file provider. */
        internal fun offers(app: VaultApplication, requester: Requester): List<Offer>? {
            val databases = app.library.databases.value.filter { it.inAutofill && app.files.hasOfflineCopy(it.id) }
            if (databases.isEmpty()) return null
            return databases.flatMap { database ->
                val session = app.vaults.session(database.id)
                val index = if (session != null) {
                    try {
                        session.suggestions()
                    } catch (_: DatabaseLockedException) {
                        emptyList()
                    }
                } else if (database.quickAutofill) {
                    app.suggestions.read(database.id)
                } else {
                    return@flatMap listOf(Offer(database.id, null, app.getString(R.string.unlock_to_fill, database.name), ""))
                }
                val matches = when (requester) {
                    is Requester.Site -> Suggestion.forOrigin(index, requester.origin)
                    is Requester.App -> Suggestion.forApp(index, requester.packageName)
                }
                matches.map { Offer(database.id, it.entry.toString(), it.label, it.title) }
            }.take(MAX_OFFERS)
        }

        private fun response(context: Context, form: LoginForm<AutofillId>, requester: Requester, offers: List<Offer>): FillResponse {
            val all = Offer("", null, context.getString(R.string.show_all_logins), context.getString(R.string.app_name))
            return FillResponse.Builder().apply {
                (offers + all).forEach { offer -> addDataset(dataset(context, form, requester, offer)) }
            }.build()
        }

        @Suppress("DEPRECATION") // The replacement needs Android 13.
        private fun dataset(context: Context, form: LoginForm<AutofillId>, requester: Requester, offer: Offer): Dataset {
            val row = RemoteViews(context.packageName, R.layout.autofill_item).apply {
                setTextViewText(R.id.label, offer.label)
                setTextViewText(R.id.detail, offer.detail)
            }
            val intent = AutofillActivity.intent(context, form, requester, offer)
            // Immutable: the activity needs nothing the asking app could add.
            val pending = PendingIntent.getActivity(
                context,
                requestCodes.incrementAndGet(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
            )
            return Dataset.Builder(row).apply {
                listOfNotNull(form.username, form.password, form.code).forEach { setValue(it, null) }
                setAuthentication(pending.intentSender)
            }.build()
        }
    }
}
