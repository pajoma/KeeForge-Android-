package vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Expected values come from the tables in `TestFixtures/README.md`. */
class BrowseTest {
    private val session = Fixtures.open("kitchen-sink.kdbx")

    private fun group(vararg path: String): GroupContent =
        path.fold(session.home().root) { content, name -> session.group(content.groups.single { it.name == name }.id)!! }

    @Test
    fun `home counts every tile and lists the top-level groups with the recycle bin last`() {
        val home = session.home()
        assertEquals(17, home.allCount)
        assertEquals(1, home.codeCount)
        assertEquals(8, home.tagCount)
        assertEquals(1, home.recycleBinCount)
        assertEquals(
            listOf("Archive", "Attachments", "Empty Tags Group", "Icons", "Plain Group", "Projects", "Round Trip", "Secrets", "Tagged", "Recycle Bin"),
            home.root.groups.map { it.name },
        )
        assertTrue(home.root.groups.last().isRecycleBin)
    }

    @Test
    fun `a group lists its entries and subgroups`() {
        assertEquals(listOf("Mail Account", "Router Admin", "Untagged Entry"), group("Tagged").entries.map { it.title })
        val projects = group("Projects")
        assertEquals(listOf("Alpha Login"), projects.entries.map { it.title })
        assertEquals(listOf("Client Work" to 1), projects.groups.map { it.name to it.count })
    }

    @Test
    fun `tags differ by case, sort naturally and include those of parent groups`() {
        val tags = session.tags()
        assertEquals(setOf("archive", "billable", "own-tag", "Personal Notes", "shared", "team", "Work", "work"), tags.map { it.name }.toSet())
        assertEquals(tags.map { it.name.lowercase() }.sorted(), tags.map { it.name.lowercase() })
        assertEquals(4, tags.single { it.name == "shared" }.count)
        assertEquals(listOf("Alpha Login", "Beta Login"), session.tagged("team").map { it.title })
        assertEquals(listOf("Router Admin"), session.tagged("Work").map { it.title })
        val beta = group("Projects", "Client Work").entries.single()
        assertEquals(listOf("own-tag", "team", "shared", "billable"), session.entry(beta.id)!!.tags)
    }

    @Test
    fun `all entries leaves out the recycle bin, whose rows know their origin`() {
        assertFalse(session.allEntries().any { it.title == "Trashed Login" })
        val trashed = session.recycleBin()!!.entries.single()
        assertEquals("Trashed Login", trashed.title)
        assertEquals("Plain Group", trashed.deleted!!.from)
        assertNotNull(trashed.deleted.at)
        assertTrue(session.tagged("team").none { it.deleted != null })
    }

    @Test
    fun `KeePassXC's recycled group and entry both name their origin`() {
        val bin = Fixtures.open("compatibility/keepassxc-recycled.kdbx").recycleBin()!!
        assertEquals("Work", bin.entries.single { it.title == "Recycled Login" }.deleted!!.from)
        assertEquals("Work", bin.groups.single { it.name == "Recycled Projects" }.deleted!!.from)
    }

    @Test
    fun `lists sort by title, dates or stored order, either way`() {
        fun titles(by: SortKey, descending: Boolean) = session.allEntries(Sort(by, descending)).map { it.title }
        val byTitle = titles(SortKey.Title, false)
        assertEquals(byTitle.sortedBy { it.lowercase() }, byTitle)
        assertEquals(byTitle.reversed(), titles(SortKey.Title, true))
        val stored = titles(SortKey.Database, false)
        assertEquals("Router Admin", stored.first())
        assertEquals(stored.reversed(), titles(SortKey.Database, true))
        for (key in listOf(SortKey.Created, SortKey.Modified)) {
            val dates = session.allEntries(Sort(key)).map { session.entry(it.id)!!.let { e -> if (key == SortKey.Created) e.created else e.modified }!! }
            assertEquals(dates.sorted(), dates)
        }
    }

    @Test
    fun `rows carry icon, code and expiry`() {
        val badge = group("Icons").entries.single { it.title == "Custom Badge" }
        val png = session.customIcon(badge.icon.custom!!)!!
        assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), png.take(4).map { it.toInt() and 0xFF })
        assertNull(group("Icons").entries.single { it.title == "Plain Entry" }.icon.custom)
        assertTrue(group("Secrets").entries.single { it.title == "TOTP Login" }.hasCode)
        assertFalse(badge.hasCode)
        assertFalse(badge.isExpired)
        assertTrue(Fixtures.open("release-tour.kdbx").allEntries().isNotEmpty())
    }
}
