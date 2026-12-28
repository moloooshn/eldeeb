package com.mohamedsaad.eldeeb.net

import android.content.Context

/**
 * The browser's ad and tracker blocker.
 *
 * The list is StevenBlack's unified hosts file (86k ad, tracker and malware domains, MIT-style
 * public list) shipped in assets. Two things make it strong rather than decorative:
 *
 *  - it is asked on the request path, so a blocked host never leaves the phone: the WebView
 *    gets an empty answer instead of the ad;
 *  - a host is matched on itself and on every parent domain, so `ads.example.com` is caught by
 *    the rule for `example.com` while `notexample.com` is not.
 *
 * The domains are kept as 64-bit hashes in a sorted array - 86k strings in a HashSet cost a
 * phone about 7 MB, the same list as hashes costs 700 KB and the lookup is a binary search.
 * A hash collision would block one extra domain; it can never let an ad through.
 */
class AdBlock private constructor(private val domains: LongArray) {

    constructor(context: Context) : this(load(context))

    val size: Int get() = domains.size

    /** True when this host, or any parent of it, is on the list. */
    fun isBlocked(host: String): Boolean {
        if (host.isEmpty() || domains.isEmpty()) return false
        val clean = host.lowercase().substringBefore(':').removePrefix("www.")
        if (clean.isEmpty()) return false
        if (contains(clean)) return true
        var index = clean.indexOf('.')
        while (index > 0) {
            if (contains(clean.substring(index + 1))) return true
            index = clean.indexOf('.', index + 1)
        }
        return false
    }

    /**
     * True when the whole request should be dropped: a listed host, or a URL whose path is one
     * of the ad-serving shapes the lists do not catch by host alone. Deliberately narrow -
     * a false positive here breaks a page someone is trying to use.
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
        return AD_PATH_MARKERS.any { path.contains(it) }
    }

    private fun contains(domain: String): Boolean {
        val target = hash(domain)
        var low = 0
        var high = domains.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val value = domains[mid]
            when {
                value < target -> low = mid + 1
                value > target -> high = mid - 1
                else -> return true
            }
        }
        return false
    }

    companion object {
        const val ASSET = "blocklist.txt"

        /** Path shapes that only ever serve ads, whatever host they sit on. */
        private val AD_PATH_MARKERS = listOf(
            "/prebid", "/gpt.js", "/adsbygoogle", "/pagead/", "/adserver", "/adframe",
            "/popunder", "/vast.xml", "/ad_banner", "/ads/", "/advertise/",
        )

        /** FNV-1a, 64-bit: stable across runs, cheap, and good enough for a blocklist. */
        fun hash(domain: String): Long {
            var value = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
            for (char in domain) {
                value = value xor char.code.toLong()
                value *= 0x100000001b3L
            }
            return value
        }

        private fun load(context: Context): LongArray = runCatching {
            context.assets.open(ASSET).bufferedReader().useLines { lines -> parse(lines) }
        }.getOrDefault(LongArray(0))

        /** A blocker over a list of domains, for tests and for a list built at runtime. */
        fun of(lines: Sequence<String>): AdBlock = AdBlock(parse(lines))

        /** Turns the asset's lines into the sorted hash array the lookups use. */
        fun parse(lines: Sequence<String>): LongArray {
            val hashes = ArrayList<Long>(90_000)
            for (line in lines) {
                val entry = line.trim().lowercase()
                if (entry.isEmpty() || entry.startsWith("#") || !entry.contains('.')) continue
                hashes.add(hash(entry))
            }
            val array = hashes.toLongArray()
            array.sort()
            return array
        }
    }
}
