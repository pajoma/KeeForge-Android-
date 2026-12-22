package vault

import org.junit.Assert.assertEquals
import org.junit.Test

class MasterKeyTest {
    @Test
    fun `a password alone hashes twice`() {
        // Computed with sha256sum: SHA-256(SHA-256("testpassword123")).
        assertEquals(EXPECTED, MasterKey.of(password = "testpassword123").toBytes().toHex())
    }

    private companion object {
        val EXPECTED = "53051d135f6cec126c4eb12fee28a53c3aa6eee18f45f48ab22b44a6b067719c"
    }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
