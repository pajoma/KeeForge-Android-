package vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryTest {
    private val sink = Fixtures.open("kitchen-sink.kdbx")
    private val references = Fixtures.open("compatibility/field-references.kdbx")

    private fun DatabaseSession.detail(title: String) = entry(allEntries().single { it.title == title }.id)!!

    @Test
    fun `an entry shows its fields and only announces protected ones`() {
        val entry = sink.detail("Alpha Login")
        assertEquals(FieldValue.Visible("alpha-user"), entry.username)
        assertEquals(FieldValue.Protected, entry.password)
        assertEquals("https://alpha.example.com", entry.websites.single().address)
        assertEquals(listOf("Projects"), entry.groupPath)

        val custom = sink.detail("Protected Custom").customFields.single { it.name == "API Token" }
        assertEquals(FieldValue.Protected, custom.value)
        val id = sink.detail("Protected Custom").id
        assertEquals("custom-secret", sink.reveal(id, FieldId.Custom("API Token")))
    }

    @Test
    fun `a code's setup is not listed as a custom field`() {
        val entry = sink.detail("TOTP Login")
        assertTrue(entry.hasCode)
        assertEquals(emptyList<CustomField>(), entry.customFields)
    }

    @Test
    fun `earlier versions are readable by position`() {
        val entry = sink.detail("Controlled Unknowns")
        assertEquals("roundtrip-pass", sink.reveal(entry.id, FieldId.Password))
        assertEquals(1, entry.versions.size)
        assertEquals("history-pass-v1", sink.reveal(entry.id, FieldId.Password, version = 0))
        val old = sink.entry(entry.id, version = 0)!!
        assertEquals(FieldValue.Visible("Historical revision for round-trip coverage"), old.notes)
        assertEquals(listOf("round-trip.txt"), entry.attachments)
    }

    @Test
    fun `field references show the value they point to`() {
        for (title in listOf("By UUID", "By Title", "Chained")) {
            val entry = references.detail(title)
            assertEquals(title, FieldValue.Visible("source-user"), entry.username)
            assertEquals(title, FieldValue.Protected, entry.password)
            assertEquals(title, "SourceSecret1", references.reveal(entry.id, FieldId.Password))
        }
        assertEquals("https://source.example.com", references.detail("By UUID").websites.single().address)
    }

    @Test
    fun `an unprotected field that points at a password is protected`() {
        val entry = references.detail("Leaking")
        assertEquals(FieldValue.Protected, entry.username)
        assertNull(references.allEntries().single { it.title == "Leaking" }.username)
        assertEquals("SourceSecret1", references.reveal(entry.id, FieldId.UserName))
    }

    @Test
    fun `references that lead nowhere stay as they are`() {
        assertEquals(FieldValue.Visible("{REF:U@T:Looping}"), references.detail("Looping").username)
        val dangling = references.detail("Dangling")
        assertEquals("{REF:P@I:00000000000000000000000000000001}", references.reveal(dangling.id, FieldId.Password))
    }

    @Test
    fun `only web addresses open in the browser`() {
        assertEquals("https://example.com/a", Websites.openable(" example.com/a "))
        assertEquals("http://example.com:8080", Websites.openable("http://example.com:8080"))
        assertEquals("https://example.com:8080/x", Websites.openable("example.com:8080/x"))
        for (address in listOf("javascript:alert(1)", "file:///etc/hosts", "androidapp://com.example", "intent://x#Intent;end", "mailto:a@example.com", "", "not a url")) {
            assertNull(address, Websites.openable(address))
        }
    }

    @Test
    fun `strength rates without handing out the password`() {
        assertEquals(Strength.VeryWeak, Strength.of("abc"))
        assertEquals(Strength.Weak, Strength.of("Tr0ub4dor&3"))
        assertEquals(Strength.Good, Strength.of("kX9#mQ2\$vL7!pR"))
        assertEquals(Strength.VeryGood, Strength.of("kX9#mQ2\$vL7!pRz&4Tn*8Wb"))
        assertEquals("seven words of 12.9 bits", Strength.Good, Strength.of("abacus-abdomen-abdominal-abide-abiding-ability-ablaze"))
        assertNull(Strength.of(""))
        val entry = sink.detail("Alpha Login")
        assertEquals(Strength.of("GroupTagAlpha1"), sink.strength(entry.id))
        assertFalse(entry.isExpired)
    }
}
