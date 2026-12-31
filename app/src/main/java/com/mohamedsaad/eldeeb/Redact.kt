package com.mohamedsaad.eldeeb

/**
 * Takes the file name and the link out of anything that gets written down.
 *
 * Mo, before a single log leaves the phone: «بلاش اسم الملف والرابط عشان الخصوصية». A download
 * log is a list of what he watched and where from, and the app now writes a log by itself - the
 * crash trace, the engine's own lines, the previous runs Android remembers. All of it has to be
 * safe to hand over before it is written, not cleaned up on the way out, so that no path through
 * the app can leak a name.
 *
 * What goes: every link becomes «رابط», and the name of every downloaded file becomes «ملف»,
 * extension and all. What stays: the directories the file sits in, the version, the class and
 * method names, and the app's own source positions in a stack trace - `DownloadEngine.kt:403`
 * names the app, not him.
 *
 * The extension list is what keeps this from eating the rest of a log: `java.lang`, `com.example`
 * and `0.18.12` are not files, and a rule that guessed from the dot alone would turn a stack
 * trace into noise.
 *
 * Pure, no Android, and tested: a line with an Arabic name and a tiktokcdn link has to come out
 * as «ملف» and «رابط».
 */
object Redact {

    const val FILE = "ملف"
    const val LINK = "رابط"

    /** Extensions a download actually carries. Anything else is left alone. */
    private val EXTENSIONS = listOf(
        "mp4", "m4a", "mp3", "aac", "opus", "ogg", "wav", "flac", "m4v", "mkv", "webm", "mov",
        "avi", "flv", "3gp", "ts", "m3u8", "mpd", "srt", "vtt", "ass", "sub",
        "apk", "zip", "rar", "7z", "tar", "gz", "pdf", "txt", "json", "html", "part", "aria2",
        "tmp", "jpg", "jpeg", "png", "gif", "webp", "heic", "bmp",
    )

    private val extPattern = EXTENSIONS.joinToString("|") { Regex.escape(it) }

    /** A source position inside a stack trace, which is the app talking about itself. */
    private val frame = Regex("""[\w$]+\.(?:kt|java)(?::\d+)?""")

    /**
     * The app's own files. These are not his downloads and their names say nothing about him,
     * and the log needs them: a session that serialised to «ملف» reads as if two sessions shared
     * one file, which is exactly the question it raised.
     */
    private val ownFiles = Regex(
        """(?:aria2-session\.txt|aria2\.session|aria2\.log|active-downloads\.json|download-history\.json|cacert\.pem|crash-log\.txt|app-release\.apk|app-debug\.apk)""",
        RegexOption.IGNORE_CASE,
    )

    /** Any scheme://rest, plus the magnet form, which carries no slashes. */
    private val url = Regex("""[A-Za-z][A-Za-z0-9+.\-]*://[^\s"'<>()\[\]\\]+|magnet:\?[^\s"']+""")

    /**
     * A name inside the app's own download folder, with any extension: the folder says it is a
     * download, so there is nothing to be clever about.
     */
    private val inDownloads = Regex("""(/(?:downloads|Download)/)([^\n]*?\.[A-Za-z0-9]{1,5})(?![A-Za-z0-9])""")

    /** A name in that folder that carries no extension at all. */
    private val inDownloadsNoExt = Regex("""(/(?:downloads|Download)/)[^\s/]+""")

    /**
     * A file name anywhere else: letters, digits, spaces, brackets and dashes, then a dot and an
     * extension a download really has.
     */
    private val fileName = Regex(
        """[\p{L}\p{N}][\p{L}\p{N}\s_\-()\[\]]{0,60}?\.(?:$extPattern)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE,
    )

    fun text(input: String): String {
        if (input.isEmpty()) return input
        // The app's own source positions are held aside first: they carry .kt and .java, which
        // look exactly like a file name, and they are the part that makes a trace readable.
        val held = ArrayList<String>()
        var out = frame.replace(input) { match ->
            held += match.value
            "\u0001" + (held.size - 1) + "\u0001"
        }
        out = ownFiles.replace(out) { match ->
            held += match.value
            "\u0001" + (held.size - 1) + "\u0001"
        }
        out = url.replace(out, LINK)
        out = inDownloads.replace(out) { match -> match.groupValues[1] + FILE }
        out = inDownloadsNoExt.replace(out) { match -> match.groupValues[1] + FILE }
        out = fileName.replace(out, FILE)
        // Put the source positions back, exactly as they were.
        return Regex("\u0001(\\d+)\u0001").replace(out) { match ->
            held.getOrNull(match.groupValues[1].toIntOrNull() ?: -1) ?: match.value
        }
    }
}
