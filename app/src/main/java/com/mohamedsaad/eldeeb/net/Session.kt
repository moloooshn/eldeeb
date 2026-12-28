package com.mohamedsaad.eldeeb.net

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import java.io.File

/**
 * One identity for every component that fetches a URL: the WebView, the extractor and aria2.
 *
 * Without this the page fetches as a mobile browser, yt-dlp announces itself as desktop yt-dlp
 * and aria2 as aria2/x.y, each with its own empty cookie jar - which is how a URL that plays
 * perfectly in the page fails the moment we try to download it.
 */
object Session {

    private const val FALLBACK_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0.0.0 Mobile Safari/537.36"

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0.0.0 Safari/537.36"

    @Volatile private var mobileAgent: String = ""
    @Volatile private var desktop: Boolean = false
    @Volatile private var page: String = ""

    /** Called once the WebView exists: its user agent is the one everything else must use. */
    fun adopt(webView: WebView) {
        mobileAgent = webView.settings.userAgentString.orEmpty()
    }

    fun setDesktop(on: Boolean) {
        desktop = on
    }

    fun userAgent(): String = when {
        desktop -> DESKTOP_UA
        mobileAgent.isNotBlank() -> mobileAgent
        else -> FALLBACK_UA
    }

    /** The title of the page he is on: a download's name comes from here, not from the URL. */
    @Volatile private var pageTitle: String = ""

    fun setPageTitle(title: String) {
        pageTitle = title.trim()
    }

    fun pageTitle(): String = pageTitle

    fun setPage(url: String) {
        page = url
    }

    fun pageUrl(): String = page

    fun cookiesFor(url: String): String =
        runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()

    /**
     * The headers a file request must carry so it looks like the page that produced it. The
     * page's own cookies and its Referer are only sent when the file sits on the same site as
     * the page; the CDN case still works because a CDN shares the site's domain.
     */
    fun headersFor(url: String): Map<String, String> {
        if (url.isBlank() || !url.startsWith("http", ignoreCase = true)) return emptyMap()
        val headers = LinkedHashMap<String, String>()
        headers["User-Agent"] = userAgent()
        // No Cookie header here on purpose: aria2 applies its header set to redirects as well,
        // so one cookie header would hand one site's session to the next host in the chain.
        // Cookies travel in the per-host jar instead (cookieJarFor).
        val pageUrl = page
        if (pageUrl.isNotBlank() && sameSite(hostOf(pageUrl), hostOf(url))) {
            headers["Referer"] = pageUrl
        }
        return headers
    }

    /**
     * The Cookie header for one download: the file host's own cookies, plus the page's cookies
     * when the file sits on the same site as the page, deduplicated.
     *
     * aria2 reads load-cookies only at startup and silently ignores it in a per-download option
     * map, so the cookies have to travel as a header. This one belongs to a single job: it is
     * sent on that job's requests and carries only the hosts that job touches.
     */
    fun cookieHeaderFor(url: String): String? {
        if (url.isBlank()) return null
        val parts = LinkedHashSet<String>()
        fun add(header: String) {
            header.split(';').forEach { part ->
                if (part.substringBefore('=', "").trim().isNotBlank()) parts += part.trim()
            }
        }
        val own = cookiesFor(url)
        if (own.isNotBlank()) add(own)
        val pageUrl = page
        if (pageUrl.isNotBlank() && sameSite(hostOf(pageUrl), hostOf(url))) {
            val pageCookies = cookiesFor(pageUrl)
            if (pageCookies.isNotBlank()) add(pageCookies)
        }
        return if (parts.isEmpty()) null else parts.joinToString("; ")
    }

    /**
     * A Netscape cookie jar for a set of URLs, so the downloader carries each site's cookies
     * to that site only. aria2 reads it with load-cookies and matches by domain; the page's
     * cookies are included only when the file sits on the same site as the page.
     */
    fun cookieJarFor(urls: List<String>, target: File): Boolean {
        val hosts = LinkedHashSet<String>()
        val pageHost = hostOf(page)
        urls.forEach { url ->
            val host = hostOf(url)
            if (host.isNotBlank()) hosts += host
            if (pageHost.isNotBlank() && sameSite(host, pageHost)) hosts += pageHost
        }
        if (hosts.isEmpty()) return false
        val lines = mutableListOf("# Netscape HTTP Cookie File")
        val written = HashSet<String>()
        var wrote = false
        hosts.forEach { host ->
            val header = cookiesFor("https://$host/")
            if (header.isBlank()) return@forEach
            // A cookie the page set is a domain cookie in the browser: it is offered to every
            // host on the same site. Writing only the exact host is what sent aria2 to GoFile's
            // CDN with no session, so both entries are written - the exact host, and the site
            // with includeSubdomains set. Secure is TRUE because these were read over https and
            // an http redirect must never carry them in clear.
            val domains = listOf(host to "FALSE", "." + siteOf(host) to "TRUE")
            header.split(';').forEach { part ->
                val name = part.substringBefore('=', "").trim()
                val value = part.substringAfter('=', "").trim()
                if (name.isBlank()) return@forEach
                domains.forEach { (domain, includeSubdomains) ->
                    val line = listOf(domain, includeSubdomains, "/", "TRUE", "0", name, value)
                        .joinToString("\t")
                    if (written.add(line)) {
                        lines += line
                        wrote = true
                    }
                }
            }
        }
        if (!wrote) return false
        return runCatching {
            // The trailing newline is not cosmetic: without it the last entry is dropped by the
            // cookie parsers, which is how the only entry in build 21's jar went missing.
            target.writeText(lines.joinToString("\n") + "\n")
            true
        }.getOrDefault(false)
    }

    private fun hostOf(url: String): String =
        runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")

    private fun sameSite(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        return siteOf(a) == siteOf(b)
    }

    /** Two labels, not a real public-suffix list: enough to pair a site with its own CDN. */
    private fun siteOf(host: String): String {
        val parts = host.split('.')
        return if (parts.size <= 2) host else parts.takeLast(2).joinToString(".")
    }
}

/**
 * Stream manifests are playlists, not files. aria2 would save a few kilobytes of text and
 * report a successful download, so every path into the queue refuses them by name.
 */
object Streams {
    private val EXTENSIONS = listOf("m3u8", "mpd")

    fun isManifest(url: String): Boolean {
        if (url.isBlank()) return false
        val path = runCatching { Uri.parse(url).path }.getOrNull().orEmpty().lowercase()
        return EXTENSIONS.any { path.endsWith(".$it") }
    }

    /** An HLS playlist: the app can build the file itself, so this one is not refused. */
    fun isHls(url: String): Boolean {
        if (url.isBlank()) return false
        val path = runCatching { Uri.parse(url).path }.getOrNull().orEmpty().lowercase()
        return path.endsWith(".m3u8")
    }

    fun refusal(url: String): String {
        val lower = url.lowercase()
        val ext = EXTENSIONS.firstOrNull { lower.contains(".$it") } ?: "m3u8"
        return Strings.get(R.string.err_stream_file)
    }
}
