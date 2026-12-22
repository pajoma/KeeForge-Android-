package vault

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodesTest {
    private val key = SessionKey(java.security.SecureRandom())

    private fun codeAt(second: Long, vararg fields: Pair<String, String>): String? =
        OneTimeCodeFields.read(mapOf(*fields), key)?.setup?.at(Instant.ofEpochSecond(second), key)?.code

    /** RFC 6238, appendix B. */
    private val rfc = listOf(
        Triple(59L, "SHA1", "94287082"), Triple(59L, "SHA256", "46119246"), Triple(59L, "SHA512", "90693936"),
        Triple(1111111109L, "SHA1", "07081804"), Triple(1111111109L, "SHA256", "68084774"), Triple(1111111109L, "SHA512", "25091201"),
        Triple(20000000000L, "SHA1", "65353130"), Triple(20000000000L, "SHA256", "77737706"), Triple(20000000000L, "SHA512", "47863826"),
    )

    private fun seed(algorithm: String) = "1234567890".repeat(7).take(mapOf("SHA1" to 20, "SHA256" to 32, "SHA512" to 64).getValue(algorithm))

    private fun base32(text: String): String =
        text.toByteArray().joinToString("") { it.toString(2).padStart(8, '0') }.chunked(5)
            .joinToString("") { "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"[it.padEnd(5, '0').toInt(2)].toString() }

    @Test
    fun `otpauth addresses match the RFC's vectors`() {
        for ((time, algorithm, code) in rfc) {
            val uri = "otpauth://totp/Example:me?secret=${base32(seed(algorithm))}&digits=8&algorithm=$algorithm&period=30"
            assertEquals("$algorithm at $time", code, codeAt(time, "otp" to uri))
        }
    }

    @Test
    fun `KeePass fields match the RFC's vectors in every encoding`() {
        for ((time, algorithm, code) in rfc) {
            val name = "HMAC-SHA-" + algorithm.removePrefix("SHA")
            val bytes = seed(algorithm).toByteArray()
            val secrets = listOf(
                "TimeOtp-Secret" to seed(algorithm),
                "TimeOtp-Secret-Hex" to bytes.joinToString("") { "%02x".format(it) },
                "TimeOtp-Secret-Base32" to base32(seed(algorithm)),
                "TimeOtp-Secret-Base64" to java.util.Base64.getEncoder().encodeToString(bytes),
            )
            for (secret in secrets) {
                assertEquals("${secret.first} $algorithm", code, codeAt(time, secret, "TimeOtp-Length" to "8", "TimeOtp-Algorithm" to name))
            }
        }
    }

    @Test
    fun `older plug-in formats work`() {
        val secret = base32(seed("SHA1"))
        assertEquals("287082", codeAt(59, "TOTP Seed" to secret, "TOTP Settings" to "30;6"))
        assertEquals("94287082", codeAt(59, "otp" to "key=$secret&size=8"))
        assertEquals("46119246", codeAt(59, "otp" to "key=${base32(seed("SHA256"))}&size=8&otpHashMode=Sha256"))
    }

    @Test
    fun `settings out of range fall back and unreadable secrets give no code`() {
        val secret = base32(seed("SHA1"))
        assertEquals("287082", codeAt(59, "otp" to "otpauth://totp/x?secret=$secret&digits=99&period=0"))
        assertNull(codeAt(59, "otp" to "otpauth://totp/x?secret=1!"))
        assertNull(codeAt(59, "Notes" to "nothing"))
    }

    @Test
    fun `the codes list finds the fixture's code at a fixed instant`() {
        val session = Fixtures.open("kitchen-sink.kdbx")
        val row = session.codes().single()
        assertEquals("TOTP Login", row.title)
        // Secret JBSWY3DPEHPK3PXP at Unix time 0, as published widely for this test secret.
        assertEquals(VerificationCode("282760", 30, 30), session.code(row.id, Instant.EPOCH))
        assertEquals(1, session.code(row.id, Instant.ofEpochSecond(29))!!.secondsRemaining)
    }
}
