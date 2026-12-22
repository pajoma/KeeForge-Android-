package vault

import java.time.Instant
import java.util.UUID

/** Names one text field of an entry. */
sealed interface FieldId {
    data object UserName : FieldId
    data object Password : FieldId
    data object Url : FieldId
    data object Notes : FieldId
    data class Custom(val name: String) : FieldId
}

/** A field as screens show it before the device owner confirmed anything. */
sealed interface FieldValue {
    data class Visible(val text: String) : FieldValue

    /** Stored protected, or a reference that leads to a protected value. */
    data object Protected : FieldValue
}

enum class SortKey { Title, Created, Modified, Database }

data class Sort(val key: SortKey = SortKey.Title, val descending: Boolean = false)

/** One of KeePass's numbered icons, or an image stored in the database. */
data class Icon(val standard: Int, val custom: UUID?)

/** Where a recycled item came from, as far as the file says. */
data class Deleted(val from: String?, val at: Instant?)

/** An entry as lists show it. */
data class EntryRow(
    val id: UUID,
    val title: String,
    /** Null when the database protects the user name. */
    val username: String?,
    val icon: Icon,
    val hasCode: Boolean,
    val isExpired: Boolean,
    /** Set for the direct content of the recycle bin. */
    val deleted: Deleted?,
)

data class GroupRow(
    val id: UUID,
    val name: String,
    val icon: Icon,
    /** Entries and groups directly inside. */
    val count: Int,
    val isRecycleBin: Boolean,
    val deleted: Deleted?,
)

data class GroupContent(val name: String, val notes: String, val groups: List<GroupRow>, val entries: List<EntryRow>)

data class Home(
    val allCount: Int,
    val codeCount: Int,
    val tagCount: Int,
    /** Null when the database has no recycle bin. */
    val recycleBinCount: Int?,
    val root: GroupContent,
)

data class TagRow(val name: String, val count: Int)

data class CustomField(val name: String, val value: FieldValue)

data class WebsiteField(val field: FieldId, val address: String)

data class EntryDetail(
    val id: UUID,
    val title: String,
    val icon: Icon,
    /** Null when empty, like the fields below. */
    val username: FieldValue?,
    val password: FieldValue?,
    /** A protected address is shown only as [protectedUrl]. */
    val websites: List<WebsiteField>,
    val protectedUrl: Boolean,
    val notes: FieldValue?,
    val customFields: List<CustomField>,
    val groupPath: List<String>,
    val tags: List<String>,
    val created: Instant?,
    val modified: Instant?,
    val expires: Instant?,
    val isExpired: Boolean,
    val attachments: List<String>,
    val hasCode: Boolean,
    val hasPasskey: Boolean,
    /** When each earlier version was last changed, newest first. Its position is the `version` to ask for. */
    val versions: List<Instant?>,
)
