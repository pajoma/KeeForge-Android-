package vault.app.security

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import vault.app.VaultApplication
import vault.app.data.ClipboardClear

/** Copies values and takes them off the clipboard again. */
class SecretClipboard(private val context: Context, private val timeout: () -> ClipboardClear) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val clearLater = Runnable { clear() }
    private var hasCopy = false

    fun copy(value: String) {
        val clip = ClipData.newPlainText(LABEL, value)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        clipboard.setPrimaryClip(clip)
        hasCopy = true
        cancel()
        val delay = (timeout().seconds ?: return) * 1000
        handler.postDelayed(clearLater, delay)
        // The system may freeze the process once the user pastes elsewhere; the alarm wakes it.
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delay, alarm())
    }

    /**
     * Removes the app's own copy. In the background Android hides whose content the clipboard holds,
     * so it is cleared then in any case: a password left behind is worse than a lost copy.
     */
    fun clear() {
        cancel()
        if (!hasCopy) return
        hasCopy = false
        val description = clipboard.primaryClipDescription
        if (description == null || description.label == LABEL) clipboard.clearPrimaryClip()
    }

    /** After a restart of the process nothing remembers the copy, but the alarm only exists for one. */
    internal fun clearFromAlarm() {
        hasCopy = true
        clear()
    }

    private fun cancel() {
        handler.removeCallbacks(clearLater)
        alarms.cancel(alarm())
    }

    private fun alarm(): PendingIntent =
        PendingIntent.getBroadcast(context, 0, Intent(context, ClearClipboardReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)

    private companion object {
        const val LABEL = "vault"
    }
}

class ClearClipboardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = VaultApplication.of(context).clipboard.clearFromAlarm()
}
