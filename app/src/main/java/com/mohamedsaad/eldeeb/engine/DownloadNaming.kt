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
        // Android's own package type: a GitHub release link is the commonest way he gets one.
        mime.contains("android.package-archive") -> ".apk"
        mime.contains("mp4") -> ".mp4"
        mime.contains("webm") -> ".webm"
        mime.contains("matroska") -> ".mkv"
        mime.contains("x-msvideo") -> ".avi"
        mime.contains("quicktime") -> ".mov"
        mime.contains("mpeg") && mime.contains("audio") -> ".mp3"
        mime.contains("mpeg") -> ".mp3"
        mime.contains("audio") -> ".m4a"
        mime.contains("ogg") -> ".ogg"
        mime.contains("wav") -> ".wav"
        mime.contains("jpeg") -> ".jpg"
        mime.contains("png") -> ".png"
        mime.contains("webp") -> ".webp"
        mime.contains("gif") -> ".gif"
        mime.contains("heic") -> ".heic"
        mime.contains("pdf") -> ".pdf"
        mime.contains("zip") -> ".zip"
        mime.contains("json") -> ".json"
        mime.contains("text/plain") -> ".txt"
        else -> ""
    }

    /** Whether the link's last segment is a name at all, or a bare id the server made up. */
    fun looksNamed(url: String): Boolean {
        val last = url.substringBefore('?').substringAfterLast('/')
        return last.contains('.') && !last.startsWith("index")
    }

    /** The mime type inside a googlevideo link, written as mime=video%2Fmp4. */
    fun mimeFromUrl(url: String): String? {
        val raw = url.substringAfter("mime=", "").substringBefore('&')
        if (raw.isBlank()) return null
        return runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrNull()
    }

    fun nameFor(
        url: String,
        given: String?,
        pageTitle: String? = Session.pageTitle(),
        /** The response's own type, when something asked the server for it. */
        mime: String? = null,
    ): String {
        val givenName = given?.takeIf { it.isNotBlank() }?.let { sanitize(it) }
        val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
        val ext = extensionFor(mime ?: mimeFromUrl(url))
        // The server's own file name wins, extension and all.
        if (givenName != null && givenName.contains('.')) return givenName
        val lastSegment = url.substringBefore('?').substringAfterLast('/')
        if (looksNamed(url) && namelessHosts.none { host.endsWith(it) }) return sanitize(lastSegment)
        // A release link's last segment is a UUID, so the host was used as the name and the file
        // reached the phone with no extension at all: Android then refused to install the APK.
        // The response's type decides the extension when the link itself carries none.
        val title = givenName ?: pageTitle?.takeIf { it.isNotBlank() } ?: host.ifBlank { "فيديو" }
        val base = sanitize(title)
        if (ext.isNotBlank() && !base.endsWith(ext)) return base + ext
        return base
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
