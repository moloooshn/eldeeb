package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Facebook's share links.
 *
 * A link he copies from the app is a short one (fb.watch, /share/v/, /share/r/): it answers
 * with a redirect to the real video page. Handed to the extractor as it is, it has no video on
 * it, and the person is told the link is unsupported. Following the hops first is the whole
 * fix; nothing here downloads anything.
 */
object Facebook {

    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; SM-G991B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    fun isFacebook(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
        return host == "facebook.com" || host.endsWith(".facebook.com") ||
            host == "fb.watch" || host.endsWith(".fb.watch") ||
            host == "fb.me" || host.endsWith(".fb.me")
    }

    /** True for the short links that only exist to be redirected. */
    fun isShareLink(url: String): Boolean {
        if (!isFacebook(url)) return false
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
        if (host == "fb.watch" || host.endsWith(".fb.watch") || host == "fb.me" || host.endsWith(".fb.me")) return true
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        return path.startsWith("/share/")
    }

    /** The address the share link points at, or null when it does not redirect anywhere useful. */
    fun unwrapShareLink(url: String): String? {
        if (!isShareLink(url)) return null
        return follow(url)
    }

    /**
     * The hops themselves, with no opinion about which site they belong to - so a test can
     * point them at a local server and prove a broken Location cannot throw.
     */
    internal fun follow(url: String, maxHops: Int = 6): String? {
        var current = url
        for (hop in 0 until maxHops) {
            // The whole hop is guarded: a server that drops the connection mid-headers, or a
            // Location that is not a URL, used to throw straight out of here and out of the
            // resolve that called it - which closed the app.
            val next = runCatching {
                val conn = URL(current).openConnection() as HttpURLConnection
                try {
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = 12_000
                    conn.readTimeout = 15_000
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("User-Agent", MOBILE_UA)
                    conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                    val code = conn.responseCode
                    val location = conn.getHeaderField("Location")
                    if (code in 300..399 && !location.isNullOrBlank()) {
                        val candidate = if (location.startsWith("http")) {
                            location
                        } else {
                            URI(current).resolve(location).toString()
                        }
                        // A Location header is not a promise that it is a URL. Parsing it here
                        // means a broken one is "no address", not a garbage value handed on.
                        URL(candidate)
                        candidate
                    } else {
                        null
                    }
                } finally {
                    runCatching { conn.disconnect() }
                }
            }.getOrNull()
            if (next == null) return if (current != url) current else null
            current = next
        }
        return if (current != url) current else null
    }

    /** What the app says when the page is a login wall rather than a video. */
    val LOGIN_WALL: String get() = Strings.get(R.string.err_facebook_login)
}
