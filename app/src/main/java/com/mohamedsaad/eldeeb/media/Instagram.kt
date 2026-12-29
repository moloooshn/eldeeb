package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Instagram, read the way a link preview reads it.
 *
 * Without a session, Instagram does not serve a post's media list: the page a plain client gets
 * is a React shell, the embed is the same shell, and the carousel's other images and the video
 * only exist in what the page's own JavaScript fetches with a logged-in session. What it does
 * serve is one thing honestly: the post's own cover, as an `og:image` meta tag, plus the caption
 * in `og:title`. That is one real picture from the post, not a placeholder - and the sheet says
 * so in the same breath, so nobody expects a carousel.
 *
 * A reel gets the same treatment: its poster frame. The video itself is behind the session, and
 * pretending otherwise is how a downloader ends up saving a JPEG called .mp4.
 */
object Instagram {

    /**
     * The user agent a link preview uses. Instagram answers it with the meta tags and, unlike a
     * desktop browser string, with no attempt at the app shell at all.
     */
    const val CRAWLER_UA = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

    /** What the public page gave up: the cover image, and the caption when it is there. */
    data class Post(val imageUrl: String, val title: String?)

    fun isInstagram(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
        if (host != "instagram.com" && !host.endsWith(".instagram.com")) return false
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        return path.startsWith("/p/") || path.startsWith("/reel/") || path.startsWith("/reels/") ||
            path.startsWith("/tv/")
    }

    /**
     * The one image and the caption out of a post's page.
     *
     * `og:image` is written with HTML entities in the caption and `&amp;` inside the URL, so both
     * are decoded here; an image URL that does not survive that is not offered.
     */
    fun parse(html: String): Post? {
        val image = meta(html, "og:image")?.let(::decodeEntities)?.takeIf { it.startsWith("http") }
            ?: return null
        return Post(imageUrl = image, title = meta(html, "og:title")?.let(::decodeEntities)?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** Fetches the post page and parses it. Null means the page gave up nothing usable. */
    fun fetch(url: String): Post? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", CRAWLER_UA)
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        try {
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parse(body)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    /** The `content` of a `<meta property="..." content="...">`, in either attribute order. */
    private fun meta(html: String, property: String): String? {
        val key = Regex.escape(property)
        val forward = Regex("<meta[^>]*property=[\"']$key[\"'][^>]*content=[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
        val backward = Regex("<meta[^>]*content=[\"']([^\"']*)[\"'][^>]*property=[\"']$key[\"']", RegexOption.IGNORE_CASE)
        return forward.find(html)?.groupValues?.get(1)
            ?: backward.find(html)?.groupValues?.get(1)
    }

    /** The five entities Instagram actually writes, and the numeric form of each. */
    internal fun decodeEntities(text: String): String = text
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
}
