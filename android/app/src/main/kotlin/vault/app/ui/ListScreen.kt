package vault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vault.DatabaseSession
import vault.EntryRow
import vault.FieldId
import vault.GroupRow
import vault.Home
import vault.Sort
import vault.SortKey
import vault.app.OpenVault
import vault.app.R
import vault.app.data.Tile

/** What a list shows, whatever it lists. */
private class ListContent(
    val title: String? = null,
    val notes: String = "",
    val home: Home? = null,
    val groups: List<GroupRow> = emptyList(),
    val entries: List<EntryRow> = emptyList(),
)

private fun DatabaseSession.content(route: ListRoute, sort: Sort): ListContent = when (route.listing) {
    Listing.Home -> home(sort).let { ListContent(home = it, groups = it.root.groups.filterNot { group -> group.isRecycleBin }, entries = it.root.entries) }
    Listing.Group -> group(UUID.fromString(route.argument), sort)?.let { ListContent(it.name, it.notes, groups = it.groups, entries = it.entries) } ?: ListContent()
    Listing.All -> ListContent(entries = allEntries(sort))
    Listing.Codes -> ListContent(entries = codes(sort))
    Listing.Tag -> ListContent(route.argument, entries = tagged(route.argument, sort))
    Listing.RecycleBin -> recycleBin(sort)?.let { ListContent(groups = it.groups, entries = it.entries) } ?: ListContent()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(vault: OpenVault, route: ListRoute, navigation: NavHostController) {
    val app = app()
    val session = vault.session
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val databases by app.library.databases.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf<String?>(null) }
    val content = session.load(route, settings.sort) { content(route, settings.sort) }
    val found = query?.takeIf(String::isNotBlank)?.let { text ->
        session.load(text, settings.sort, settings.searchProtected) { search(text, settings.searchProtected, settings.sort) }
    }
    val title = when (route.listing) {
        Listing.Home -> databases.firstOrNull { it.id == route.database }?.name.orEmpty()
        Listing.All -> stringResource(R.string.all_entries)
        Listing.Codes -> stringResource(R.string.verification_codes)
        Listing.RecycleBin -> stringResource(R.string.recycle_bin)
        Listing.Group, Listing.Tag -> content?.title.orEmpty()
    }
    BackHandler(query != null) { query = null }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 840.dp
        var selected by remember { mutableStateOf<UUID?>(null) }
        val openEntry = { row: EntryRow ->
            if (isWide) selected = row.id else navigation.navigate(EntryRoute(route.database, row.id.toString()))
        }
        Row(Modifier.fillMaxSize()) {
            Scaffold(
                Modifier.weight(1f),
                topBar = {
                    TopAppBar(
                        title = {
                            query?.let { text ->
                                SearchField(text) {
                                    query = it
                                    app.autoLocker.onActivity()
                                }
                            } ?: Text(title)
                        },
                        navigationIcon = { BackButton { if (query != null) query = null else navigation.navigateUp() } },
                        actions = {
                            if (query == null) {
                                IconButton({ query = "" }) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
                            } else {
                                IconButton({ query = null }) { Icon(Icons.Outlined.Close, stringResource(R.string.close)) }
                            }
                            SortMenu(settings.sort) { sort -> app.settings.update { it.copy(sortKey = sort.key, sortDescending = sort.descending) } }
                            IconButton({ app.lockByHand(route.database) }) {
                                Icon(Icons.Outlined.Lock, stringResource(R.string.lock_database))
                            }
                        },
                    )
                },
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    if (query.isNullOrBlank()) {
                        content?.let { ListBody(vault, it, route, navigation, settings.hiddenTiles, settings.showStrength, openEntry) }
                    } else if (found != null) {
                        if (found.isEmpty()) {
                            EmptyMessage(stringResource(R.string.no_results))
                        } else {
                            LazyColumn(contentPadding = PaddingValues(16.dp)) {
                                items(found, { it.id }) { EntryItem(session, it, settings.showStrength, onOpen = { openEntry(it) }) }
                            }
                        }
                    }
                }
            }
            if (isWide) {
                VerticalDivider()
                Box(Modifier.weight(1.4f)) {
                    selected?.let { id ->
                        EntryScreen(session, id, null, onBack = null) { version ->
                            navigation.navigate(EntryRoute(route.database, id.toString(), version))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListBody(
    vault: OpenVault,
    content: ListContent,
    route: ListRoute,
    navigation: NavHostController,
    hiddenTiles: Set<Tile>,
    showStrength: Boolean,
    onOpen: (EntryRow) -> Unit,
) {
    val home = content.home
    if (home == null && content.groups.isEmpty() && content.entries.isEmpty()) {
        val message = when (route.listing) {
            Listing.Codes -> R.string.no_codes
            Listing.RecycleBin -> R.string.recycle_bin_empty
            Listing.Group -> R.string.empty_group
            else -> R.string.no_entries
        }
        EmptyMessage(stringResource(message), content.notes.ifEmpty { null })
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        vault.copiedAt?.takeIf { home != null }?.let { copiedAt ->
            item {
                Card(Modifier.padding(bottom = 12.dp)) {
                    Text(
                        stringResource(R.string.offline_copy, copiedAt.shown(time = true)),
                        Modifier.padding(16.dp),
                        color = LocalVaultColors.current.warning,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (home != null) item { Tiles(home, hiddenTiles, route.database, navigation) }
        if (content.notes.isNotEmpty()) {
            item { Text(content.notes, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        if (content.groups.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.groups)) }
            items(content.groups, { "group-${it.id}" }) { group ->
                GroupItem(vault.session, group) {
                    navigation.navigate(
                        if (group.isRecycleBin) ListRoute(route.database, Listing.RecycleBin)
                        else ListRoute(route.database, Listing.Group, group.id.toString()),
                    )
                }
            }
        }
        if (content.entries.isNotEmpty()) {
            if (content.groups.isNotEmpty()) item { SectionTitle(stringResource(R.string.entries)) }
            items(content.entries, { it.id }) { row ->
                EntryItem(vault.session, row, showStrength, showCode = route.listing == Listing.Codes) { onOpen(row) }
            }
        }
    }
}

@Composable
private fun Tiles(home: Home, hidden: Set<Tile>, database: String, navigation: NavHostController) {
    val colours = LocalVaultColors.current
    data class Shown(val tile: Tile, val icon: ImageVector, val color: Color, val label: Int, val count: Int, val route: Any)
    val tiles = listOfNotNull(
        Shown(Tile.All, Icons.AutoMirrored.Outlined.List, MaterialTheme.colorScheme.primary, R.string.all, home.allCount, ListRoute(database, Listing.All)),
        Shown(Tile.Codes, Icons.Outlined.Timer, colours.tileCodes, R.string.codes, home.codeCount, ListRoute(database, Listing.Codes)),
        Shown(Tile.Tags, Icons.AutoMirrored.Outlined.Label, colours.tileTags, R.string.tags, home.tagCount, TagsRoute(database)),
        home.recycleBinCount?.let {
            Shown(Tile.RecycleBin, Icons.Outlined.Delete, colours.tileTrash, R.string.recycle_bin, it, ListRoute(database, Listing.RecycleBin))
        },
    ).filter { it.tile !in hidden }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { tile ->
                    Card(Modifier.weight(1f).clickable { navigation.navigate(tile.route) }.semantics(mergeDescendants = true) {}) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Box(Modifier.size(36.dp).background(tile.color, CircleShape), Alignment.Center) {
                                Icon(tile.icon, null, Modifier.size(20.dp), tint = Color.White)
                            }
                            Text(tile.count.toString(), style = MaterialTheme.typography.headlineSmall)
                        }
                        Text(
                            stringResource(tile.label),
                            Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun deletedText(deleted: vault.Deleted?): String? {
    if (deleted == null) return null
    val from = deleted.from?.takeIf(String::isNotEmpty)?.let { stringResource(R.string.deleted_from, it) }
    val at = deleted.at?.let { stringResource(R.string.deleted_on, it.shown()) }
    return listOfNotNull(from, at).joinToString(" · ").ifEmpty { null }
}

@Composable
private fun GroupItem(session: DatabaseSession, group: GroupRow, onOpen: () -> Unit) {
    Card(Modifier.padding(bottom = 6.dp)) {
        ItemRow(
            headlineContent = { Text(group.name) },
            supportingContent = deletedText(group.deleted)?.let { { Text(it) } },
            leadingContent = { ItemIcon(session, group.icon, group.name, isGroup = true) },
            trailingContent = { Text(group.count.toString()) },
            modifier = Modifier.clickable(onClick = onOpen),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EntryItem(session: DatabaseSession, row: EntryRow, showStrength: Boolean, showCode: Boolean = false, onOpen: () -> Unit) {
    val actions = rememberSecretActions()
    val scope = rememberCoroutineScope()
    var isMenuOpen by remember { mutableStateOf(false) }
    val colours = LocalVaultColors.current
    val title = row.title.ifEmpty { stringResource(R.string.untitled) }
    Card(Modifier.padding(bottom = 6.dp)) {
        ItemRow(
            headlineContent = { Text(title) },
            supportingContent = {
                Column {
                    row.username?.takeIf(String::isNotEmpty)?.let { Text(it) }
                    deletedText(row.deleted)?.let { Text(it) }
                    if (showCode) CodeText(session, row.id)
                    if (showStrength) session.load(row.id) { strength(row.id) }?.let { StrengthText(it) }
                }
            },
            leadingContent = { ItemIcon(session, row.icon, title) },
            trailingContent = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (row.isExpired) Badge(stringResource(R.string.expired), colours.danger)
                    if (row.hasCode && !showCode) {
                        Icon(Icons.Outlined.Timer, stringResource(R.string.verification_code), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            modifier = Modifier.combinedClickable(
                onLongClickLabel = stringResource(R.string.actions),
                onLongClick = { isMenuOpen = true },
                onClick = onOpen,
            ),
        )
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            fun act(block: suspend () -> Unit) {
                isMenuOpen = false
                scope.launch { block() }
            }
            DropdownMenuItem({ Text(stringResource(R.string.copy_username)) }, {
                act { row.username?.let(actions::copyPlain) ?: actions.copy(session, row.id, FieldId.UserName) }
            }, enabled = row.username != "")
            DropdownMenuItem({ Text(stringResource(R.string.copy_password)) }, { act { actions.copy(session, row.id, FieldId.Password) } })
            if (row.hasCode) {
                DropdownMenuItem({ Text(stringResource(R.string.copy_code)) }, { act { actions.copyCode(session, row.id) } })
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.14f), shape = CircleShape) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = color, style = MaterialTheme.typography.labelMedium)
    }
}

/** The current code, large and in groups, with the seconds it stays valid. */
@Composable
fun CodeText(session: DatabaseSession, entry: UUID, modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            delay(1000 - now.toEpochMilli() % 1000)
        }
    }
    val code = session.load(entry, now.epochSecond) { code(entry, now) } ?: return
    val remaining = pluralStringResource(R.plurals.seconds_remaining, code.secondsRemaining, code.secondsRemaining)
    Row(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(
            groupedCode(code.code),
            Modifier.semantics { contentDescription = code.code.toList().joinToString(" ") },
            style = MaterialTheme.typography.headlineMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
        )
        Box(Modifier.size(30.dp).semantics { contentDescription = remaining }, Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(
                progress = { code.secondsRemaining.toFloat() / code.periodSeconds },
                strokeWidth = 2.dp,
                color = if (code.secondsRemaining <= 5) LocalVaultColors.current.danger else MaterialTheme.colorScheme.primary,
            )
            Text(code.secondsRemaining.toString(), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SearchField(text: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = text,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        placeholder = { Text(stringResource(R.string.search)) },
        singleLine = true,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun SortMenu(sort: Sort, onChange: (Sort) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton({ isOpen = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.sort)) }
        DropdownMenu(isOpen, { isOpen = false }) {
            val keys = listOf(
                SortKey.Title to R.string.sort_title,
                SortKey.Created to R.string.sort_created,
                SortKey.Modified to R.string.sort_modified,
                SortKey.Database to R.string.sort_database,
            )
            keys.forEach { (key, label) -> ChoiceItem(label, sort.key == key) { onChange(sort.copy(key = key)) } }
            HorizontalDivider()
            ChoiceItem(R.string.ascending, !sort.descending) { onChange(sort.copy(descending = false)) }
            ChoiceItem(R.string.descending, sort.descending) { onChange(sort.copy(descending = true)) }
        }
    }
}

@Composable
private fun ChoiceItem(label: Int, isChosen: Boolean, onChoose: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { RadioButton(isChosen, null) },
        onClick = onChoose,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(session: DatabaseSession, database: String, navigation: NavHostController) {
    val tags = session.load { tags() }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.tags)) }, navigationIcon = { BackButton(navigation::navigateUp) })
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (tags?.isEmpty() == true) EmptyMessage(stringResource(R.string.no_tags))
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                items(tags.orEmpty(), { it.name }) { tag ->
                    Card(Modifier.padding(bottom = 6.dp)) {
                        ItemRow(
                            headlineContent = { Text(tag.name) },
                            supportingContent = { Text(pluralStringResource(R.plurals.entry_count, tag.count, tag.count)) },
                            leadingContent = { Icon(Icons.AutoMirrored.Outlined.Label, null, tint = LocalVaultColors.current.tileTags) },
                            modifier = Modifier.clickable { navigation.navigate(ListRoute(database, Listing.Tag, tag.name)) },
                        )
                    }
                }
            }
        }
    }
}
