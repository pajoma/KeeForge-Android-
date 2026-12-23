package vault.app

import android.text.InputType
import android.view.View
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import vault.app.autofill.Browsers
import vault.app.autofill.FormField
import vault.app.autofill.LoginForm
import vault.app.autofill.LoginForms
import vault.app.autofill.Requester
import vault.app.autofill.VaultAutofillService

@RunWith(RobolectricTestRunner::class)
class AutofillTest {
    private val text = InputType.TYPE_CLASS_TEXT
    private val secret = text or InputType.TYPE_TEXT_VARIATION_PASSWORD

    @Test
    fun `forms are recognised by hints, HTML and position`() {
        assertEquals(
            LoginForm("u", "p", null, null),
            LoginForms.find(listOf(FormField("u", hints = listOf(View.AUTOFILL_HINT_USERNAME), inputType = text), FormField("p", hints = listOf(View.AUTOFILL_HINT_PASSWORD), inputType = secret))),
        )
        assertEquals(
            LoginForm("u", "p", null, "https://example.com"),
            LoginForms.find(
                listOf(
                    FormField("search", "https://example.com", htmlType = "search"),
                    FormField("u", "https://example.com", htmlType = "text", names = "field1"),
                    FormField("p", "https://example.com", htmlType = "password"),
                ),
            ),
        )
        assertEquals(LoginForm("u", null, null, null), LoginForms.find(listOf(FormField("u", names = "login_email", inputType = text))))
        assertEquals(LoginForm(null, null, "c", "https://a.com"), LoginForms.find(listOf(FormField("c", "https://a.com", htmlType = "text", autocomplete = "one-time-code"))))
    }

    @Test
    fun `new passwords, plain text and foreign frames are left alone`() {
        assertNull(LoginForms.find(listOf(FormField("n", htmlType = "password", autocomplete = "new-password"))))
        assertNull(LoginForms.find(listOf(FormField("m", names = "message", inputType = text))))
        val framed = LoginForms.find(listOf(FormField("u", "https://a.com", htmlType = "text", names = "user"), FormField("p", "https://evil.test", htmlType = "password")))
        assertEquals(LoginForm(null, "p", null, "https://evil.test"), framed)
    }

    @Test
    fun `only known browsers may name a website`() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(Browsers.isTrusted(app, "com.evil.browser"))
        assertFalse("not installed", Browsers.isTrusted(app, "com.android.chrome"))
    }

    @Test
    fun `offers come from the index while locked and respect the settings`() {
        val app = RuntimeEnvironment.getApplication() as TestApplication
        val site = Requester.Site("https://argon2id.example.com")
        val database = saved(QUICK).also(app.library::add)
        assertNull("never unlocked, so nothing to fill from", VaultAutofillService.offers(app, site))
        runBlocking { assertEquals(UnlockResult.Opened, app.vaults.unlock(database.id, "argon2id", null)) }
        app.vaults.lockAll()
        assertEquals("argon2id-user", VaultAutofillService.offers(app, site)!!.single().label)
        assertEquals(emptyList<Any>(), VaultAutofillService.offers(app, Requester.Site("https://other.test")))
        assertEquals(emptyList<Any>(), VaultAutofillService.offers(app, Requester.App("com.evil.app")))
        app.vaults.setAutofill(database.id, isIncluded = true, isQuick = false)
        assertNull("only an offer to unlock", VaultAutofillService.offers(app, site)!!.single().entry)
        app.vaults.setAutofill(database.id, isIncluded = false, isQuick = false)
        assertNull(VaultAutofillService.offers(app, site))
    }
}
