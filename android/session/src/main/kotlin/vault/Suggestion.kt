package vault

import java.util.UUID

/** A login as the suggestion index knows it: hosts and app packages, never an address's path or credentials. */
data class Suggestion(val entry: UUID, val label: String, val title: String, val sites: List<String>) {
    companion object {
        /** Only exact matches: before unlocking there is no picker to choose a merely possible one. */
        fun forOrigin(all: List<Suggestion>, origin: String): List<Suggestion> =
            SiteMatcher.match(all.map { it to it.sites }, origin).exact

        fun forApp(all: List<Suggestion>, packageName: String): List<Suggestion> =
            all.filter { "androidapp://$packageName" in it.sites }
    }
}
