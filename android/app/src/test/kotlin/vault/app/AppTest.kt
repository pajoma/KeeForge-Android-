package vault.app

import android.content.ClipboardManager
import android.view.WindowManager
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import vault.app.data.GracePeriod

/** Real time, not test time: a busy machine can need far longer than the app does. */
private const val PATIENCE = 60_000L

/** Walks through the running app without an emulator. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class AppTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app = RuntimeEnvironment.getApplication() as TestApplication

    /** On failure, says what the screen showed instead. */
    private fun waitFor(text: String) = try {
        compose.waitUntil(PATIENCE) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    } catch (error: ComposeTimeoutException) {
        throw AssertionError("No \"$text\" in:\n" + compose.onAllNodes(isRoot()).printToString(maxDepth = 30), error)
    }

    private fun unlock(password: String) {
        compose.onNodeWithTag("master-password").performTextInput(password)
        compose.onNodeWithText("Unlock").performClick()
    }

    @Test
    fun `the app starts with an empty list and reaches its settings`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithText("No Databases").assertIsDisplayed()
            compose.onNodeWithContentDescription("Add Database").assertIsDisplayed()
            scenario.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
            compose.onNodeWithContentDescription("Settings").performClick()
            for (section in listOf("Security", "Autofill", "Display", "About")) {
                compose.onAllNodesWithText(section).onFirst().performScrollTo().assertIsDisplayed()
            }
        }
    }

    @Test
    fun `unlock, browse, reveal, search and lock`() {
        app.library.add(saved("kitchen-sink.kdbx"))
        // The system's own prompt cannot be answered here; the next test checks that it is asked.
        app.settings.update { it.copy(gracePeriod = GracePeriod.NeverAsk) }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("kitchen-sink").performClick()
            unlock("wrong")
            waitFor("Couldn't Unlock Database")
            compose.onNodeWithContentDescription("Show master password").performClick()
            compose.onNodeWithTag("master-password").performTextInput("x")
            compose.onNodeWithContentDescription("Back").performClick()

            compose.onNodeWithText("kitchen-sink").performClick()
            unlock("testpassword123")
            waitFor("Groups")
            compose.onNodeWithText("17").assertIsDisplayed()

            compose.onNodeWithText("All").performClick()
            waitFor("Alpha Login")
            compose.onNodeWithText("Alpha Login").performClick()
            waitFor("•".repeat(12))
            compose.onNodeWithContentDescription("Show Password").performClick()
            waitFor("GroupTagAlpha1")
            compose.onNodeWithContentDescription("Back").performClick()

            compose.onNodeWithContentDescription("Search").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("custom-secret")
            waitFor("Protected Custom")
            compose.onNodeWithText("Protected Custom").performTouchInput { longClick() }
            compose.onNodeWithText("Copy Password").assertIsDisplayed()
            compose.onNodeWithText("Copy Username").performClick()

            compose.onNodeWithContentDescription("Lock Database").performClick()
            compose.waitUntil(PATIENCE) { compose.onAllNodes(hasText("Protected Custom")).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithTag("master-password").assertIsDisplayed()
            assertTrue(app.vaults.open.value.isEmpty())
        }
    }

    @Test
    fun `quick launch opens its database and codes are listed large`() {
        val database = saved("kitchen-sink.kdbx")
        app.library.add(database)
        app.library.setQuickLaunch(database.id, true)
        ActivityScenario.launch(MainActivity::class.java).use {
            unlock("testpassword123")
            waitFor("Groups")
            compose.onNodeWithText("Codes").performClick()
            waitFor("TOTP Login")
            compose.waitUntil(PATIENCE) { compose.onAllNodes(codeText()).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun `a password stays hidden until the owner is confirmed`() {
        val database = saved(QUICK)
        app.library.add(database)
        app.library.setQuickLaunch(database.id, true)
        ActivityScenario.launch(MainActivity::class.java).use {
            unlock("argon2id")
            waitFor("All")
            compose.onNodeWithText("All").performClick()
            waitFor("Argon2id Entry")
            compose.onNodeWithText("Argon2id Entry").performClick()
            waitFor("•".repeat(12))
            compose.onNodeWithContentDescription("Show Password").performClick()
            compose.onNodeWithContentDescription("Copy Password").performClick()
            compose.mainClock.advanceTimeBy(2_000)
            compose.waitForIdle()
            assertTrue(compose.onAllNodesWithText("Argon2idSecret1").fetchSemanticsNodes().isEmpty())
            assertFalse(app.getSystemService(ClipboardManager::class.java).hasPrimaryClip())
        }
    }

    /** A list laid over the message would hide it from screen readers. */
    private fun assertNoListCovers(message: String) {
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.onAllNodes(hasScrollToIndexAction()).assertCountEquals(0)
    }

    @Test
    fun `no list covers the message that there are no databases`() {
        ActivityScenario.launch(MainActivity::class.java).use { assertNoListCovers("No Databases") }
    }

    @Test
    fun `no list covers the message that there are no tags`() {
        openQuickLaunch(QUICK, "argon2id") {
            compose.onNodeWithText("Tags").performClick()
            waitFor("No Tags")
            assertNoListCovers("No Tags")
        }
    }

    @Test
    fun `a lock removes an open entry`() {
        openQuickLaunch(QUICK, "argon2id") { scenario ->
            compose.onNodeWithText("All").performClick()
            waitFor("Argon2id Entry")
            compose.onNodeWithText("Argon2id Entry").performClick()
            waitFor("•".repeat(12))
            assertLockLeadsToUnlock(scenario)
        }
    }

    @Test
    fun `a lock removes the tag list`() {
        openQuickLaunch("kitchen-sink.kdbx", "testpassword123") { scenario ->
            compose.onNodeWithText("Tags").performClick()
            waitFor("shared")
            assertLockLeadsToUnlock(scenario)
        }
    }

    private fun openQuickLaunch(fixture: String, password: String, check: (ActivityScenario<MainActivity>) -> Unit) {
        val database = saved(fixture)
        app.library.add(database)
        app.library.setQuickLaunch(database.id, true)
        ActivityScenario.launch(MainActivity::class.java).use {
            unlock(password)
            waitFor("All")
            check(it)
        }
    }

    private fun assertLockLeadsToUnlock(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { app.vaults.lockAll() }
        waitFor("Unlock")
        compose.onNodeWithTag("master-password").assertIsDisplayed()
    }

    private fun codeText() = androidx.compose.ui.test.SemanticsMatcher("shows a grouped code") { node ->
        node.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }
            ?.any { Regex("\\d{3} \\d{3}").matches(it.text) } == true
    }
}
