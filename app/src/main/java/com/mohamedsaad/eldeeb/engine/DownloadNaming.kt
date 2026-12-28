package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.net.Session

/**
 * The name a download is saved under.
 *
 * A URL's last segment is only a name when it looks like one. A googlevideo link ends in
 * "videoplayback" or "index-v1-a1", and a name taken from it tells him nothing about what he
 * downloaded. When the link has no name of its own the page title is used, and the extension
 * comes from the response's own mime type.
 */
object DownloadNaming {

    /** Hosts whose links carry no file name at all. */
    private val namelessHosts = listOf("googlevideo.com", "googleusercontent.com")

    fun extensionFor(mime: String?): String = when {
        mime == null -> ""
        mime.contains("mp4") -> ".mp4"
        mime.contains("webm") -> ".webm"
        mime.contains("mpeg") -> ".mp3"
        mime.contains("audio") -> ".m4a"
        mime.contains("jpeg") -> ".jpg"
        mime.contains("png") -> ".png"
        else -> ""
    }

    /** The mime type inside a googlevideo link, written as mime=video%2Fmp4. */
    fun mimeFromUrl(url: String): String? {
        val raw = url.substringAfter("mime=", "").substringBefore('&')
        if (raw.isBlank()) return null
        return runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrNull()
    }

    fun nameFor(url: String, given: String?, pageTitle: String? = Session.pageTitle()): String {
        given?.takeIf { it.isNotBlank() }?.let { return sanitize(it) }
        val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
        val lastSegment = url.substringBefore('?').substringAfterLast('/')
        val looksNamed = lastSegment.contains('.') && !lastSegment.startsWith("index")
        val ext = extensionFor(mimeFromUrl(url))
        if (looksNamed && namelessHosts.none { host.endsWith(it) }) return sanitize(lastSegment)
        val title = pageTitle?.takeIf { it.isNotBlank() } ?: host.ifBlank { "فيديو" }
        val base = sanitize(title)
        return if (ext.isNotBlank() && !base.endsWith(ext)) base + ext else base
    }

    /** No slashes, no control characters, and short enough for a file system. */
    fun sanitize(name: String): String = name
        .replace('/', '_')
        .replace('\\', '_')
        .replace("\n", " ")
        .replace(Regex("[\u0000-\u001f]"), "")
        .trim()
        .take(120)
        .ifBlank { "فيديو" }
}
