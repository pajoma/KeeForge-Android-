package vault

import java.util.UUID

/** Resolves KeePass's `{REF:<wanted>@<searched>:<text>}` placeholders. */
internal class FieldReferences(private val entries: Collection<Entry>, private val byId: Map<UUID, Entry>, private val key: SessionKey) {
    /**
     * [value] with every reference replaced; one that leads nowhere stays as it is.
     * Null when an answer needs a protected value and [cleared] is false.
     */
    fun resolve(value: String, cleared: Boolean): String? {
        var current = value
        repeat(MAX_DEPTH) {
            var isBlocked = false
            val next = reference.replace(current) { match ->
                when (val found = look(match.groupValues[1], cleared)) {
                    is Found.Value -> found.text
                    Found.Nothing -> match.value
                    Found.Blocked -> { isBlocked = true; match.value }
                }
            }
            if (isBlocked) return null
            if (next == current) return current
            current = next
        }
        return current
    }

    private sealed interface Found {
        class Value(val text: String) : Found
        data object Nothing : Found
        data object Blocked : Found
    }

    private fun look(spec: String, cleared: Boolean): Found {
        val parts = specification.matchEntire(spec) ?: return Found.Nothing
        val wanted = parts.groupValues[1].uppercase()
        val searched = parts.groupValues[2].uppercase()
        val text = parts.groupValues[3]
        // Even a miss would tell something about the passwords searched.
        if (searched == "P" && !cleared) return Found.Blocked
        val (entry, isSecretMatch) = find(searched, text) ?: return Found.Nothing
        if (isSecretMatch && !cleared) return Found.Blocked
        if (wanted == "I") return Found.Value(entry.id.toString().replace("-", "").uppercase())
        if (wanted == "T") return Found.Value(entry.title)
        val field = field(wanted, entry)
        if (field.isProtected && !field.isEmpty && !cleared) return Found.Blocked
        return Found.Value(field.read(key))
    }

    private fun find(searched: String, text: String): Pair<Entry, Boolean>? {
        if (searched == "I") {
            val id = runCatching { UUID(text.take(16).toULong(16).toLong(), text.drop(16).toULong(16).toLong()) }.getOrNull()
            return if (text.length == 32) byId[id]?.let { it to false } else null
        }
        for (entry in entries) {
            val matches = when (searched) {
                "T" -> if (entry.title.contains(text, ignoreCase = true)) listOf(false) else emptyList()
                else -> (if (searched == "O") entry.customFields.values else listOf(field(searched, entry)))
                    .filter { it.read(key).contains(text, ignoreCase = true) }.map { it.isProtected }
            }
            if (matches.isNotEmpty()) return entry to matches.all { it }
        }
        return null
    }

    private fun field(code: String, entry: Entry): FieldText = when (code) {
        "U" -> entry.username
        "P" -> entry.password
        "A" -> entry.url
        else -> entry.notes
    }

    companion object {
        private const val MAX_DEPTH = 10
        private val reference = Regex("""\{REF:([^}]*)\}""", RegexOption.IGNORE_CASE)
        private val specification = Regex("""([TUPANI])@([TUPANIO]):(.+)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        fun isIn(value: String) = value.contains("{REF:", ignoreCase = true)
    }
}
