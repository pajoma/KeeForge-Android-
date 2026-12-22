package vault

import java.time.Instant
import java.util.UUID
import vault.kdbx.XmlDatabase
import vault.kdbx.XmlEntry
import vault.kdbx.XmlGroup
import vault.kdbx.XmlTimes

/** A field's text: readable, or sealed when the database marks it protected. */
internal class FieldText private constructor(val plain: String?, private val sealed: Sealed?) {
    val isProtected: Boolean get() = sealed != null
    val isEmpty: Boolean get() = plain?.isEmpty() ?: (sealed?.isEmpty != false)

    fun read(key: SessionKey): String = plain ?: sealed?.let(key::open).orEmpty()

    companion object {
        val Empty = FieldText("", null)

        fun of(value: String, isProtected: Boolean, key: SessionKey) =
            if (isProtected) FieldText(null, key.seal(value)) else FieldText(value, null)
    }
}

internal class Group(
    val id: UUID,
    val name: String,
    val notes: String,
    val iconId: Int,
    val customIcon: UUID?,
    val tags: List<String>,
    val searchable: Boolean?,
    val times: XmlTimes,
    val entries: List<Entry>,
    val groups: List<Group>,
)

internal class Entry(
    val id: UUID,
    /** Visible even when marked protected: it names the entry. */
    val title: String,
    val username: FieldText,
    val password: FieldText,
    val url: FieldText,
    val notes: FieldText,
    /** In stored order, without the fields that hold a code's setup or a passkey. */
    val customFields: Map<String, FieldText>,
    val oneTimeCode: OneTimeCode?,
    val hasPasskey: Boolean,
    val iconId: Int,
    val customIcon: UUID?,
    val tags: List<String>,
    val times: XmlTimes,
    val attachments: List<String>,
    val history: List<Entry>,
) {
    /** `KP2A_URL_*` fields hold more websites of the entry. A protected one is an ordinary protected field. */
    val moreUrls: List<Pair<String, String>>
        get() = customFields.entries
            .filter { it.key.startsWith("KP2A_URL_") }
            .mapNotNull { (key, value) -> value.plain?.takeIf(String::isNotEmpty)?.let { key to it } }
            .sortedBy { it.first }

    fun isExpired(now: Instant): Boolean = times.expires && times.expiry?.let { !it.isAfter(now) } == true
}

/** Maps the XML onto the model, sealing every secret on the way. */
internal class ModelBuilder(private val key: SessionKey) {
    /** The root is synthetic: it holds what the document's `Root` element holds. */
    fun root(document: XmlDatabase) = Group(
        id = UUID(0, 0),
        name = "",
        notes = "",
        iconId = 48,
        customIcon = null,
        tags = emptyList(),
        searchable = null,
        times = XmlTimes(),
        entries = document.entries.map(::entry),
        groups = document.groups.map(::group),
    )

    private fun group(source: XmlGroup): Group = Group(
        id = source.id,
        name = source.name,
        notes = source.notes,
        iconId = source.iconId,
        customIcon = source.customIcon,
        tags = source.tags,
        searchable = source.searchable,
        times = source.times,
        entries = source.entries.map(::entry),
        groups = source.groups.map(::group),
    )

    private fun entry(source: XmlEntry): Entry {
        // A repeated key keeps its first position and its last value.
        val strings = LinkedHashMap<String, String>()
        val protectedKeys = HashSet<String>()
        for (string in source.strings) {
            strings[string.key] = string.value
            if (string.isProtected) protectedKeys.add(string.key)
        }
        fun field(name: String) = strings[name]?.let { FieldText.of(it, name in protectedKeys, key) } ?: FieldText.Empty
        val code = OneTimeCodeFields.read(strings, key)
        val hidden = STANDARD + OneTimeCodeFields.names + PASSKEY + listOfNotNull(code?.fieldName)
        return Entry(
            id = source.id,
            title = strings["Title"].orEmpty(),
            username = field("UserName"),
            password = FieldText.of(strings["Password"].orEmpty(), true, key),
            url = field("URL"),
            notes = field("Notes"),
            customFields = strings.filterKeys { it !in hidden }
                .mapValuesTo(LinkedHashMap()) { (name, value) -> FieldText.of(value, name in protectedKeys, key) },
            oneTimeCode = code?.setup,
            hasPasskey = hasPasskey(strings),
            iconId = source.iconId,
            customIcon = source.customIcon,
            tags = source.tags,
            times = source.times,
            attachments = source.attachments,
            history = source.history.map(::entry),
        )
    }

    private fun hasPasskey(strings: Map<String, String>): Boolean {
        fun has(vararg names: String) = names.any { !strings[it].isNullOrEmpty() }
        return has("KPEX_PASSKEY_CREDENTIAL_ID", "KPEX_PASSKEY_GENERATED_USER_ID") &&
            has("KPEX_PASSKEY_PRIVATE_KEY_PEM") && has("KPEX_PASSKEY_RELYING_PARTY") &&
            has("KPEX_PASSKEY_USERNAME", "KPXC_PASSKEY_USERNAME") && has("KPEX_PASSKEY_USER_HANDLE")
    }

    private companion object {
        val STANDARD = setOf("Title", "UserName", "Password", "URL", "Notes")
        val PASSKEY = setOf(
            "KPEX_PASSKEY_CREDENTIAL_ID", "KPEX_PASSKEY_PRIVATE_KEY_PEM", "KPEX_PASSKEY_RELYING_PARTY",
            "KPEX_PASSKEY_USERNAME", "KPEX_PASSKEY_USER_HANDLE", "KPEX_PASSKEY_GENERATED_USER_ID", "KPXC_PASSKEY_USERNAME",
        )
    }
}
