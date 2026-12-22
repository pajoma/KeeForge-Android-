package vault

import kotlin.math.log2

/** KeeForge's password rating, from an estimate of the password's entropy. */
enum class Strength {
    VeryWeak,
    Weak,
    Good,
    VeryGood,
    ;

    companion object {
        private val passphraseWords: Set<String> by lazy {
            val stream = checkNotNull(Strength::class.java.getResourceAsStream("/eff_large_wordlist.txt"))
            stream.bufferedReader().useLines { lines ->
                lines.map { it.trim().split(Regex("\\s+")).last() }.filterTo(HashSet()) { it.isNotEmpty() && '-' !in it }
            }
        }

        fun of(password: String): Strength? {
            if (password.isEmpty()) return null
            val characters = password.codePoints().toArray()
            var pool = 0
            if (characters.any(Character::isLowerCase)) pool += 26
            if (characters.any(Character::isUpperCase)) pool += 26
            if (characters.any(Character::isDigit)) pool += 10
            if (characters.any(Character::isWhitespace)) pool += 1
            if (characters.any { it < 0x80 && !Character.isLetterOrDigit(it) && !Character.isWhitespace(it) }) pool += 33
            if (characters.any { it >= 0x80 }) pool += 128
            val repeats = characters.size - characters.distinct().size
            val random = (characters.size * log2(pool.coerceAtLeast(1).toDouble()) - 1.5 * repeats).coerceAtLeast(0.0)
            val bits = minOf(random, passphraseBits(password) ?: Double.MAX_VALUE)
            return when {
                bits <= 40 -> VeryWeak
                bits < 75 -> Weak
                bits < 100 -> Good
                else -> VeryGood
            }
        }

        /** Words from the public EFF list joined by one repeated separator are worth less than their letters. */
        private fun passphraseBits(password: String): Double? {
            fun isLetter(char: Char) = char in 'a'..'z' || char in 'A'..'Z'
            if (!isLetter(password.first()) || !isLetter(password.last())) return null
            val words = password.split(Regex("[^A-Za-z]+"))
            val separators = password.split(Regex("[A-Za-z]+")).filter(String::isNotEmpty).distinct()
            if (separators.size > 1 || !words.all { it in passphraseWords }) return null
            return words.size * log2(passphraseWords.size.toDouble())
        }
    }
}
