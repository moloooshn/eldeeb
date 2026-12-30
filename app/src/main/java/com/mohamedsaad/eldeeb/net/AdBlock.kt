package com.mohamedsaad.eldeeb.net

import android.content.Context
import java.io.ByteArrayOutputStream

/**
 * The browser's ad and tracker blocker.
 *
 * What it blocks with: StevenBlack's unified hosts list, plus the host rules from EasyList,
 * EasyPrivacy and the uBlock Origin filter lists (see `assets/blocklist_sources.txt` for the
 * sources and their licences). Together that is 180,652 unconditional hosts, 4 host exceptions,
 * 6,227 conditional hosts and 6,843 path rules.
 *
 * Four things make it strong rather than decorative:
 *
 *  - it is asked on the request path, so a blocked host never leaves the phone: the WebView
 *    gets an empty answer instead of the ad;
 *  - a host is matched on itself and on every parent domain, so `ads.example.com` is caught by
 *    the rule for `example.com` while `notexample.com` is not;
 *  - a host exception is honoured before anything else, so a rule that would break a page he
 *    uses loses to the exception the list itself carries;
 *  - a rule that carries a condition is honoured with its condition. `||example.com^$script`
 *    fires for scripts and nothing else, `$third-party` fires only when the request is not from
 *    the page's own site, and a rule whose condition the matcher cannot know (`$domain=`,
 *    `$popup`, `$redirect`) is not shipped at all. Stripping the condition and blocking the
 *    whole host is how an ad blocker starts breaking pages, and a blocker that breaks pages
 *    gets switched off.
 *
 * The hosts are kept as 32-bit FNV-1a hashes in a sorted array, stored on disk as the gaps
 * between them (varints), so the whole list is 463 KB in the APK and loading it is one read and
 * one pass of addition - no strings, no sorting, no hashing at startup. 32 bits is deliberate:
 * 186k hosts cost 745 KB of heap instead of 1.5 MB, and the expected collisions across the whole
 * name space are a handful. A collision blocks one extra domain; it can never let a listed one
 * through.
 *
 * The conditional rules keep the same gap-encoded hash table plus a 3-byte mask per rule: one
 * bit per (request type, first or third party) pair, so a host with three rules costs the same
 * as a host with one. 6,227 rules are 36.6 KB.
 *
 * What it does not do: cosmetic rules (`##`), regex rules, and rules that need a script or a
 * per-site scope. Those are counted in `blocklist_sources.txt` and not shipped: hiding page
 * elements is a separate script that runs in the page, and a rule that loads without being
 * honoured would be worse than none.
 */
class AdBlock private constructor(
    private val domains: IntArray,
    private val exceptions: IntArray,
    private val pathRules: Map<Int, List<PathRule>>,
    private val cond: Cond = Cond(IntArray(0), IntArray(0)),
) {
    /** The conditional table: hashes and their masks, kept together so one read loads both. */
    class Cond(val hashes: IntArray, val masks: IntArray)

    constructor(context: Context) : this(
        domains = loadHashes(context, ASSET),
        exceptions = loadHashes(context, EXCEPTIONS_ASSET),
        pathRules = loadPathRules(context),
        cond = loadCond(context),
    )

    val size: Int get() = domains.size

    val exceptionCount: Int get() = exceptions.size

    val pathRuleCount: Int get() = pathRules.values.sumOf { it.size }

    /** Conditional host rules shipped with a request-type mask. */
    val conditionalCount: Int get() = cond.hashes.size

    /**
     * True when this host, or any parent of it, is on the list and not excepted.
     *
     * Unconditional rules only: a host that is listed for scripts alone is not "blocked" for
     * the downloader, which is not fetching a script.
     */
    fun isBlocked(host: String): Boolean {
        if (host.isEmpty() || domains.isEmpty()) return false
        val clean = host.lowercase().substringBefore(':').removePrefix("www.")
        if (clean.isEmpty()) return false
        if (matchesAny(clean, exceptions)) return false
        return matchesAny(clean, domains)
    }

    /**
     * True when the whole request should be dropped: a listed host, a conditional rule whose
     * condition this request meets, a path rule from one of the lists, or a URL whose path is
     * one of the ad-serving shapes the lists do not catch by host alone. Deliberately narrow -
     * a false positive here breaks a page someone is trying to use.
     *
     * [pageUrl] is the page the request came from, used only to tell first-party from
     * third-party. Without it a request counts as first-party, so a `$third-party` rule can
     * never over-block.
     */
    fun shouldBlockUrl(
        url: String,
        pageUrl: String? = null,
        type: RequestType = RequestType.OTHER,
    ): Boolean {
        // A blocker built only from conditional rules (the tests) has no unconditional table,
        // and must still be asked.
        if (url.isEmpty() || (domains.isEmpty() && cond.hashes.isEmpty())) return false
        val lower = url.lowercase()
        if (lower.startsWith("data:") || lower.startsWith("blob:")) return false
        val host = runCatching { java.net.URI(lower).host.orEmpty() }.getOrDefault("")
        if (host.isNotEmpty() && (isBlocked(host) || AdHosts.isBlocked(host))) return true
        val bit = 1 shl (type.index * 2 + if (isThirdParty(host, pageUrl)) 1 else 0)
        if (host.isNotEmpty() && condBlocks(host, bit)) return true
        val afterScheme = lower.substringAfter("://", lower)
        val slash = afterScheme.indexOf('/')
        if (slash < 0) return false
        val path = afterScheme.substring(slash)
        if (pathMatchesRule(host, path, bit)) return true
        return AD_PATH_MARKERS.any { path.contains(it) }
    }

    /**
     * A conditional rule for this host or a parent of it whose mask covers this request.
     *
     * The walk continues past a parent whose mask does not match: a rule can be written for
     * `ads.example.com` and another for `example.com`, and the request may meet only the
     * higher one.
     */
    private fun condBlocks(host: String, bit: Int): Boolean {
        if (cond.hashes.isEmpty()) return false
        var name = host.lowercase().substringBefore(':').removePrefix("www.")
        while (name.isNotEmpty()) {
            val index = indexOf(cond.hashes, hash(name))
            if (index >= 0 && (cond.masks[index] and bit) != 0) return true
            val dot = name.indexOf('.')
            if (dot < 0) break
            name = name.substring(dot + 1)
        }
        return false
    }

    /**
     * `||host/path` rules: the rule fires when the URL's path contains the rule's parts, in
     * order, where the list used `^` as a separator and `*` as anything. A rule that also
     * carried a condition only fires for a request that meets it.
     */
    private fun pathMatchesRule(host: String, path: String, bit: Int): Boolean {
        if (pathRules.isEmpty() || host.isEmpty()) return false
        var name = host.lowercase().substringBefore(':').removePrefix("www.")
        while (name.isNotEmpty()) {
            val rules = pathRules[hash(name)]
            if (rules != null) {
                for (rule in rules) {
                    if (rule.mask != 0 && (rule.mask and bit) == 0) continue
                    if (rule.matches(path)) return true
                }
            }
            val dot = name.indexOf('.')
            if (dot < 0) break
            name = name.substring(dot + 1)
        }
        return false
    }

    /** A `||host/path` rule, reduced to the pieces the URL's path has to contain in order. */
    class PathRule(rule: String, val mask: Int = 0) {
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

    private fun contains(table: IntArray, target: Int): Boolean = indexOf(table, target) >= 0

    /** Position of [target] in a table sorted as unsigned, or -1. */
    private fun indexOf(table: IntArray, target: Int): Int {
        var low = 0
        var high = table.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            // Unsigned: the table is ordered by the hash's bits, not by its sign, so half of it
            // would be on the wrong side of the search if this compared as Int.
            when (java.lang.Integer.compareUnsigned(table[mid], target)) {
                -1 -> low = mid + 1
                1 -> high = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    /** The kinds of request the lists can name, in the order the generator numbers them. */
    enum class RequestType(val index: Int) {
        OTHER(0), SCRIPT(1), IMAGE(2), STYLESHEET(3), SUBDOCUMENT(4), XHR(5),
        MEDIA(6), FONT(7), WEBSOCKET(8), PING(9), DOCUMENT(10), OBJECT(11),
    }

    companion object {
        const val ASSET = "blocklist.bin"
        const val EXCEPTIONS_ASSET = "blocklist_exceptions.bin"
        const val COND_ASSET = "blocklist_cond.bin"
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

        /**
         * What kind of request this is, from what the WebView already knows.
         *
         * The destination header is the page telling us itself; the accept header is the next
         * best guess, and the file extension the last. Anything still unknown stays OTHER,
         * which only matches rules that named no type at all - a rule written for scripts does
         * not fire on a request we could not identify.
         */
        fun typeOf(
            isMainFrame: Boolean,
            destination: String?,
            accept: String?,
            url: String,
        ): RequestType {
            if (isMainFrame) return RequestType.DOCUMENT
            when (destination?.trim()?.lowercase()) {
                "script", "worker", "sharedworker", "serviceworker" -> return RequestType.SCRIPT
                "image" -> return RequestType.IMAGE
                "style" -> return RequestType.STYLESHEET
                "iframe", "frame", "embed", "object" -> return RequestType.SUBDOCUMENT
                "empty", "audio", "video" -> return RequestType.XHR
                "font" -> return RequestType.FONT
                "document" -> return RequestType.DOCUMENT
                "manifest" -> return RequestType.OTHER
            }
            val type = accept?.lowercase().orEmpty()
            when {
                type.contains("text/css") -> return RequestType.STYLESHEET
                type.contains("javascript") || type.contains("ecmascript") -> return RequestType.SCRIPT
                type.contains("image/") -> return RequestType.IMAGE
                type.contains("font/") || type.contains("application/font") -> return RequestType.FONT
                type.contains("text/html") -> return RequestType.SUBDOCUMENT
                type.contains("video/") || type.contains("audio/") -> return RequestType.MEDIA
            }
            val path = url.substringAfter("://", url).substringAfter('/', "")
                .substringBefore('?').lowercase()
            return when (path.substringAfterLast('.', "")) {
                "js", "mjs" -> RequestType.SCRIPT
                "css" -> RequestType.STYLESHEET
                "png", "jpg", "jpeg", "gif", "webp", "avif", "svg", "ico", "bmp" -> RequestType.IMAGE
                "woff", "woff2", "ttf", "otf" -> RequestType.FONT
                "mp4", "webm", "m3u8", "mp3", "m4a", "aac", "ogg", "ts" -> RequestType.MEDIA
                else -> RequestType.OTHER
            }
        }

        /**
         * True when the request is not from the page's own site.
         *
         * Without a page URL the answer is first-party: a conditional rule is never allowed to
         * fire on a guess, because the guess is what breaks a page.
         */
        fun isThirdParty(host: String, pageUrl: String?): Boolean {
            if (host.isEmpty() || pageUrl.isNullOrEmpty()) return false
            val page = runCatching { java.net.URI(pageUrl.lowercase()).host.orEmpty() }
                .getOrDefault("").removePrefix("www.")
            val request = host.lowercase().substringBefore(':').removePrefix("www.")
            if (page.isEmpty() || request.isEmpty()) return false
            if (request == page) return false
            if (request.endsWith(".$page") || page.endsWith(".$request")) return false
            return registrable(request) != registrable(page)
        }

        /** The last two labels, or three where the second-to-last is a public suffix. */
        private fun registrable(host: String): String {
            val labels = host.split('.')
            if (labels.size <= 2) return host
            val second = labels[labels.size - 2]
            val take = if (second in PUBLIC_SECOND_LEVEL) 3 else 2
            return labels.takeLast(take).joinToString(".")
        }

        private val PUBLIC_SECOND_LEVEL = setOf(
            "co", "com", "net", "org", "gov", "ac", "edu", "or", "ne", "go",
        )

        /** A blocker over a list of domains, for tests and for a list built at runtime. */
        fun of(
            lines: Sequence<String>,
            conditional: Sequence<Pair<String, Int>> = emptySequence(),
        ): AdBlock {
            // Sorted by the hash of the host, as unsigned - the order the tables are searched
            // in. Sorting by the host itself parses a domain as a number and throws.
            val rows = conditional.toList()
                .sortedBy { hash(it.first).toLong() and 0xFFFFFFFFL }
            return AdBlock(
                domains = parse(lines),
                exceptions = IntArray(0),
                pathRules = emptyMap(),
                cond = Cond(
                    hashes = rows.map { hash(it.first) }.toIntArray(),
                    masks = rows.map { it.second }.toIntArray(),
                ),
            )
        }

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

        /**
         * The conditional table: a gap-encoded hash followed by its three mask bytes, entry by
         * entry.
         *
         * The first version put every hash first and every mask after them, which cannot be
         * read: the boundary is not written anywhere, so the reader ran past the last hash and
         * decoded mask bytes as more hashes. Interleaved, each entry ends where its mask ends.
         */
        fun decodeConditional(bytes: ByteArray): Pair<IntArray, IntArray> {
            val hashes = java.util.ArrayList<Int>(bytes.size / 4 + 1)
            val masks = java.util.ArrayList<Int>(bytes.size / 4 + 1)
            var at = 0
            var value = 0
            var shift = 0
            while (at < bytes.size) {
                val b = bytes[at].toInt() and 0xFF
                at++
                value += (b and 0x7F) shl shift
                if (b and 0x80 != 0) {
                    shift += 7
                    continue
                }
                if (at + 3 > bytes.size) break
                val mask = (bytes[at].toInt() and 0xFF) or
                    ((bytes[at + 1].toInt() and 0xFF) shl 8) or
                    ((bytes[at + 2].toInt() and 0xFF) shl 16)
                at += 3
                hashes.add(value)
                masks.add(mask)
                shift = 0
            }
            return hashes.toIntArray() to masks.toIntArray()
        }

        private fun loadHashes(context: Context, asset: String): IntArray = runCatching {
            context.assets.open(asset).use { decodeGaps(it.readBytes()) }
        }.getOrDefault(IntArray(0))

        private fun loadCond(context: Context): Cond = runCatching {
            val (hashes, masks) = context.assets.open(COND_ASSET).use { decodeConditional(it.readBytes()) }
            Cond(hashes, masks)
        }.getOrDefault(Cond(IntArray(0), IntArray(0)))

        private fun loadPathRules(context: Context): Map<Int, List<PathRule>> = runCatching {
            val rules = HashMap<Int, MutableList<PathRule>>(2048)
            context.assets.open(PATHS_ASSET).bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val key = line.substring(0, tab).toIntOrNull(16) ?: continue
                    val rest = line.substring(tab + 1)
                    val split = rest.lastIndexOf('\t')
                    // Two columns is a rule written before the masks existed; treat it as
                    // unconditional rather than dropping it.
                    val mask = if (split > 0) rest.substring(split + 1).toIntOrNull(16) ?: 0 else 0
                    val path = if (split > 0) rest.substring(0, split) else rest
                    rules.getOrPut(key) { ArrayList(2) }.add(PathRule(path, mask))
                }
            }
            rules
        }.getOrDefault(emptyMap())
    }
}
