package vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import vault.kdbx.sha256

class KeyFileTest {
    private val key = ByteArray(32) { (it * 7).toByte() }
    private val hex = key.joinToString("") { "%02x".format(it) }

    private fun digest(file: ByteArray) = MasterKey.of("", file).toBytes()

    @Test
    fun `a database with password and key file opens only with both`() {
        val file = Fixtures.bytes("demo-keyfile.kdbx")
        val keyFile = Fixtures.bytes("demo-keyfile.key")
        val session = (Databases.open(file, MasterKey.of("demo", keyFile)) as OpenResult.Opened).session
        val entry = session.allEntries().single { it.title == "KeyFile Test Entry" }
        assertEquals("keyfilepass123", session.reveal(entry.id, FieldId.Password))

        for (wrong in listOf(MasterKey.of("demo"), MasterKey.of("", keyFile), MasterKey.of("demo", byteArrayOf(1)))) {
            val failure = (Databases.open(file, wrong) as OpenResult.Failed).failure
            assertEquals(OpenFailure.Kind.WrongCredentials, failure.kind)
        }
    }

    @Test
    fun `every key file format yields the key it holds`() {
        val expected = sha256(key)
        assertArrayEquals("raw", expected, digest(key))
        assertArrayEquals("hex", expected, digest(hex.toByteArray()))
        val check = sha256(key).take(4).joinToString("") { "%02X".format(it) }
        val version2 = "<?xml version=\"1.0\"?><KeyFile><Meta><Version>2.0</Version></Meta><Key><Data Hash=\"$check\">\n ${hex.take(32)}\n ${hex.drop(32)}\n</Data></Key></KeyFile>"
        assertArrayEquals("XML 2.0", expected, digest(version2.toByteArray()))
        val base64 = java.util.Base64.getEncoder().encodeToString(key)
        val version1 = "<KeyFile><Meta><Version>1.00</Version></Meta><Key><Data>$base64</Data></Key></KeyFile>"
        assertArrayEquals("XML 1.0", expected, digest(version1.toByteArray()))
        val photo = ByteArray(5000) { it.toByte() }
        assertArrayEquals("any other file", sha256(sha256(photo)), digest(photo))
    }

    @Test
    fun `damaged key files are refused instead of hashed`() {
        val wrongCheck = "<KeyFile><Meta><Version>2.0</Version></Meta><Key><Data Hash=\"00000000\">$hex</Data></Key></KeyFile>"
        val future = "<KeyFile><Meta><Version>3.0</Version></Meta><Key><Data>$hex</Data></Key></KeyFile>"
        for (file in listOf(ByteArray(0), wrongCheck.toByteArray(), future.toByteArray(), Fixtures.bytes("invalid-xml.keyx"))) {
            assertThrows(InvalidKeyFileException::class.java) { MasterKey.of("demo", file) }
        }
    }

    @Test
    fun `Argon2id databases open`() {
        val session = Fixtures.open("compatibility/argon2id.kdbx")
        assertTrue(session.reveal(session.allEntries().single().id, FieldId.Password) == "Argon2idSecret1")
    }
}
