package vault

import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The setup of an entry's verification code (RFC 6238). The secret stays sealed until a code is asked for. */
internal class OneTimeCode(
    private val secret: Sealed,
    val periodSeconds: Int,
    private val digits: Int,
    private val algorithm: Algorithm,
) {
    enum class Algorithm(val macName: String, val keePassName: String) {
        SHA1("HmacSHA1", "HMAC-SHA-1"),
        SHA256("HmacSHA256", "HMAC-SHA-256"),
        SHA512("HmacSHA512", "HMAC-SHA-512"),
        ;

        companion object {
            fun of(name: String) = entries.firstOrNull { it.name == name.uppercase() }

            fun ofKeePass(name: String) = entries.firstOrNull { it.keePassName == name || it.name == name }
        }
    }

    /** Null when the stored secret does not decode. */
    fun at(instant: Instant, key: SessionKey): VerificationCode? {
        val bytes = key.openBytes(secret)
        if (bytes.isEmpty()) return null
        val seconds = instant.epochSecond.coerceAtLeast(0)
        val code = try {
            hotp(bytes, seconds / periodSeconds)
        } finally {
            bytes.fill(0)
        }
        return VerificationCode(code, periodSeconds, (periodSeconds - seconds % periodSeconds).toInt())
    }

    private fun hotp(secret: ByteArray, counter: Long): String {
        val keySpec = SecretKeySpec(secret, algorithm.macName)
        val mac = Mac.getInstance(algorithm.macName).apply { init(keySpec) }
            .doFinal(ByteArray(8) { (counter ushr (56 - 8 * it)).toByte() })
        val offset = mac.last().toInt() and 0x0F
        val value = (0..3).fold(0) { sum, index -> (sum shl 8) or (mac[offset + index].toInt() and 0xFF) } and Int.MAX_VALUE
        val modulus = (1..digits).fold(1) { product, _ -> product * 10 }
        return (value % modulus).toString().padStart(digits, '0')
    }
}

data class VerificationCode(val code: String, val periodSeconds: Int, val secondsRemaining: Int)

/** Finds a verification code's setup in the field formats KeePass apps use. */
internal object OneTimeCodeFields {
    /** [fieldName] is the custom field that holds the setup, when that is not one of [names]. */
    class Found(val setup: OneTimeCode, val fieldName: String?)

    private val keePassSecrets = listOf(
        "TimeOtp-Secret" to "utf8",
        "TimeOtp-Secret-Hex" to "hex",
        "TimeOtp-Secret-Base32" to "base32",
        "TimeOtp-Secret-Base64" to "base64",
    )

    val names: Set<String> = keePassSecrets.mapTo(HashSet()) { it.first } +
        setOf("TimeOtp-Period", "TimeOtp-Length", "TimeOtp-Algorithm", "TOTP Seed", "TOTP Settings", "otp")

    fun read(strings: Map<String, String>, key: SessionKey): Found? {
        val uri = strings["otp"]
        if (uri != null && uri.startsWith("otpauth://")) return authUri(uri, key)?.let { Found(it, null) }

        keePassSecrets.firstOrNull { !strings[it.first].isNullOrEmpty() }?.let { (name, encoding) ->
            val value = strings.getValue(name)
            // KeePass reads Base32 leniently; the other encodings are exact.
            val secret = if (encoding == "base32") base32(value) else decode(value, encoding)
            return Found(
                OneTimeCode(
                    key.seal(secret ?: ByteArray(0)),
                    period(strings["TimeOtp-Period"]),
                    digits(strings["TimeOtp-Length"]),
                    strings["TimeOtp-Algorithm"]?.let(OneTimeCode.Algorithm::ofKeePass) ?: OneTimeCode.Algorithm.SHA1,
                ),
                null,
            )
        }

        strings["TOTP Seed"]?.takeIf(String::isNotEmpty)?.let { seed ->
            val settings = strings["TOTP Settings"].orEmpty().split(';')
            val setup = OneTimeCode(
                key.seal(base32(seed) ?: ByteArray(0)),
                period(settings.getOrNull(0)),
                digits(settings.getOrNull(1)),
                OneTimeCode.Algorithm.SHA1,
            )
            return Found(setup, null)
        }

        return listOf("otp", "OTP", "Otp").firstNotNullOfOrNull { name ->
            strings[name]?.takeIf { it.startsWith("key=") }?.let { keeOtp(it, key) }?.let { Found(it, name) }
        }
    }

    private fun authUri(uri: String, key: SessionKey): OneTimeCode? {
        val values = query(uri.substringAfter('?', "").substringBefore('#'))
        val secret = values["secret"] ?: return null
        return OneTimeCode(
            key.seal(base32(secret) ?: ByteArray(0)),
            period(values["period"]),
            digits(values["digits"]),
            values["algorithm"]?.let(OneTimeCode.Algorithm::of) ?: OneTimeCode.Algorithm.SHA1,
        )
    }

    /** KeeOtp leaves out settings that hold their defaults; one that is present must be valid. */
    private fun keeOtp(text: String, key: SessionKey): OneTimeCode? {
        val values = query(text)
        if (values["type"]?.equals("TOTP", ignoreCase = true) == false) return null
        val step = values["step"]?.let { it.toIntOrNull()?.takeIf { value -> value > 0 } ?: return null } ?: 30
        val size = values["size"]?.let { it.toIntOrNull()?.takeIf { value -> value == 6 || value == 8 } ?: return null } ?: 6
        val algorithm = values["otphashmode"]?.let { OneTimeCode.Algorithm.of(it) ?: return null } ?: OneTimeCode.Algorithm.SHA1
        val secret = values["key"]?.let { decode(it, values["encoding"] ?: "Base32") } ?: return null
        return OneTimeCode(key.seal(secret), step, size, algorithm)
    }

    /** File-supplied values outside these ranges fall back to RFC 6238's defaults. */
    private fun period(value: String?) = value?.toIntOrNull()?.takeIf { it > 0 } ?: 30

    private fun digits(value: String?) = value?.toIntOrNull()?.takeIf { it in 1..9 } ?: 6

    /** The first of a repeated name wins, and `+` stays a plus sign. */
    private fun query(text: String): Map<String, String> {
        val values = HashMap<String, String>()
        for (item in text.split('&')) {
            val name = percentDecode(item.substringBefore('=')).lowercase()
            if ('=' in item) values.putIfAbsent(name, percentDecode(item.substringAfter('=')))
        }
        return values
    }

    private fun percentDecode(text: String): String {
        val output = ByteArrayOutputStream(text.length)
        var index = 0
        while (index < text.length) {
            val byte = if (text[index] == '%' && index + 2 < text.length) text.substring(index + 1, index + 3).toIntOrNull(16) else null
            if (byte != null) {
                output.write(byte)
                index += 3
            } else {
                val end = if (text[index].isHighSurrogate() && index + 1 < text.length) index + 2 else index + 1
                output.write(text.substring(index, end).toByteArray())
                index = end
            }
        }
        return String(output.toByteArray(), Charsets.UTF_8)
    }

    private fun decode(text: String, encoding: String): ByteArray? = when (encoding.lowercase()) {
        "utf8" -> text.toByteArray()
        "hex" -> text.takeIf { it.length % 2 == 0 && it.all { char -> char.digitToIntOrNull(16) != null } }
            ?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray()
        "base64" -> runCatching { Base64.getDecoder().decode(text) }.getOrNull()
        "base32" -> text.takeIf { ' ' !in it && '=' !in it }?.let(::base32)
        else -> null
    }?.takeIf { it.isNotEmpty() }

    /** Either case; spaces and padding are skipped, and bits that do not fill a byte are dropped. */
    private fun base32(text: String): ByteArray? {
        val output = ByteArrayOutputStream(text.length)
        var buffer = 0
        var bits = 0
        for (char in text) {
            val value = when (char) {
                in 'A'..'Z' -> char - 'A'
                in 'a'..'z' -> char - 'a'
                in '2'..'7' -> char - '2' + 26
                ' ', '\t', '\n', '\r', '=' -> continue
                else -> return null
            }
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                output.write(buffer shr bits)
                buffer = buffer and ((1 shl bits) - 1)
            }
        }
        return output.toByteArray()
    }
}
