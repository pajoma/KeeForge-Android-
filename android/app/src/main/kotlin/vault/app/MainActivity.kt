package vault.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import vault.app.ui.VaultApp
import vault.app.ui.VaultTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        protectScreen()
        setContent { VaultTheme { VaultApp() } }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        VaultApplication.of(this).autoLocker.onActivity()
    }
}

/** Keeps content out of screenshots and recordings by setting, and out of the recent apps always. */
fun FragmentActivity.protectScreen() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
    fun apply(isBlocked: Boolean) =
        window.setFlags(if (isBlocked) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
    val settings = VaultApplication.of(this).settings.settings
    // Before the first frame, not only once the flow is collected.
    apply(settings.value.blockCapture)
    lifecycleScope.launch { settings.map { it.blockCapture }.distinctUntilChanged().collect(::apply) }
}
