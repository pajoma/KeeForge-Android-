package vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vault.kdbx.InnerStream
import vault.kdbx.DatabaseXml
import vault.kdbx.Payload

class SearchTest {
    private val session = Fixtures.open("kitchen-sink.kdbx")

    private fun titles(query: String, protected: Boolean = true) = session.search(query, protected).map { it.title }

    @Test
    fun `finds title, user name, address, notes and tags, own and inherited`() {
        assertEquals(listOf("Router Admin"), titles("router adm"))
        assertEquals(listOf("Beta Login"), titles("beta-user"))
        assertEquals(listOf("Alpha Login"), titles("alpha.example.com"))
        assertEquals(listOf("Beta Login"), titles("own-tag"))
        assertEquals(listOf("Beta Login"), titles("billable"))
        assertEquals(emptyList<String>(), titles("no such thing"))
        assertEquals(emptyList<String>(), titles("  "))
    }

    @Test
    fun `protected custom fields are searched only when asked`() {
        assertEquals(listOf("Protected Custom"), titles("custom-secret"))
        assertEquals(emptyList<String>(), titles("custom-secret", protected = false))
    }

    @Test
    fun `passwords and the recycle bin are never searched`() {
        assertEquals(emptyList<String>(), titles("GroupTagAlpha1"))
        assertEquals(emptyList<String>(), titles("trashed"))
    }

    @Test
    fun `case and accents do not matter, and hidden groups stay hidden`() {
        val session = database(
            """
            <Group><Name>Root</Name>
              <Entry><String><Key>Title</Key><Value>Café Zürich</Value></String></Entry>
              <Group><Name>Hidden</Name><EnableSearching>false</EnableSearching>
                <Entry><String><Key>Title</Key><Value>Cafe hidden</Value></String></Entry>
                <Group><Name>Shown</Name><EnableSearching>true</EnableSearching>
                  <Entry><String><Key>Title</Key><Value>CAFÉ shown</Value></String></Entry>
                </Group>
                <Group><Name>Inherits</Name><EnableSearching>null</EnableSearching>
                  <Entry><String><Key>Title</Key><Value>Cafe inherits</Value></String></Entry>
                </Group>
              </Group>
            </Group>
            """,
        )
        assertEquals(listOf("CAFÉ shown", "Café Zürich"), session.search("cafe").map { it.title })
        assertEquals(listOf("Café Zürich"), session.search("ZURICH").map { it.title })
        assertEquals(4, session.allEntries().size)
    }

    @Test
    fun `results follow the sort`() {
        val up = session.search("login", sort = Sort(SortKey.Title))
        assertTrue(up.size > 2)
        assertEquals(up.reversed(), session.search("login", sort = Sort(SortKey.Title, descending = true)))
    }
}

/** A session over hand-written XML, for cases no fixture holds. */
internal fun database(root: String): DatabaseSession {
    val xml = "<KeePassFile><Meta/><Root>${root.trimIndent()}</Root></KeePassFile>"
    return DatabaseSession(DatabaseXml.read(Payload(xml.toByteArray(), InnerStream(0, ByteArray(0)))))
}
