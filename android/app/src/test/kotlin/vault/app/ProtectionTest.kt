package vault.app

import android.content.ClipDescription
import android.content.ClipboardManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import vault.app.data.AutoLock
import vault.app.data.GracePeriod
import vault.app.data.Settings
import vault.app.security.AutoLocker
import vault.app.security.DelayedCall
import vault.app.security.DeviceOwner

@RunWith(RobolectricTestRunner::class)
class ProtectionTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private var time = 0L
    private var settings = Settings()
    private val locks = ArrayList<Boolean>()
    private var pending: (() -> Unit)? = null
    private var delay = 0L
    private val timer = object : DelayedCall {
        override fun schedule(delayMillis: Long, block: () -> Unit) { delay = delayMillis; pending = block }
        override fun cancel() { pending = null }
    }
    private val locker = AutoLocker({ settings }, { time }, timer) { locks += it }

    @Test
    fun `leaving the app locks by default and keeps the clipboard`() {
        locker.onActivity()
        assertEquals(null, pending)
        locker.onBackground()
        assertEquals(listOf(true), locks)
    }

    @Test
    fun `inactivity locks after the timeout, counted from the last touch`() {
        settings = Settings(lockInBackground = false, autoLock = AutoLock.Minute1)
        locker.onActivity()
        assertEquals(60_000, delay)
        locker.onBackground()
        assertEquals(emptyList<Boolean>(), locks)
        time = 59_000
        locker.onForeground()
        assertEquals(emptyList<Boolean>(), locks)
        time += 60_000
        locker.onForeground()
        assertEquals("a frozen timer is caught up", listOf(false), locks)
        pending!!()
        assertEquals(2, locks.size)
    }

    @Test
    fun `the screen turning off always locks`() {
        settings = Settings(lockInBackground = false, autoLock = AutoLock.Never)
        locker.onBackground()
        locker.onScreenOff()
        assertEquals(listOf(false), locks)
    }

    @Test
    fun `the grace period starts with a confirmation and ends with leaving`() {
        var period = GracePeriod.AlwaysAsk
        val owner = DeviceOwner({ period }, { time })
        owner.confirmed()
        assertFalse(owner.isRecent())
        period = GracePeriod.Seconds30
        assertTrue(owner.isRecent())
        time += 30_000
        assertFalse(owner.isRecent())
        owner.confirmed()
        owner.forget()
        assertFalse(owner.isRecent())
    }

    @Test
    fun `copies are marked sensitive and cleared after the timeout`() {
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        app.clipboard.copy("secret")
        assertTrue(clipboard.primaryClipDescription!!.extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
        ShadowLooper.idleMainLooper(29, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(clipboard.hasPrimaryClip())
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertFalse(clipboard.hasPrimaryClip())
    }

    @Test
    fun `something copied elsewhere is left alone`() {
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        app.clipboard.copy("secret")
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("other", "text"))
        app.clipboard.clear()
        assertEquals("text", clipboard.primaryClip!!.getItemAt(0).text)
    }
}
