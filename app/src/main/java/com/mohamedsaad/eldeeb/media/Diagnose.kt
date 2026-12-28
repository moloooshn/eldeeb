package com.mohamedsaad.eldeeb.media

import android.content.Context
import com.mohamedsaad.eldeeb.net.Session
import java.io.File

/**
 * What actually went wrong, kept instead of guessed at.
 *
 * The sheet has one Arabic sentence per kind of failure, and a sentence is not evidence: a dead
 * socket, a DNS failure, a TLS refusal and the extractor's own complaint all read the same to
 * him. So every failure also carries the exception class, its message and the attempt that
 * produced it - shown behind «التفاصيل», and appended to a small file in the cache.
 */
object Diagnose {

    private const val MAX_CHARS = 1200
    private const val MAX_FILE_BYTES = 32 * 1024
    private const val FILE_NAME = "diagnostics.txt"

    @Volatile
    var last: String? = null
        private set

    fun describe(error: Throwable?): String {
        if (error == null) return "no exception"
        val text = StringBuilder()
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 4) {
            if (depth > 0) text.append("\n  caused by ")
            text.append(current.javaClass.name)
            val message = current.message
            if (!message.isNullOrBlank()) text.append(": ").append(message)
            current = current.cause
            depth++
        }
        return text.toString().take(MAX_CHARS)
    }

    fun detail(url: String, extractor: String?, attempts: List<Pair<String, Throwable?>>): String {
        val text = StringBuilder()
        text.append("url: ").append(url).append('\n')
        text.append("yt-dlp: ").append(extractor?.takeIf { it.isNotBlank() } ?: "unknown").append('\n')
        text.append("user-agent: ").append(Session.userAgent()).append('\n')
        attempts.forEach { (label, error) ->
            text.append(label).append(": ").append(describe(error)).append('\n')
        }
        return text.toString().trim().take(MAX_CHARS)
    }

    fun note(context: Context?, label: String, error: Throwable?) {
        val text = label + ": " + describe(error)
        last = text
        if (context == null) return
        runCatching {
            val file = File(context.cacheDir, FILE_NAME)
            if (file.exists() && file.length() > MAX_FILE_BYTES) file.delete()
            file.appendText(text + "\n---\n")
        }
    }

    fun file(context: Context): File = File(context.cacheDir, FILE_NAME)
}
