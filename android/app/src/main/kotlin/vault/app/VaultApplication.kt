package vault.app

import android.app.ActivityManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import vault.Argon2
import vault.KdfLimits
import vault.app.data.DatabaseFiles
import vault.app.data.DatabaseLibrary
import vault.app.data.SettingsStore
import vault.app.data.SuggestionIndex
import vault.app.security.AutoLocker
import vault.app.security.DelayedCall
import vault.app.security.DeviceOwner
import vault.app.security.KeystoreSavedKeys
import vault.app.security.SavedKeys
import vault.app.security.SecretClipboard

/** Builds and holds the objects that live as long as the process. */
open class VaultApplication : Application() {
    /** Tests replace both: they need native code and hardware the JVM lacks. */
    protected open fun createArgon2(): Argon2 = NativeArgon2
    protected open fun createSavedKeys(): SavedKeys = KeystoreSavedKeys(this)

    lateinit var settings: SettingsStore private set
    lateinit var library: DatabaseLibrary private set
    lateinit var files: DatabaseFiles private set
    lateinit var suggestions: SuggestionIndex private set
    lateinit var savedKeys: SavedKeys private set
    lateinit var vaults: Vaults private set
    lateinit var clipboard: SecretClipboard private set
    lateinit var deviceOwner: DeviceOwner private set
    lateinit var autoLocker: AutoLocker private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        library = DatabaseLibrary(this)
        files = DatabaseFiles(this)
        suggestions = SuggestionIndex(this)
        savedKeys = createSavedKeys()
        vaults = Vaults(library, files, savedKeys, suggestions, { settings.settings.value }, createArgon2(), kdfLimits())
        clipboard = SecretClipboard(this) { settings.settings.value.clipboardClear }
        deviceOwner = DeviceOwner({ settings.settings.value.gracePeriod })
        autoLocker = AutoLocker({ settings.settings.value }, SystemClock::elapsedRealtime, HandlerCall()) { keepClipboard ->
            lockAll(keepClipboard)
        }

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = autoLocker.onForeground()

            override fun onStop(owner: LifecycleOwner) {
                deviceOwner.forget()
                autoLocker.onBackground()
            }
        })
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = autoLocker.onScreenOff()
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
        )
    }

    fun lockByHand(id: String) {
        deviceOwner.forget()
        clipboard.clear()
        vaults.lockByHand(id)
    }

    private fun lockAll(keepClipboard: Boolean) {
        deviceOwner.forget()
        if (!keepClipboard) clipboard.clear()
        vaults.lockAll()
    }

    /** A header may ask for more memory than Android lets the app use without killing it. */
    private fun kdfLimits(): KdfLimits {
        val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return KdfLimits(peakMemoryBytes = memory.totalMem / 2)
    }

    private class HandlerCall : DelayedCall {
        private val handler = Handler(Looper.getMainLooper())

        override fun schedule(delayMillis: Long, block: () -> Unit) {
            cancel()
            handler.postDelayed(block, delayMillis)
        }

        override fun cancel() = handler.removeCallbacksAndMessages(null)
    }

    companion object {
        fun of(context: Context): VaultApplication = context.applicationContext as VaultApplication
    }
}
