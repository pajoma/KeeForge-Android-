package vault.app.security

import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import vault.app.R
import vault.app.data.GracePeriod

/** Confirms that the phone's owner is present before a protected value is shown or copied. */
class DeviceOwner(private val gracePeriod: () -> GracePeriod, private val now: () -> Long = SystemClock::elapsedRealtime) {
    private var confirmedAt: Long? = null

    /** A phone without screen lock or biometrics has nothing to ask for. */
    suspend fun confirm(activity: FragmentActivity): Boolean {
        if (isRecent()) return true
        val manager = BiometricManager.from(activity)
        if (manager.canAuthenticate(BIOMETRIC_STRONG or DEVICE_CREDENTIAL) != BiometricManager.BIOMETRIC_SUCCESS) return true
        val prompt = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.confirm_identity))
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        return (authenticate(activity, prompt, null) != null).also { if (it) confirmed() }
    }

    internal fun confirmed() {
        confirmedAt = now()
    }

    internal fun isRecent(): Boolean {
        val confirmed = confirmedAt ?: return gracePeriod() == GracePeriod.NeverAsk
        val seconds = gracePeriod().seconds ?: return true
        return now() - confirmed < seconds * 1000
    }

    /** Leaving the app or locking ends the grace period. */
    fun forget() {
        confirmedAt = null
    }

    companion object {
        fun hasStrongBiometrics(context: Context): Boolean =
            BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

        /** Shows the prompt that unlocks [cipher], or null when the user turned it down. */
        suspend fun unlock(activity: FragmentActivity, title: String, cipher: Cipher): Cipher? {
            val prompt = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(activity.getString(R.string.use_password))
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .setConfirmationRequired(false)
                .build()
            return authenticate(activity, prompt, BiometricPrompt.CryptoObject(cipher))?.cryptoObject?.cipher
        }

        private suspend fun authenticate(
            activity: FragmentActivity,
            info: BiometricPrompt.PromptInfo,
            crypto: BiometricPrompt.CryptoObject?,
        ): BiometricPrompt.AuthenticationResult? = suspendCancellableCoroutine { continuation ->
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (continuation.isActive) continuation.resume(result)
                }

                override fun onAuthenticationError(errorCode: Int, message: CharSequence) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            if (crypto == null) prompt.authenticate(info) else prompt.authenticate(info, crypto)
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }
}
