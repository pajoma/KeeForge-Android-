package vault.app.ui

import androidx.annotation.Keep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import java.util.UUID
import kotlinx.serialization.Serializable
import vault.app.OpenVault

@Serializable
data object DatabasesRoute

@Serializable
data object SettingsRoute

@Serializable
data class UnlockRoute(val database: String)

/** Navigation looks this class up by name, so the release build must not rename it. */
@Keep
enum class Listing { Home, Group, All, Codes, Tag, RecycleBin }

/** [argument] is the group's ID or the tag's name. */
@Serializable
data class ListRoute(val database: String, val listing: Listing, val argument: String = "")

@Serializable
data class TagsRoute(val database: String)

/** [version] is an earlier version's position, or -1 for the current entry. */
@Serializable
data class EntryRoute(val database: String, val entry: String, val version: Int = -1)

@Composable
fun VaultApp() {
    val app = app()
    val navigation = rememberNavController()
    val open by app.vaults.open.collectAsStateWithLifecycle()
    val current by navigation.currentBackStackEntryAsState()

    // A lock removes every screen of its database, also after the system restored them.
    LaunchedEffect(open, current) {
        val shown = current ?: return@LaunchedEffect
        if (listOf(ListRoute::class, TagsRoute::class, EntryRoute::class).none { shown.destination.hasRoute(it) }) return@LaunchedEffect
        val database = shown.arguments?.getString("database") ?: return@LaunchedEffect
        if (database !in open) navigation.replaceAll(UnlockRoute(database))
    }

    var isStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!isStarted) app.library.databases.value.firstOrNull { it.quickLaunch }?.let { navigation.navigate(UnlockRoute(it.id)) }
        isStarted = true
    }

    NavHost(navigation, DatabasesRoute) {
        composable<DatabasesRoute> {
            DatabasesScreen(
                onOpen = { navigation.navigate(UnlockRoute(it)) },
                onSettings = { navigation.navigate(SettingsRoute) },
            )
        }
        composable<SettingsRoute> { SettingsScreen(navigation::navigateUp) }
        composable<UnlockRoute> { entry ->
            val database = entry.toRoute<UnlockRoute>().database
            LaunchedEffect(open) {
                if (database in open) navigation.replaceAll(ListRoute(database, Listing.Home))
            }
            UnlockScreen(database, navigation::navigateUp)
        }
        composable<ListRoute> { entry ->
            val route = entry.toRoute<ListRoute>()
            WhenOpen(open[route.database]) { vault -> ListScreen(vault, route, navigation) }
        }
        composable<TagsRoute> { entry ->
            val route = entry.toRoute<TagsRoute>()
            WhenOpen(open[route.database]) { vault -> TagsScreen(vault.session, route.database, navigation) }
        }
        composable<EntryRoute> { entry ->
            val route = entry.toRoute<EntryRoute>()
            WhenOpen(open[route.database]) { vault ->
                EntryScreen(
                    vault.session,
                    UUID.fromString(route.entry),
                    route.version.takeIf { it >= 0 },
                    onBack = navigation::navigateUp,
                    onVersion = { navigation.navigate(route.copy(version = it)) },
                )
            }
        }
    }
}

@Composable
private fun WhenOpen(vault: OpenVault?, content: @Composable (OpenVault) -> Unit) {
    if (vault != null) content(vault)
}

private fun NavHostController.replaceAll(route: Any) = navigate(route) {
    popUpTo(DatabasesRoute)
    launchSingleTop = true
}
