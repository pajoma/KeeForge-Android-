package vault

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteMatchingTest {
    /** The cases KeeForge's own matcher and browser extension run. */
    @Test
    fun `KeeForge's shared cases match`() {
        val file = File(System.getProperty("fixtures"), "browser-bridge/site-matching.json")
        val cases = JsonParser.parseString(file.readText()).asJsonObject.getAsJsonArray("cases").map { it.asJsonObject }
        assertTrue(cases.size > 30)
        for (case in cases) {
            val entries = case.getAsJsonArray("entries").map { it.asJsonObject }
            val exact = ArrayList<String>()
            val possible = ArrayList<String>()
            for (entry in entries) {
                val id = entry["id"].asString
                val urls = entry.getAsJsonArray("urls").map { it.asString }
                val match = SiteMatcher.match(listOf(id to urls), case["origin"].asString)
                exact += match.exact
                possible += match.possible
            }
            val expected = case.getAsJsonArray("expected").map { it.asJsonObject["entry"].asString to it.asJsonObject["exact"].asBoolean }
            assertEquals(case["name"].asString, expected, exact.map { it to true } + possible.map { it to false })
        }
    }

    /** The Public Suffix List's own vectors. A leading empty label is ignored rather than rejected, as in KeeForge. */
    @Test
    fun `registrable domains match the list's vectors`() {
        val pattern = Regex("""^checkPublicSuffix\((?:'([^']*)'|null), (?:'([^']*)'|null)\);$""")
        val vectors = File(System.getProperty("siteVectors"), "test_psl.txt").readLines().mapNotNull(pattern::matchEntire)
            .map { it.groups[1]?.value to it.groups[2]?.value }
            .filter { (input, _) -> input != null && input !in setOf(".example.com", ".example.example") }
        assertTrue(vectors.size > 70)
        for ((input, expected) in vectors) {
            val host = SiteHost.parse(input!!)
            assertEquals(input, expected?.let { SiteHost.parse(it)?.name ?: it }, host?.registrableDomain)
        }
    }

    @Test
    fun `sites nobody owns alone are not related`() {
        fun possible(stored: String, origin: String) = SiteMatcher.match(listOf("e" to listOf(stored)), origin).run { exact + possible }
        assertEquals(listOf("e"), possible("https://login.example.com", "https://example.com"))
        assertEquals(emptyList<String>(), possible("https://account.github.io", "https://other.github.io"))
        assertEquals(emptyList<String>(), possible("https://example.com.evil.test", "https://example.com"))
        assertEquals(emptyList<String>(), possible("androidapp://com.mybank.app", "https://mybank.app"))
    }

    @Test
    fun `logins for a site leave out what cannot be filled`() {
        val session = database(
            """
            <Group><Name>Root</Name>
              ${login("Good", "https://example.com", "pw")}
              ${login("No password", "https://example.com", "")}
              ${login("Expired", "https://example.com", "pw", "<Times><Expires>True</Expires><ExpiryTime>2001-01-01T00:00:00Z</ExpiryTime></Times>")}
              ${login("Sibling", "https://shop.example.com", "pw")}
            </Group>
            """,
        )
        assertEquals(listOf("Good"), session.loginsFor("https://example.com").exact.map { it.title })
        val shop = session.loginsFor("https://pay.example.com")
        assertEquals(emptyList<String>(), shop.exact.map { it.title })
        assertEquals(setOf("Good", "Sibling"), shop.possible.map { it.title }.toSet())
    }

    private fun login(title: String, url: String, password: String, extra: String = "") =
        "<Entry>$extra<String><Key>Title</Key><Value>$title</Value></String><String><Key>URL</Key><Value>$url</Value></String>" +
            "<String><Key>Password</Key><Value>$password</Value></String></Entry>"
}
