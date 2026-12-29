package com.mohamedsaad.eldeeb.media

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * TikTok's own page, read the way a phone reads it.
 *
 * The extractor in this app could not get a usable answer out of TikTok; the page itself does
 * not need one. A mobile user agent and a cookie jar get the HTML, and the HTML carries the
 * clean video URL and the sound's URL in plain fields. Both are ordinary files: the sound comes
 * back as an m4a in an mp4 container, so an audio-only download needs no transcoder at all.
 *
 * Both URLs expire, so this is resolve-then-download in one flow and nothing is cached.
 */
object TikTok {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; SM-G991B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    data class Page(
        val title: String?,
        val videoUrl: String,
        val audioUrl: String?,
    )

    fun isTikTok(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
        return host == "tiktok.com" || host.endsWith(".tiktok.com")
    }

    /**
     * A photo post carries a gallery in the page instead of a playable file. Reading the
     * markup tells the two apart, which is what lets the app say why it cannot download
     * instead of answering with the extractor's "Unsupported URL".
     */
    fun looksLikePhotoPost(html: String): Boolean =
        html.contains("\"imagePost\"") || html.contains("/photo/")

    /**
     * Whether this page is a photo post, decided by what is missing rather than by what is
     * there.
     *
     * Mo: «بحمل فيديو من تيك توك حمل صورة بس وظاهر تحميل صورة بدل فيديو». A video post's page
     * carries its cover image, and TikTok serves that cover under the same photomode template
     * the gallery uses - so "the page has an image URL" is true for a video too. What a photo
     * post does not have is a playable stream, and that is the question worth asking.
     */
    fun isPhotoPost(html: String): Boolean = parse(html) == null && parsePhoto(html) != null

    /** A photo post: the images in order, and the sound that plays over them. */
    data class Photo(val title: String?, val images: List<String>, val audioUrl: String?) 

    /**
     * Reads the gallery a photo post carries in its own JSON.
     *
     * TikTok signs every image URL and lists them under imagePost.images[].imageURL.urlList;
     * the first URL of each list is the full-size image. The same image repeats under several
     * templates, so the address up to "~tplv" is what tells two images apart.
     */
    fun parsePhoto(html: String): Photo? {
        val images = LinkedHashSet<String>()
        // Every imagePost on the page: a carousel can carry more than one, and the old code
        // stopped at the first marker it met, which is how a fifteen-image post downloaded as
        // one picture.
        var from = 0
        while (true) {
            val at = html.indexOf("\"imagePost\"", from)
            if (at < 0) break
            collectImages(html, at, images)
            from = at + 11
        }
        // The images themselves are the safe fallback: whatever the surrounding JSON looks
        // like, a photo post's pictures are served under a photomode template.
        collectPhotomodeUrls(html, images)
        if (images.isEmpty()) return null
        val musicAt = html.indexOf("\"music\":{")
        val audio = if (musicAt >= 0) fieldAfter(html, musicAt, "playUrl")?.takeIf { it.startsWith("http") } else null
        return Photo(
            title = fieldAfter(html, html.indexOf("\"desc\""), "desc"),
            images = images.toList(),
            audioUrl = audio,
        )
    }

    /** Walks the images array by its brackets, so a neighbour's braces cannot cut it short. */
    private fun collectImages(html: String, from: Int, into: MutableSet<String>) {
        val key = "\"images\":["
        val at = html.indexOf(key, from)
        if (at < 0) return
        val open = at + key.length - 1
        var depth = 0
        var i = open
        var inString = false
        var escaped = false
        while (i < html.length) {
            val c = html[i]
            when {
                escaped -> escaped = false
                c == '\\' && inString -> escaped = true
                c == '"' -> inString = !inString
                !inString && c == '[' -> depth++
                !inString && c == ']' -> {
                    depth--
                    if (depth == 0) break
                }
            }
            i++
        }
        val block = html.substring(open, minOf(i + 1, html.length))
        var cursor = 0
        while (true) {
            val listAt = block.indexOf("\"urlList\":[\"", cursor)
            if (listAt < 0) break
            val start = listAt + "\"urlList\":[\"".length
            val close = block.indexOf('"', start)
            if (close <= start) break
            addImage(unescape(block.substring(start, close)), into)
            cursor = close
        }
    }

    /** Any photomode image URL on the page is one of the post's pictures. */
    private fun collectPhotomodeUrls(html: String, into: MutableSet<String>) {
        var cursor = 0
        while (true) {
            val at = html.indexOf("~tplv-photomode", cursor)
            if (at < 0) break
            val open = html.lastIndexOf('"', at)
            val close = html.indexOf('"', at)
            if (open >= 0 && close > open) {
                addImage(unescape(html.substring(open + 1, close)), into)
            }
            cursor = at + 1
        }
    }

    private fun addImage(url: String, into: MutableSet<String>) {
        if (!url.startsWith("http")) return
        // The same picture is served from several mirror hosts with the same file id, so the
        // id is what tells two pictures apart - not the address.
        val key = url.substringAfterLast('/').substringBefore("~tplv")
        if (key.isBlank()) return
        if (into.any { it.substringAfterLast('/').substringBefore("~tplv") == key }) return
        into.add(url)
    }

    /** Pure: everything the person needs is in the HTML, so this is testable without a network. */
    fun parse(html: String): Page? {
        val video = fieldAfter(html, html.indexOf("\"playAddr\""), "playAddr")
            ?.takeIf { it.startsWith("http") } ?: return null
        val musicAt = html.indexOf("\"music\":{")
        val audio = if (musicAt >= 0) fieldAfter(html, musicAt, "playUrl")?.takeIf { it.startsWith("http") } else null
        val desc = fieldAfter(html, html.indexOf("\"desc\""), "desc")
        // A post with no caption still has an author, and the author's name is a name he
        // recognises in his files; the media kind is not.
        val author = fieldAfter(html, html.indexOf("\"author\":{"), "uniqueId")
        return Page(title = desc ?: author, videoUrl = video, audioUrl = audio)
    }

    private fun fieldAfter(html: String, from: Int, name: String): String? {
        if (from < 0) return null
        val key = "\"" + name + "\":\""
        val start = html.indexOf(key, from)
        if (start < 0) return null
        val valueStart = start + key.length
        val end = html.indexOf('"', valueStart)
        if (end <= valueStart) return null
        return unescape(html.substring(valueStart, end)).takeIf { it.isNotBlank() }
    }

    /** The page escapes slashes as \u002F (sometimes \/); nothing else needs touching. */
    fun unescape(value: String): String = value
        .replace("\\u002F", "/")
        .replace("\\u002f", "/")
        .replace("\\/", "/")
        .replace("\\u0026", "&")
        .replace("\\u003D", "=")
        .replace("\\u003d", "=")

    /**
     * Fetches the page as a phone would; returns the page and the cookies it collected.
     *
     * A short link (vm.tiktok.com, vt.tiktok.com) or a link opened cold answers with a redirect,
     * and without a cookie from the site first that redirect lands on the home page, which has no
     * post in it. A video link arrives exactly the way a photo post does, so it gets the same
     * steps the photo path already had: visit the site once for a cookie, follow the link, and if
     * what came back still has no post, fetch the address the redirect pointed at, then the same
     * address again as a desktop browser. Only the last resort costs an extra request.
     */
    fun fetch(url: String): Pair<Page, String>? {
        val first = fetchPage(url) ?: return null
        parse(first.html)?.let { return it to first.jar }

        runCatching { fetchPage("https://www.tiktok.com/") }
        val second = fetchPage(url) ?: return null
        parse(second.html)?.let { return it to second.jar }

        val landing = second.landed
        if (!landing.isNullOrBlank() && landing != url) {
            val third = fetchPage(landing) ?: return null
            parse(third.html)?.let { return it to third.jar }
        }
        val desktop = fetchPage(if (landing.isNullOrBlank()) url else landing, DESKTOP_UA) ?: return null
        parse(desktop.html)?.let { return it to desktop.jar }
        return null
    }

    /** The HTML alone, for telling a photo post from a video before giving up on it. */
    fun html(url: String): String? = fetchHtml(url)?.first


    /**
     * The page of a photo post, with the two things TikTok does to a link that arrives cold.
     *
     * A short link (vt.tiktok.com) answers with a redirect, and without a cookie from the
     * site first that redirect lands on the home page - which carries no post at all. So the
     * home page is visited once to collect a cookie, the link is followed, and if what came
     * back still has no post, the address the redirect pointed at is fetched directly.
     */
    fun photoPage(url: String): String? {
        runCatching { fetchPage("https://www.tiktok.com/") }
        val first = fetchPage(url)
        val body = first?.html
        if (body != null && body.contains("\"imagePost\"")) return body
        val landing = first?.landed
        val target = if (!landing.isNullOrBlank() && landing.contains("/photo/")) landing else url
        if (target != url) {
            val second = fetchPage(target)?.html
            if (second != null && second.contains("\"imagePost\"")) return second
        }
        // Last try with a desktop user agent: some phones are served a shell page with no
        // post in it, and the same address answers the full page to a browser.
        val desktop = fetchPage(target, DESKTOP_UA)?.html
        if (desktop != null && desktop.contains("\"imagePost\"")) return desktop
        return body
    }

    /** A fetched page, the cookies it left behind, and where the redirects landed. */
    data class Fetched(val html: String, val jar: String, val landed: String)

    private fun fetchPage(url: String, userAgent: String = MOBILE_UA): Fetched? {
        val (html, jar) = fetchHtml(url, userAgent) ?: return null
        return Fetched(html, jar, lastLanded)
    }

    /** Where the last fetchHtml ended up, so a redirect can be followed by hand if needed. */
    @Volatile
    private var lastLanded: String = ""

    private fun fetchHtml(url: String, userAgent: String = MOBILE_UA): Pair<String, String>? {
        val cookies = LinkedHashMap<String, String>()
        var current = url
        var body: String? = null
        for (hop in 0 until 5) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                if (cookies.isNotEmpty()) {
                    setRequestProperty("Cookie", cookies.entries.joinToString("; ") { it.key + "=" + it.value })
                }
            }
            val code = conn.responseCode
            conn.headerFields["Set-Cookie"].orEmpty().forEach { raw ->
                val pair = raw.substringBefore(';')
                val name = pair.substringBefore('=', "").trim()
                if (name.isNotEmpty()) cookies[name] = pair.substringAfter('=', "").trim()
            }
            if (code in 300..399) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (next.isNullOrBlank()) return null
                current = if (next.startsWith("http")) next else URI(current).resolve(next).toString()
                continue
            }
            body = runCatching { conn.inputStream.bufferedReader().readText() }.getOrNull()
            conn.disconnect()
            break
        }
        val html = body ?: return null
        lastLanded = current
        val jar = cookies.entries.joinToString("; ") { it.key + "=" + it.value }
        return html to jar
    }

    /** What the CDN says about a candidate URL before anything is offered to a person. */
    data class Probe(
        val status: Int,
        val contentType: String,
        val sizeBytes: Long,
        /** What the first bytes actually are: "mp3", "mp4", or null when they say nothing. */
        val container: String? = null,
    ) {
        /** True only for a successful answer that is actually a media file. */
        val isMedia: Boolean
            get() = status in 200..299 && (
                contentType.startsWith("video/") ||
                    contentType.startsWith("audio/") ||
                    contentType == "application/octet-stream"
                )
        val isPage: Boolean
            get() = contentType.startsWith("text/html") || contentType.startsWith("text/plain")
    }

    /**
     * Asks the URL what it is, with the same cookies, referer, user agent and one-byte range the
     * download will use. A TikTok media URL answers 200/206 with a video or audio type; a link
     * that answers with the site's page, or refuses outright, must never become an option that
     * promises a file it cannot deliver.
     */
    fun probe(url: String, cookieHeader: String?): Probe? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("Range", "bytes=0-0")
            setRequestProperty("User-Agent", MOBILE_UA)
            setRequestProperty("Referer", "https://www.tiktok.com/")
            if (!cookieHeader.isNullOrBlank()) setRequestProperty("Cookie", cookieHeader)
        }
        val status = conn.responseCode
        val type = (conn.contentType ?: "").lowercase().substringBefore(';')
        val range = conn.getHeaderField("Content-Range").orEmpty()
        val total = range.substringAfterLast('/', "").trim().toLongOrNull() ?: conn.contentLengthLong
        // The header and the bytes disagree often enough to matter: TikTok serves the sound as
        // "video/mp4" while the file itself starts with an ID3 tag, which is an mp3. The name
        // has to follow the bytes.
        val head = ByteArray(12)
        val read = runCatching {
            conn.inputStream.use { stream ->
                var got = 0
                while (got < head.size) {
                    val n = stream.read(head, got, head.size - got)
                    if (n <= 0) break
                    got += n
                }
                got
            }
        }.getOrDefault(0)
        conn.disconnect()
        val container = when {
            read >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() &&
                head[2] == '3'.code.toByte() -> "mp3"
            read >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> "mp4"
            else -> null
        }
        Probe(status, type, if (total > 0) total else -1L, container)
    }.getOrNull()

    /** Content-Length for a URL that needs the page's cookies and referer to answer. */
    fun sizeOf(url: String, cookieHeader: String?): Long = probe(url, cookieHeader)?.sizeBytes ?: -1L
}
