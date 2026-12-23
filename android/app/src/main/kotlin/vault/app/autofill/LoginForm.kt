package vault.app.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId

/** Who asks for a login: a website in a trusted browser, or an app. */
sealed interface Requester {
    data class Site(val origin: String) : Requester
    data class App(val packageName: String) : Requester
}

/** What decides a field's role. Generic in its ID, because Android's cannot be made in a unit test. */
data class FormField<T>(
    val id: T,
    val domain: String? = null,
    val hints: List<String> = emptyList(),
    val htmlType: String = "",
    val autocomplete: String = "",
    /** Resource ID, HTML name and ID, and the visible hint. */
    val names: String = "",
    val inputType: Int = 0,
)

data class LoginForm<T>(val username: T?, val password: T?, val code: T?, val domain: String?)

object LoginForms {
    private val codeNames = Regex("""otp|totp|2fa|mfa|two.?factor|one.?time|verification.?code|auth.?code""", RegexOption.IGNORE_CASE)
    private val userNames = Regex("""user|e.?mail|login|account|identifier|benutzer|konto""", RegexOption.IGNORE_CASE)

    /** Null when the page or screen holds nothing to sign in with. */
    fun <T> find(fields: List<FormField<T>>): LoginForm<T>? {
        val password = fields.firstOrNull { isPassword(it) }
        val code = fields.firstOrNull { it !== password && isCode(it) }
        val domain = (password ?: code)?.domain ?: fields.firstOrNull(::isUsername)?.domain
        // A frame of another site must not receive half of a login.
        val same = fields.filter { it.domain == domain && it !== password && it !== code && isText(it) }
        val username = same.firstOrNull { "username" in it.autocomplete || View.AUTOFILL_HINT_USERNAME in it.hints }
            ?: same.firstOrNull(::isUsername)
            ?: password?.let { field -> same.lastOrNull { fields.indexOf(it) < fields.indexOf(field) } }
        if (username == null && password == null && code == null) return null
        return LoginForm(username?.id, password?.id, code?.id, domain)
    }

    private fun isPassword(field: FormField<*>): Boolean {
        if ("new-password" in field.autocomplete || "newPassword" in field.hints || isCode(field)) return false
        if (View.AUTOFILL_HINT_PASSWORD in field.hints || field.htmlType == "password" || "current-password" in field.autocomplete) return true
        val variation = field.inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
        return variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD && "pass" in field.names.lowercase()
    }

    private fun isCode(field: FormField<*>) = "one-time-code" in field.autocomplete ||
        field.hints.any { it == "smsOTPCode" || it == "2faAppOTPCode" || it == "one-time-code" } ||
        field.autocomplete.isEmpty() && field.hints.isEmpty() && field.htmlType != "hidden" && codeNames.containsMatchIn(field.names)

    private fun isUsername(field: FormField<*>) = isText(field) && (
        field.hints.any { it == View.AUTOFILL_HINT_USERNAME || it == View.AUTOFILL_HINT_EMAIL_ADDRESS } ||
            "username" in field.autocomplete || "email" in field.autocomplete || field.htmlType == "email" ||
            userNames.containsMatchIn(field.names)
        )

    private fun isText(field: FormField<*>) = if (field.htmlType.isNotEmpty()) {
        field.htmlType in setOf("text", "email", "tel")
    } else {
        field.inputType and InputType.TYPE_MASK_CLASS in setOf(InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_PHONE)
    }

    /** Every fillable field of the screen, each with the domain of the frame around it. */
    fun fields(structure: AssistStructure): List<FormField<AutofillId>> {
        val found = ArrayList<FormField<AutofillId>>()
        fun visit(node: AssistStructure.ViewNode, outer: String?) {
            val domain = node.webDomain?.takeIf(String::isNotEmpty)?.let { "${node.webScheme ?: "https"}://$it" } ?: outer
            val id = node.autofillId
            val html = node.htmlInfo?.attributes.orEmpty().associate { it.first.lowercase() to it.second.orEmpty() }
            val isInput = node.htmlInfo?.tag.equals("input", ignoreCase = true) || node.autofillType == View.AUTOFILL_TYPE_TEXT
            if (id != null && isInput && node.visibility == View.VISIBLE) {
                found += FormField(
                    id = id,
                    domain = domain,
                    hints = node.autofillHints.orEmpty().toList(),
                    htmlType = html["type"].orEmpty().lowercase().ifEmpty { if (node.htmlInfo != null) "text" else "" },
                    autocomplete = html["autocomplete"].orEmpty().lowercase(),
                    names = listOfNotNull(node.idEntry, html["name"], html["id"], node.hint).joinToString(" "),
                    inputType = node.inputType,
                )
            }
            for (index in 0 until node.childCount) visit(node.getChildAt(index), domain)
        }
        for (index in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(index).rootViewNode, null)
        return found
    }
}
