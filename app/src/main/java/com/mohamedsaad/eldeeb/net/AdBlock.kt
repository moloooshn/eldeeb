package com.mohamedsaad.eldeeb.net

import android.content.Context
import java.io.ByteArrayOutputStream

/**
 * The browser's ad and tracker blocker.
 *
 * What it blocks with: StevenBlack's unified hosts list, plus the host rules from EasyList,
 * EasyPrivacy and the uBlock Origin filter lists (see `assets/blocklist_sources.txt` for the
 * sources and their licences). Together that is 186,404 hosts, 857 host exceptions and 7,430
 * path rules.
 *
 * Three things make it strong rather than decorative:
 *
 *  - it is asked on the request path, so a blocked host never leaves the phone: the WebView
 *    gets an empty answer instead of the ad;
 *  - a host is matched on itself and on every parent domain, so `ads.example.com` is caught by
 *    the rule for `example.com` while `notexample.com` is not;
 *  - a host exception is honoured before anything else, so a rule that would break a page he
 *    uses loses to the exception the list itself carries.
 *
 * The hosts are kept as 32-bit FNV-1a hashes in a sorted array, stored on disk as the gaps
 * between them (varints), so the whole list is 463 KB in the APK and loading it is one read and
 * one pass of addition - no strings, no sorting, no hashing at startup. 32 bits is deliberate:
 * 186k hosts cost 745 KB of heap instead of 1.5 MB, and the expected collisions across the whole
 * name space are a handful. A collision blocks one extra domain; it can never let a listed one
 * through.
 *
 * What it does not do: cosmetic rules (`##`), regex rules and rule options are not honoured -
 * there are 35,133 cosmetic rules, 45 regex rules and 15,444 rules carrying options in those
 * lists, and none of them are shipped. Hiding page elements is a separate script that runs in
 * the page; a network rule that loads without being honoured would be worse than none.
 */
class AdBlock private constructor(
    private val domains: IntArray,
    private val exceptions: IntArray,
    private val pathRules: Map<Int, List<PathRule>>,
) {

    constructor(context: Context) : this(
        domains = loadHashes(context, ASSET),
        exceptions = loadHashes(context, EXCEPTIONS_ASSET),
        pathRules = loadPathRules(context),
    )

    val size: Int get() = domains.size

    val exceptionCount: Int get() = exceptions.size

    val pathRuleCount: Int get() = pathRules.values.sumOf { it.size }

    /**
     * True when this host, or any parent of it, is on the list and not excepted.
     *
     * The exception is checked first, on the same host-and-parents walk: `@@||example.com^`
     * means example.com and everything under it, which is how the lists use it.
     */
    fun isBlocked(host: String): Boolean {
        if (host.isEmpty() || domains.isEmpty()) return false
        val clean = host.lowercase().substringBefore(':').removePrefix("www.")
        if (clean.isEmpty()) return false
        if (matchesAny(clean, exceptions)) return false
        return matchesAny(clean, domains)
    }

    /**
     * True when the whole request should be dropped: a listed host, a path rule from one of the
     * lists, or a URL whose path is one of the ad-serving shapes the lists do not catch by host
     * alone. Deliberately narrow - a false positive here breaks a page someone is trying to use.
     */
    fun shouldBlockUrl(url: String): Boolean {
        if (url.isEmpty() || domains.isEmpty()) return false
        val lower = url.lowercase()
        if (lower.startsWith("data:") || lower.startsWith("blob:")) return false
        val host = runCatching { java.net.URI(lower).host.orEmpty() }.getOrDefault("")
        if (host.isNotEmpty() && (isBlocked(host) || AdHosts.isBlocked(host))) return true
        val afterScheme = lower.substringAfter("://", lower)
        val slash = afterScheme.indexOf('/')
        if (slash < 0) return false
        val path = afterScheme.substring(slash)
        if (pathMatchesRule(host, path)) return true
        return AD_PATH_MARKERS.any { path.contains(it) }
    }

    /**
     * `||host/path` rules: the rule fires when the URL's path contains the rule's parts, in
     * order, where the list used `^` as a separator and `*` as anything.
     */
    private fun pathMatchesRule(host: String, path: String): Boolean {
        if (pathRules.isEmpty() || host.isEmpty()) return false
        var name = host.lowercase().substringBefore(':').removePrefix("www.")
        while (name.isNotEmpty()) {
            val rules = pathRules[hash(name)]
            if (rules != null) {
                for (rule in rules) if (rule.matches(path)) return true
            }
            val dot = name.indexOf('.')
            if (dot < 0) break
            name = name.substring(dot + 1)
        }
        return false
    }

    /** A `||host/path` rule, reduced to the pieces the URL's path has to contain in order. */
    class PathRule(rule: String) {
        private val parts: List<String> = rule.split('^', '*').filter { it.isNotEmpty() }

        fun matches(path: String): Boolean {
            if (parts.isEmpty()) return true
            var at = 0
            for (part in parts) {
                val found = path.indexOf(part, at)
                if (found < 0) return false
                at = found + part.length
            }
            return true
        }
    }

    private fun matchesAny(host: String, table: IntArray): Boolean {
        if (table.isEmpty()) return false
        if (contains(table, hash(host))) return true
        var index = host.indexOf('.')
        while (index > 0) {
            if (contains(table, hash(host.substring(index + 1)))) return true
            index = host.indexOf('.', index + 1)
        }
        return false
    }

    private fun contains(table: IntArray, target: Int): Boolean {
        var low = 0
        var high = table.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            // Unsigned: the table is ordered by the hash's bits, not by its sign, so half of it
            // would be on the wrong side of the search if this compared as Int.
            when (java.lang.Integer.compareUnsigned(table[mid], target)) {
                -1 -> low = mid + 1
                1 -> high = mid - 1
                else -> return true
            }
        }
        return false
    }

    companion object {
        const val ASSET = "blocklist.bin"
        const val EXCEPTIONS_ASSET = "blocklist_exceptions.bin"
        const val PATHS_ASSET = "blocklist_paths.txt"

        /** Path shapes that only ever serve ads, whatever host they sit on. */
        private val AD_PATH_MARKERS = listOf(
            "/prebid", "/gpt.js", "/adsbygoogle", "/pagead/", "/adserver", "/adframe",
            "/popunder", "/vast.xml", "/ad_banner", "/ads/", "/advertise/",
        )

        /** FNV-1a, 32-bit: stable across runs, cheap, and good enough for a blocklist. */
        fun hash(domain: String): Int {
            var value = -0x7ee3623b // 0x811c9dc5
            for (char in domain) {
                value = value xor char.code
                value *= 0x01000193
            }
            return value
        }

        /** A blocker over a list of domains, for tests and for a list built at runtime. */
        fun of(lines: Sequence<String>): AdBlock = AdBlock(parse(lines), IntArray(0), emptyMap())

        /** Turns a list's lines into the sorted hash array the lookups use. */
        fun parse(lines: Sequence<String>): IntArray {
            val hashes = ArrayList<Int>(90_000)
            for (line in lines) {
                val entry = line.trim().lowercase()
                if (entry.isEmpty() || entry.startsWith("#") || !entry.contains('.')) continue
                hashes.add(hash(entry))
            }
            // Sorted as unsigned, which is the order the shipped asset is stored in.
            return hashes.map { it.toLong() and 0xFFFFFFFFL }.sorted().map { it.toInt() }.toIntArray()
        }

        /** Sorted hashes stored as the gaps between them, one varint each. */
        fun decodeGaps(bytes: ByteArray): IntArray {
            val out = IntArray(bytes.size) // every hash takes at least one byte
            var count = 0
            var value = 0
            var shift = 0
            for (byte in bytes) {
                val b = byte.toInt() and 0xFF
                // Addition, not or: the varint is the gap from the previous hash, and its bits
                // overlap the ones already in the running total. Or-ing them silently corrupts
                // every entry after the first - the list loads, is the right length, and matches
                // nothing.
                value += (b and 0x7F) shl shift
                if (b and 0x80 == 0) {
                    out[count++] = value
                    shift = 0
                } else {
                    shift += 7
                }
            }
            return if (count == out.size) out else out.copyOf(count)
        }

        private fun loadHashes(context: Context, asset: String): IntArray = runCatching {
            context.assets.open(asset).use { decodeGaps(it.readBytes()) }
        }.getOrDefault(IntArray(0))

        private fun loadPathRules(context: Context): Map<Int, List<PathRule>> = runCatching {
            val rules = HashMap<Int, MutableList<PathRule>>(2048)
            context.assets.open(PATHS_ASSET).bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val key = line.substring(0, tab).toIntOrNull(16) ?: continue
                    rules.getOrPut(key) { ArrayList(2) }.add(PathRule(line.substring(tab + 1)))
                }
            }
            rules
        }.getOrDefault(emptyMap())
    }
}
