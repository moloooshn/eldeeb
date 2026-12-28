package com.mohamedsaad.eldeeb.net

/**
 * What الديب is willing to download: media, archives and apps. Nothing else.
 *
 * The rule comes from Mo, in his words: the app should download sound, pictures, video and
 * music - not page links, documents or the odds and ends a page throws at a download button.
 * ZIP and APK are in on his say-so.
 *
 * The type is established twice on purpose: from the URL's own extension, and from the
 * server's Content-Type. A media URL with no extension still passes because the server says
 * what it is; a page named `movie.mp4` is caught by the same check the other way round.
 */
object MediaTypes {

    /** The allow list, by extension. Everything not here is refused. */
    val ALLOWED_EXTENSIONS = setOf(
        // audio and music
        "mp3", "m4a", "aac", "opus", "ogg", "wav", "flac", "m4b", "amr", "wma",
        // pictures
        "jpg", "jpeg", "png", "webp", "gif", "avif", "bmp", "heic", "heif", "tiff",
        // video
        "mp4", "mkv", "webm", "mov", "ts", "m3u8", "avi", "flv", "3gp", "m4v", "mpg", "mpeg", "wmv",
        // archives and apps, allowed by his instruction
        "zip", "apk",
    )

    /** Torrent files are the app's own feature and are not a "link" in his sense. */
    private val TORRENT = setOf("torrent")

    /** Content types that settle the question when the URL has no extension. */
    fun contentTypeAllows(type: String?): Boolean? {
        val clean = type?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (clean.isEmpty()) return null
        return when {
            clean.startsWith("audio/") || clean.startsWith("video/") || clean.startsWith("image/") -> true
            clean == "application/zip" || clean == "application/x-zip-compressed" -> true
            clean == "application/vnd.android.package-archive" -> true
            clean == "application/vnd.apple.mpegurl" || clean == "application/x-mpegurl" -> true
            clean.startsWith("text/") -> false
            clean == "application/pdf" || clean == "application/json" || clean == "application/xml" -> false
            clean.startsWith("application/vnd.openxmlformats") || clean.startsWith("application/msword") -> false
            clean == "application/octet-stream" -> null // ambiguous: the extension has to decide
            else -> null
        }
    }

    fun extensionOf(url: String): String {
        val path = runCatching { java.net.URI(url).path.orEmpty() }.getOrDefault(url)
        val last = path.substringAfterLast('/')
        val ext = last.substringAfterLast('.', "")
        return ext.lowercase().takeIf { it.length in 1..6 && it.all { c -> c.isLetterOrDigit() } }.orEmpty()
    }

    /**
     * True only when the file is media, an archive or an app. `contentType` is the server's
     * answer when one is already in hand; when it is null the extension alone decides, and an
     * extension we do not know is a refusal rather than a guess.
     */
    fun isAllowed(url: String, contentType: String? = null): Boolean {
        if (url.isBlank()) return false
        if (url.startsWith("magnet:", ignoreCase = true)) return true
        val ext = extensionOf(url)
        // The server's own answer wins when there is one: it is what actually arrives. A page
        // named "movie.mp4" answers text/html and is refused; a video with no extension
        // answers video/mp4 and is kept.
        return when (contentTypeAllows(contentType)) {
            true -> true
            false -> false
            null -> ext in ALLOWED_EXTENSIONS || ext in TORRENT
        }
    }

    /** True when this is one of the types the app will not download, for the message. */
    fun looksLikeDocument(url: String): Boolean = extensionOf(url) in setOf(
        "pdf", "html", "htm", "php", "asp", "aspx", "json", "xml", "txt", "doc", "docx",
        "xls", "xlsx", "ppt", "pptx", "rar", "7z", "iso", "exe", "msi", "dmg",
    )
}
