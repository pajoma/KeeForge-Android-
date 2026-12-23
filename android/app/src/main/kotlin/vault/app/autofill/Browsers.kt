package vault.app.autofill

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/**
 * Any app can claim to show any website. Only these browsers are believed, and only when they came
 * with the phone or from a store that checks who publishes a package.
 */
object Browsers {
    private val packages = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus", "org.mozilla.klar",
        "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.opera.mini.native", "com.vivaldi.browser",
        "com.duckduckgo.mobile.android", "com.sec.android.app.sbrowser", "org.torproject.torbrowser", "com.ecosia.android",
    )
    private val stores = setOf("com.android.vending", "org.fdroid.fdroid", "com.sec.android.app.samsungapps")

    fun isTrusted(context: Context, packageName: String): Boolean {
        if (packageName !in packages) return false
        return try {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            info.flags and ApplicationInfo.FLAG_SYSTEM != 0 ||
                context.packageManager.getInstallSourceInfo(packageName).installingPackageName in stores
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
