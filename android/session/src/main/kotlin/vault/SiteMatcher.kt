package vault

class SiteMatches<T>(val exact: List<T>, val possible: List<T>) {
    fun <R> map(transform: (T) -> R) = SiteMatches(exact.map(transform), possible.map(transform))
}

/** Which stored logins belong to a website. */
internal object SiteMatcher {
    private val appleAppId = Regex("""[A-Z0-9]{10}(\.[A-Za-z0-9-]+)+""")

    /**
     * Exact matches store the origin's own host. Without any, logins elsewhere on the same
     * registrable domain are possible matches, which the user has to pick.
     */
    fun <T> match(candidates: List<Pair<T, List<String>>>, origin: String): SiteMatches<T> {
        val host = SiteHost.parse(origin) ?: return SiteMatches(emptyList(), emptyList())
        val hosts = candidates.map { (id, addresses) ->
            id to addresses.filterNot { appleAppId.matches(it.trim()) }.mapNotNull(SiteHost::parse)
        }
        val exact = hosts.filter { host in it.second }.map { it.first }
        if (exact.isNotEmpty()) return SiteMatches(exact, emptyList())
        val domain = host.registrableDomain ?: return SiteMatches(emptyList(), emptyList())
        val related = hosts.filter { (_, stored) -> stored.any { it.registrableDomain == domain } }
        val (below, elsewhere) = related.partition { (_, stored) -> stored.any { it.isSubdomainOf(host) } }
        return SiteMatches(emptyList(), (below + elsewhere).map { it.first })
    }
}
