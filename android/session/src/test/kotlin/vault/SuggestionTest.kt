package vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionTest {
    @Test
    fun `the index holds no secret of any fixture`() {
        for (name in Fixtures.passwordOnly.keys) {
            val session = Fixtures.open(name)
            val index = session.suggestions().toString()
            for (row in session.allEntries()) {
                val entry = session.entry(row.id)!!
                val secrets = listOf(FieldId.Password) + entry.customFields.filter { it.value == FieldValue.Protected }.map { FieldId.Custom(it.name) } +
                    listOf(FieldId.UserName).filter { entry.username == FieldValue.Protected }
                for (secret in secrets.map { session.reveal(row.id, it) }.filter { it.length > 5 }) {
                    assertFalse("$name: ${row.title}", secret in index)
                }
            }
        }
    }

    private val session = database(
        """
        <Group><Name>Root</Name>
          ${login("Site", "https://me:hunter22@www.example.com/reset?token=abc")}
          ${login("App", "androidapp://com.example.notes")}
          ${login("Gone", "https://example.com", "<Times><Expires>True</Expires><ExpiryTime>2001-01-01T00:00:00Z</ExpiryTime></Times>")}
          <Group><Name>Hidden</Name><EnableSearching>False</EnableSearching>${login("Hidden", "https://example.com")}</Group>
        </Group>
        """,
    )

    @Test
    fun `only hosts and packages are kept, without expired or hidden logins`() {
        val index = session.suggestions()
        assertEquals(listOf("Site" to listOf("example.com"), "App" to listOf("androidapp://com.example.notes")), index.map { it.title to it.sites })
        assertEquals(listOf("Site"), Suggestion.forOrigin(index, "https://example.com").map { it.title })
        assertTrue(Suggestion.forOrigin(index, "https://pay.example.com").isEmpty())
        assertEquals(listOf("App"), Suggestion.forApp(index, "com.example.notes").map { it.title })
    }

    @Test
    fun `apps match by stored package, and by domain only as a possibility`() {
        assertEquals(listOf("App"), session.loginsForApp("com.example.notes").exact.map { it.title })
        val other = session.loginsForApp("com.example.shop")
        assertTrue(other.exact.isEmpty())
        assertEquals(listOf("Site"), other.possible.map { it.title })
        assertTrue(session.loginsForApp("com.examples.shop").run { exact + possible }.isEmpty())
    }

    private fun login(title: String, url: String, extra: String = "") =
        "<Entry>$extra<String><Key>Title</Key><Value>$title</Value></String><String><Key>URL</Key><Value>$url</Value></String>" +
            "<String><Key>Password</Key><Value>pw</Value></String></Entry>"
}
