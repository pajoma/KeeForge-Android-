package vault

import java.net.IDN

/**
 * The normalized host of a web address. The rules are the numbered ones in
 * `Packages/SiteMatching/AGENTS.md`; both matchers run the same shared cases.
 */
class SiteHost private constructor(val name: String) {
    /** The part of the host its owner registered, or null when nobody owns it alone. */
    val registrableDomain: String? get() = registrableDomain(name)

    internal fun isSubdomainOf(parent: SiteHost): Boolean {
        val domain = parent.registrableDomain ?: return false
        return name.endsWith(".${parent.name}") && registrableDomain == domain
    }

    override fun equals(other: Any?) = other is SiteHost && other.name == name

    override fun hashCode() = name.hashCode()

    override fun toString() = name

    companion object {
        private val scheme = Regex("[A-Za-z][A-Za-z0-9+.-]*")

        fun parse(address: String): SiteHost? = webAddress(address)?.let { SiteHost(normalize(it.host)) }

        internal class WebAddress(val text: String, val host: String)

        /** Null unless [address] is an http or https address; one without a scheme counts as https. */
        internal fun webAddress(address: String): WebAddress? {
            // Browsers read `\` as `/`, so the host of `https://a.com\@b.com` is `a.com`.
            var text = address.trim().replace('\\', '/')
            if (!text.contains("://") || !scheme.matches(text.substringBefore("://"))) text = "https://$text"
            val name = text.substringBefore("://").lowercase()
            if (name != "http" && name != "https") return null
            val authority = text.substringAfter("://").takeWhile { it !in "/?#" }.substringAfterLast('@')
            val host = if (authority.startsWith('[')) {
                authority.substringAfter('[').substringBefore(']', "").takeIf { ':' in it } ?: return null
            } else {
                val port = authority.substringAfter(':', "")
                if (!port.all { it in '0'..'9' }) return null
                ascii(authority.substringBefore(':')) ?: return null
            }
            return WebAddress(text, host)
        }

        /** The punycode form, which is the one browsers request. */
        private fun ascii(host: String): String? {
            if (host.isEmpty() || host.any { it.isWhitespace() || it in "<>\"{}|^`%" }) return null
            if (host.all { it.code < 0x80 }) return host
            return try {
                IDN.toASCII(host, IDN.ALLOW_UNASSIGNED)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun normalize(host: String): String {
            val name = host.lowercase().trimEnd('.')
            val rest = name.removePrefix("www.")
            return if (rest != name && registrableDomain(rest) != null) rest else name
        }

        private fun registrableDomain(host: String): String? =
            if (isIpAddress(host)) null else PublicSuffixes.registrableDomain(host)

        private fun isIpAddress(host: String): Boolean {
            if (':' in host) return true
            val last = host.split('.').last { it.isNotEmpty() || host.all { char -> char == '.' } }
            return last.isNotEmpty() && last.all { it in '0'..'9' } ||
                last.startsWith("0x") && last.drop(2).all { it in '0'..'9' || it in 'a'..'f' }
        }
    }
}

/** The Public Suffix List (https://publicsuffix.org, MPL 2.0), including its private section. */
internal object PublicSuffixes {
    private val rules: Set<String> by lazy {
        val stream = checkNotNull(PublicSuffixes::class.java.getResourceAsStream("/public_suffix_list.dat"))
        stream.bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }
                .mapTo(HashSet(16_384)) { rule -> if (rule.all { it.code < 0x80 }) rule else punycode(rule) }
        }
    }

    private fun punycode(rule: String): String {
        val prefix = if (rule.startsWith("*.")) "*." else if (rule.startsWith("!")) "!" else ""
        return prefix + IDN.toASCII(rule.removePrefix(prefix), IDN.ALLOW_UNASSIGNED)
    }

    /** The public suffix plus one label. The longest rule wins, an exception beats it, and `*` is the default. */
    fun registrableDomain(host: String): String? {
        val labels = host.split('.').dropWhile { it.isEmpty() }
        if (labels.size < 2 || labels.any { it.isEmpty() }) return null
        for (start in labels.indices) {
            val name = labels.drop(start).joinToString(".")
            val parent = labels.drop(start + 1).joinToString(".")
            when {
                "!$name" in rules -> return name
                name in rules || (parent.isNotEmpty() && "*.$parent" in rules) ->
                    return if (start == 0) null else labels.drop(start - 1).joinToString(".")
            }
        }
        return labels.takeLast(2).joinToString(".")
    }
}

object Websites {
    /** The address a tap opens in the browser: http and https only, everything else is null. */
    fun openable(address: String): String? {
        val text = address.trim().replace('\\', '/')
        if ("://" !in text && ':' in text) {
            // `mailto:x` has no host; `example.com:8080/x` has a port.
            val port = text.substringAfter(':').takeWhile { it !in "/?#" }
            if (port.isEmpty() || !port.all { it in '0'..'9' }) return null
        }
        return SiteHost.webAddress(text)?.text
    }
}
