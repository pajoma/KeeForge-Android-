import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.*
import app.keemobile.kotpass.database.header.DatabaseHeader
import java.io.*
import java.util.zip.GZIPInputStream
fun count(g: app.keemobile.kotpass.models.Group): Int = g.entries.size + g.groups.sumOf { count(it) }
fun main(a: Array<String>) {
    val root = File(a[0])
    val named = mapOf("demo" to "demo","demo-keyfile" to "demo","foreign-chacha20" to "foreign-chacha20","foreign-twofish" to "foreign-twofish",
        "unknown-inner-header" to "unknown-inner-header","argon2-high-iterations" to "argon2-high-iterations","keepassxc-recycled" to "keepassxc-recycled")
    var ok = 0; var bad = 0
    root.walk().filter { it.extension == "kdbx" && (a.size < 2 || a[1] in it.path) }.sorted().forEach { f ->
        val pw = named[f.nameWithoutExtension] ?: if (f.name.startsWith("challenge")) "challenge-response" else "testpassword123"
        val cred = if (f.name == "demo-keyfile.kdbx") Credentials.from(EncryptedValue.fromString(pw), File(root, "demo-keyfile.key").readBytes()) else Credentials.from(EncryptedValue.fromString(pw))
        val t = System.nanoTime()
        try {
            val db = f.inputStream().use { KeePassDatabase.decode(it, cred) }
            ok++
            println("OK   ${f.relativeTo(root)} ${(db.header as? DatabaseHeader.Ver4x)?.kdfParameters} ${db.header::class.simpleName} entries=${count(db.content.group)} ${(System.nanoTime()-t)/1000000}ms")
        } catch (e: Throwable) { bad++; println("FAIL ${f.relativeTo(root)} ${e::class.simpleName}: ${e.message}") }
    }
    println("ok=$ok failed=$bad")
}
