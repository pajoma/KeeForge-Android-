package vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenDatabaseTest {
    @Test
    fun `every password-only fixture opens`() {
        val failures = Fixtures.passwordOnly.keys.toList().parallelStream().map { name ->
            // Everything in this file was recycled.
            val isEmpty = name == "compatibility/keepassxc-recycled.kdbx"
            runCatching { assertEquals(isEmpty, Fixtures.open(name).allEntries().isEmpty()) }.exceptionOrNull()?.let { "$name: $it" }
        }.filter { it != null }.toList()
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun `every merge fixture opens`() {
        val failures = Fixtures.mergeDatabases().parallelStream()
            .map { it.path to Databases.open(it.readBytes(), MasterKey.of("testpassword123")) }
            .filter { it.second is OpenResult.Failed }.toList()
        assertEquals(48, Fixtures.mergeDatabases().size)
        assertEquals(emptyList<Any>(), failures)
    }

    @Test
    fun `the fixture's entries have their documented passwords`() {
        val session = Fixtures.open("test.kdbx")
        val twitter = session.allEntries().single { it.title == "Twitter" }
        assertEquals("twitterpass123", session.reveal(twitter.id, FieldId.Password))
    }

    @Test
    fun `protected values decrypt in every inner stream and cipher`() {
        // KDBX 3.1 masks with Salsa20, the others with ChaCha20.
        val legacy = Fixtures.open("compatibility/legacy-kdbx31.kdbx")
        legacy.allEntries().forEach { row ->
            assertTrue(legacy.reveal(row.id, FieldId.Password).all { it.code in 32..126 })
        }
        val sink = Fixtures.open("kitchen-sink.kdbx")
        val router = sink.allEntries().single { it.title == "Router Admin" }
        assertEquals("tag-router-user", router.username)
        assertEquals("TagRouterSecret1", sink.reveal(router.id, FieldId.Password))
    }

    @Test
    fun `a wrong password is reported as wrong credentials`() {
        assertEquals(OpenFailure.Kind.WrongCredentials, failure(Fixtures.bytes("test.kdbx"), "nope"))
        assertEquals(OpenFailure.Kind.WrongCredentials, failure(Fixtures.bytes("compatibility/legacy-kdbx31.kdbx"), "nope"))
    }

    @Test
    fun `other files are not KeePass databases`() {
        assertEquals(OpenFailure.Kind.NotAKeePassDatabase, failure("hello, world".toByteArray(), "x"))
        assertEquals(OpenFailure.Kind.NotAKeePassDatabase, failure(ByteArray(0), "x"))
    }

    @Test
    fun `an unknown major version is an unsupported format`() {
        val bytes = Fixtures.bytes("test.kdbx").also { it[10] = 9 }
        assertEquals(OpenFailure.Kind.UnsupportedFormat, failure(bytes, "testpassword123"))
    }

    @Test
    fun `a cut or altered file is damaged`() {
        val bytes = Fixtures.bytes("test.kdbx")
        assertEquals(OpenFailure.Kind.DamagedFile, failure(bytes.copyOf(bytes.size - 100), "testpassword123"))
        assertEquals(OpenFailure.Kind.DamagedFile, failure(bytes.copyOf(40), "testpassword123"))
        val flipped = bytes.copyOf().also { it[bytes.size - 60] = (it[bytes.size - 60] + 1).toByte() }
        assertEquals(OpenFailure.Kind.DamagedFile, failure(flipped, "testpassword123"))
        val header = bytes.copyOf().also { it[60] = (it[60] + 1).toByte() }
        assertEquals(OpenFailure.Kind.DamagedFile, failure(header, "testpassword123"))
    }

    @Test
    fun `key derivation beyond the device's budget is refused before it runs`() {
        val small = KdfLimits(peakMemoryBytes = 1 shl 20)
        val result = Databases.open(Fixtures.bytes("test.kdbx"), MasterKey.of("testpassword123"), kdfLimits = small)
        assertEquals(OpenFailure.Kind.KeyDerivationTooDemanding, (result as OpenResult.Failed).failure.kind)
    }

    private fun failure(bytes: ByteArray, password: String): OpenFailure.Kind =
        (Databases.open(bytes, MasterKey.of(password)) as OpenResult.Failed).failure.kind
}
