package vault

import java.security.SecureRandom
import java.text.Normalizer
import java.time.Instant
import java.util.UUID
import vault.kdbx.XmlDatabase
import vault.kdbx.XmlTimes

/**
 * One unlocked database. The app and the Autofill service talk only to this class.
 *
 * Protected values stay encrypted under a key that exists only while the session is unlocked;
 * [lock] destroys it and drops everything derived from the file. Every call after that throws
 * [DatabaseLockedException].
 */
class DatabaseSession internal constructor(document: XmlDatabase, random: SecureRandom = SecureRandom()) {
    @Volatile
    private var unlocked: Unlocked? = SessionKey(random).let { key ->
        Unlocked(key, ModelBuilder(key).root(document), document.recycleBin, document.customIcons)
    }

    val isLocked: Boolean get() = unlocked == null

    fun lock() {
        val state = unlocked
        unlocked = null
        state?.key?.destroy()
    }

    // Lists

    fun home(sort: Sort = Sort()): Home = open().run {
        Home(
            allCount = live.size,
            codeCount = live.count { it.entry.oneTimeCode != null },
            tagCount = live.flatMapTo(HashSet()) { it.tags }.size,
            recycleBinCount = recycleBin?.let { it.entries.size + it.groups.size },
            root = content(top, sort),
        )
    }

    fun group(id: UUID, sort: Sort = Sort()): GroupContent? = open().run { groups[id]?.let { content(it, sort) } }

    /** Every entry outside the recycle bin. */
    fun allEntries(sort: Sort = Sort()): List<EntryRow> = open().run { rows(live, sort) }

    fun codes(sort: Sort = Sort()): List<EntryRow> = open().run { rows(live.filter { it.entry.oneTimeCode != null }, sort) }

    /** Tags differ by exact text: `Work` and `work` are two. */
    fun tags(): List<TagRow> = open().live.flatMap { it.tags }.groupingBy { it }.eachCount()
        .map { TagRow(it.key, it.value) }
        .sortedWith(compareBy<TagRow, String>(NaturalOrder) { it.name }.thenBy { it.name })

    fun tagged(tag: String, sort: Sort = Sort()): List<EntryRow> = open().run { rows(live.filter { tag in it.tags }, sort) }

    fun recycleBin(sort: Sort = Sort()): GroupContent? = open().run { recycleBin?.let { content(it, sort) } }

    /**
     * Entries whose title, user name, addresses, notes, tags or custom fields contain [query],
     * whatever its case or accents. Leaves out the recycle bin and groups the user hid from search.
     */
    fun search(query: String, includeProtected: Boolean = true, sort: Sort = Sort()): List<EntryRow> = open().run {
        val wanted = fold(query.trim())
        if (wanted.isEmpty()) return emptyList()
        fun matches(field: FieldText): Boolean =
            (includeProtected || !field.isProtected) && !field.isEmpty && fold(field.read(key)).contains(wanted)
        val found = live.filter { place ->
            val entry = place.entry
            place.isSearchable && (
                fold(entry.title).contains(wanted) || place.tags.any { fold(it).contains(wanted) } ||
                    matches(entry.username) || matches(entry.url) || matches(entry.notes) ||
                    entry.customFields.values.any(::matches)
                )
        }
        rows(found, sort)
    }

    /** Logins to offer for a website: with a password, not expired, not hidden from search. */
    fun loginsFor(origin: String, now: Instant = Instant.now()): SiteMatches<EntryRow> = open().run {
        val candidates = fillable(now).map { it to addresses(it.entry) }
        SiteMatcher.match(candidates, origin).map { row(it, now) }
    }

    /**
     * Logins to offer for an Android app. Only a stored `androidapp://<package>` address is an exact
     * match. A website whose reversed domain starts the package name is merely possible: anyone can
     * name a package `com.example.…`, so such a login needs the user's choice.
     */
    fun loginsForApp(packageName: String, now: Instant = Instant.now()): SiteMatches<EntryRow> = open().run {
        val candidates = fillable(now).map { it to addresses(it.entry) }
        val exact = candidates.filter { (_, addresses) -> addresses.any { it.trim() == "androidapp://$packageName" } }
        val possible = if (exact.isNotEmpty()) emptyList() else candidates.filter { (_, addresses) ->
            addresses.any { address ->
                val domain = SiteHost.parse(address)?.registrableDomain ?: return@any false
                "$packageName.".startsWith(domain.split('.').reversed().joinToString(".") + ".")
            }
        }
        SiteMatches(exact, possible).map { row(it.first, now) }
    }

    /** What may be kept outside the database to suggest logins before it is unlocked. */
    fun suggestions(now: Instant = Instant.now()): List<Suggestion> = open().run {
        fillable(now).mapNotNull { place ->
            val sites = addresses(place.entry).mapNotNull { address ->
                val app = address.trim().removePrefix("androidapp://")
                if (app != address.trim()) "androidapp://$app" else SiteHost.parse(address)?.name
            }.distinct()
            val title = title(place.entry)
            val label = visible(place.entry.username)?.takeIf(String::isNotEmpty) ?: title
            Suggestion(place.entry.id, label, title, sites).takeIf { sites.isNotEmpty() }
        }
    }

    /** Every login Autofill may offer when the user searches for one. */
    fun logins(query: String, now: Instant = Instant.now()): List<EntryRow> = open().run {
        val allowed = fillable(now).mapTo(HashSet()) { it.entry.id }
        (if (query.isBlank()) allEntries() else search(query, includeProtected = false)).filter { it.id in allowed }
    }

    // One entry

    /** [version] is a position in [EntryDetail.versions]; null means the current one. */
    fun entry(id: UUID, version: Int? = null, now: Instant = Instant.now()): EntryDetail? = open().run {
        val place = entries[id] ?: return null
        val entry = place.version(version) ?: return null
        fun show(field: FieldText): FieldValue? = when {
            field.isEmpty -> null
            else -> visible(field)?.let(FieldValue::Visible) ?: FieldValue.Protected
        }
        val more = entry.moreUrls
        val url = visible(entry.url)
        EntryDetail(
            id = id,
            title = title(entry),
            icon = Icon(entry.iconId, entry.customIcon),
            username = show(entry.username),
            password = show(entry.password),
            websites = listOfNotNull(url?.takeIf(String::isNotEmpty)?.let { WebsiteField(FieldId.Url, it) }) +
                more.map { (name, value) -> WebsiteField(FieldId.Custom(name), references.resolve(value, false) ?: value) },
            protectedUrl = url == null,
            notes = show(entry.notes),
            customFields = entry.customFields.filterKeys { name -> more.none { it.first == name } }
                .map { (name, value) -> CustomField(name, show(value) ?: FieldValue.Visible("")) },
            groupPath = place.path,
            tags = if (version == null) place.tags else entry.tags,
            created = entry.times.created,
            modified = entry.times.modified,
            expires = entry.times.expiry.takeIf { entry.times.expires },
            isExpired = entry.isExpired(now),
            attachments = entry.attachments,
            hasCode = entry.oneTimeCode != null,
            hasPasskey = entry.hasPasskey,
            versions = if (version == null) entry.versions().map { it.times.modified } else emptyList(),
        )
    }

    /** A field's value, also when it is protected. Callers confirm the device owner first. */
    fun reveal(entry: UUID, field: FieldId, version: Int? = null): String = open().run {
        val source = entries[entry]?.version(version) ?: return ""
        val text = when (field) {
            FieldId.UserName -> source.username
            FieldId.Password -> source.password
            FieldId.Url -> source.url
            FieldId.Notes -> source.notes
            is FieldId.Custom -> source.customFields[field.name]
        }?.read(key).orEmpty()
        if (FieldReferences.isIn(text)) references.resolve(text, cleared = true).orEmpty() else text
    }

    /** The password's rating; null without a password. */
    fun strength(entry: UUID): Strength? = Strength.of(reveal(entry, FieldId.Password))

    fun code(entry: UUID, at: Instant = Instant.now()): VerificationCode? =
        open().run { entries[entry]?.entry?.oneTimeCode?.at(at, key) }

    /** The encoded image of a custom icon. */
    fun customIcon(id: UUID): ByteArray? = open().customIcons[id]

    private fun open(): Unlocked = unlocked ?: throw DatabaseLockedException()

    /** An entry with what its position in the tree decides. */
    private class Place(
        val entry: Entry,
        val path: List<String>,
        val tags: List<String>,
        val isSearchable: Boolean,
        val order: Int,
        val isInRecycleBin: Boolean,
    ) {
        fun version(position: Int?): Entry? = if (position == null) entry else entry.versions().getOrNull(position)
    }

    /** Everything a lock drops. */
    private class Unlocked(
        val key: SessionKey,
        root: Group,
        private val recycleBinId: UUID?,
        val customIcons: Map<UUID, ByteArray>,
    ) {
        /** KeePass wraps everything in one root group, which only names the database. */
        val top: Group = if (root.entries.isEmpty()) root.groups.singleOrNull() ?: root else root
        val groups = HashMap<UUID, Group>()
        val entries = LinkedHashMap<UUID, Place>()
        var recycleBin: Group? = null
        val live: List<Place>
        val references: FieldReferences

        init {
            index(top, emptyList(), emptyList(), true, false)
            live = entries.values.filterNot { it.isInRecycleBin }
            references = FieldReferences(entries.values.map { it.entry }, entries.mapValues { it.value.entry }, key)
        }

        private fun index(group: Group, path: List<String>, inherited: List<String>, searchable: Boolean, inBin: Boolean) {
            val isSearchable = group.searchable ?: searchable
            val isInBin = inBin || group.id == recycleBinId
            if (group.id == recycleBinId) recycleBin = group
            groups[group.id] = group
            val tags = inherited + group.tags
            for (entry in group.entries) {
                entries[entry.id] = Place(entry, path, (entry.tags + tags).distinct(), isSearchable, entries.size, isInBin)
            }
            group.groups.forEach { index(it, path + it.name, tags, isSearchable, isInBin) }
        }

        fun content(group: Group, sort: Sort, now: Instant = Instant.now()): GroupContent {
            val isBin = group.id == recycleBinId
            val order = groupOrder(sort)
            val (bins, others) = group.groups.partition { it.id == recycleBinId }
            return GroupContent(
                name = group.name,
                notes = group.notes,
                groups = (others.sortedWith(order).let { if (sort.descending) it.reversed() else it } + bins).map { child ->
                    GroupRow(
                        child.id,
                        child.name,
                        Icon(child.iconId, child.customIcon),
                        child.entries.size + child.groups.size,
                        child.id == recycleBinId,
                        if (isBin) deleted(child.times) else null,
                    )
                },
                entries = rows(group.entries.mapNotNull { entries[it.id] }, sort, now, isBin),
            )
        }

        fun rows(places: List<Place>, sort: Sort, now: Instant = Instant.now(), inBin: Boolean = false): List<EntryRow> {
            val sorted = places.sortedWith(entryOrder(sort))
            return (if (sort.descending) sorted.reversed() else sorted).map { row(it, now, inBin) }
        }

        fun row(place: Place, now: Instant, inBin: Boolean = false): EntryRow {
            val entry = place.entry
            return EntryRow(
                id = entry.id,
                title = title(entry),
                username = visible(entry.username),
                icon = Icon(entry.iconId, entry.customIcon),
                hasCode = entry.oneTimeCode != null,
                isExpired = entry.isExpired(now),
                deleted = if (inBin) deleted(entry.times) else null,
            )
        }

        /** Null when only the device owner may see the value. */
        fun visible(field: FieldText): String? =
            field.plain?.let { if (FieldReferences.isIn(it)) references.resolve(it, cleared = false) else it }
                ?: "".takeIf { field.isEmpty }

        fun title(entry: Entry): String =
            if (FieldReferences.isIn(entry.title)) references.resolve(entry.title, cleared = false) ?: entry.title else entry.title

        fun fillable(now: Instant): List<Place> =
            live.filter { it.isSearchable && !it.entry.password.isEmpty && !it.entry.isExpired(now) }

        fun addresses(entry: Entry): List<String> = listOfNotNull(visible(entry.url)) + entry.moreUrls.map { it.second }

        private fun deleted(times: XmlTimes) = Deleted(times.previousParent?.let(groups::get)?.name, times.moved)

        private fun entryOrder(sort: Sort): Comparator<Place> = when (sort.key) {
            SortKey.Title -> compareBy<Place, String>(NaturalOrder) { it.entry.title }
                .thenBy(NaturalOrder) { it.entry.username.plain.orEmpty() }
            SortKey.Created -> compareBy { it.entry.times.created ?: Instant.MIN }
            SortKey.Modified -> compareBy { it.entry.times.modified ?: Instant.MIN }
            SortKey.Database -> compareBy { it.order }
        }

        private fun groupOrder(sort: Sort): Comparator<Group> = when (sort.key) {
            SortKey.Title -> compareBy(NaturalOrder) { it.name }
            SortKey.Created -> compareBy { it.times.created ?: Instant.MIN }
            SortKey.Modified -> compareBy { it.times.modified ?: Instant.MIN }
            SortKey.Database -> Comparator { _, _ -> 0 }
        }
    }

    private companion object {
        private val marks = Regex("\\p{Mn}+")

        fun fold(text: String): String =
            if (text.all { it.code < 0x80 }) text.lowercase()
            else marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

        fun Entry.versions(): List<Entry> = history.asReversed()
    }
}

/** Case-insensitive, with digit runs compared as numbers: `Site 9` comes before `Site 10`. */
internal object NaturalOrder : Comparator<String> {
    private val parts = Regex("""\d+|\D+""")

    override fun compare(left: String, right: String): Int {
        val a = parts.findAll(left.lowercase()).map { it.value }.toList()
        val b = parts.findAll(right.lowercase()).map { it.value }.toList()
        for (index in 0 until minOf(a.size, b.size)) {
            val x = a[index]
            val y = b[index]
            val order = if (x[0].isDigit() && y[0].isDigit()) {
                val m = x.trimStart('0')
                val n = y.trimStart('0')
                if (m.length != n.length) m.length - n.length else m.compareTo(n)
            } else {
                x.compareTo(y)
            }
            if (order != 0) return order
        }
        return a.size - b.size
    }
}
