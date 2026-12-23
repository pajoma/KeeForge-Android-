package vault.app.security

import vault.app.data.AutoLock
import vault.app.data.Settings

/** Runs a block once after a delay; scheduling again replaces the last one. */
interface DelayedCall {
    fun schedule(delayMillis: Long, block: () -> Unit)
    fun cancel()
}

/**
 * Decides when open databases lock: when the app leaves the foreground, when the screen turns off,
 * and after a time without touches or typing.
 */
class AutoLocker(
    private val settings: () -> Settings,
    private val now: () -> Long,
    private val timer: DelayedCall,
    private val lock: (keepClipboard: Boolean) -> Unit,
) {
    private var deadline: Long? = null

    fun onActivity() {
        val seconds = settings().autoLock.seconds
        if (seconds == null || seconds == 0L) {
            deadline = null
            timer.cancel()
            return
        }
        deadline = now() + seconds * 1000
        timer.schedule(seconds * 1000) { lock(false) }
    }

    /** Copying a password and switching to the app that needs it must work, so the clipboard stays. */
    fun onBackground() {
        val current = settings()
        if (current.lockInBackground || current.autoLock == AutoLock.Immediately) lock(true)
    }

    /** The timer may have been frozen with the process. */
    fun onForeground() {
        val end = deadline
        if (end != null && now() >= end) lock(false) else onActivity()
    }

    fun onScreenOff() = lock(false)
}
