package vault

import java.io.File

/** The repository's test databases, with the credentials `TestFixtures/README.md` documents. */
object Fixtures {
    private val root = File(System.getProperty("fixtures"))

    val passwordOnly: Map<String, String> = mapOf(
        "test.kdbx" to "testpassword123",
        "demo.kdbx" to "demo",
        "autofill-union.kdbx" to "testpassword123",
        "autofill-store-alpha.kdbx" to "testpassword123",
        "autofill-store-bravo.kdbx" to "testpassword123",
        "kitchen-sink.kdbx" to "testpassword123",
        "release-tour.kdbx" to "testpassword123",
        "compatibility/legacy-kdbx31.kdbx" to "testpassword123",
        "compatibility/foreign-chacha20.kdbx" to "foreign-chacha20",
        "compatibility/foreign-twofish.kdbx" to "foreign-twofish",
        "compatibility/unknown-inner-header.kdbx" to "unknown-inner-header",
        "compatibility/argon2-high-iterations.kdbx" to "argon2-high-iterations",
        "compatibility/keepassxc-recycled.kdbx" to "keepassxc-recycled",
        "compatibility/field-references.kdbx" to "field-references",
        "compatibility/argon2id.kdbx" to "argon2id",
    )

    fun bytes(name: String): ByteArray = File(root, name).readBytes()

    fun mergeDatabases(): List<File> =
        File(root, "Merge").walk().filter { it.extension == "kdbx" }.sorted().toList()

    fun open(name: String, password: String = passwordOnly.getValue(name)): DatabaseSession =
        when (val result = Databases.open(bytes(name), MasterKey.of(password))) {
            is OpenResult.Opened -> result.session
            is OpenResult.Failed -> error("$name: ${result.failure}")
        }
}
