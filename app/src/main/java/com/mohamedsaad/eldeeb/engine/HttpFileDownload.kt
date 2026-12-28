package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import com.mohamedsaad.eldeeb.hls.HlsFetcher
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * A plain file, fetched with the phone's own HTTP stack.
 *
 * aria2 brings its own TLS library. A site behind Cloudflare can refuse that handshake while
 * the phone's own stack - the one Chrome and the WebView use - gets through, and the failure
 * reads as a certificate problem when the certificate was never the issue. This is the second
 * way in: same system trust store, same redirects, a browser's headers.
 *
 * It is deliberately small: one connection, Range resume from what is already on disk, a
 * progress callback and a cancel check. It is not a replacement for aria2 - it is the path for
 * the files aria2 cannot open a socket for.
 */
class HttpFileDownload(
    private val url: String,
    private val target: File,
    private val headers: Map<String, String> = emptyMap(),
    private val onProgress: (doneBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    private val isCancelled: () -> Boolean = { false },
    /** How many redirects to follow before refusing the link. */
    private val maxRedirects: Int = 10,
    private val connectTimeoutMs: Int = 20_000,
) {

    /**
     * Thrown when the server answers with something that is not the file.
     *
     * [raw] is the answer as it arrived ("HTTP 404"), so the details sheet can show the status
     * instead of only the sentence written for him.
     */
    class Refused(val reason: String, val status: Int? = null) : Exception(reason) {
        val raw: String get() = if (status != null) "HTTP " + status else reason
    }

    fun run(): File {
        var attempt = 0
        while (true) {
            val already = if (target.exists()) target.length() else 0L
            val connection = open(already)
            try {
                val code = connection.responseCode
                if (code == 416) {
                    // The file is already whole: the server refused the range past its end.
                    return target
                }
                if (code !in 200..299) {
                    throw Refused(Strings.get(R.string.err_server_status, code), status = code)
                }
                // A page is not a file: a share link answers 200 with HTML, and downloading it
                // would save a web page under the file's name.
                val type = connection.contentType.orEmpty().lowercase()
                if (type.startsWith("text/html") || type.startsWith("application/xhtml")) {
                    throw Refused(Strings.get(R.string.err_page_link))
                }
                val total = totalBytes(connection, already)
                val append = already > 0L && code == 206
                connection.inputStream.use { input ->
                    FileOutputStream(target, append).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var done = if (append) already else 0L
                        while (true) {
                            if (isCancelled()) throw HlsFetcher.Cancelled()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            done += read
                            onProgress(done, total)
                        }
                    }
                }
                if (target.length() <= 0L) throw Refused(Strings.get(R.string.err_empty_file))
                return target
            } catch (refused: Refused) {
                throw refused
            } catch (cancelled: HlsFetcher.Cancelled) {
                throw cancelled
            } catch (failed: Throwable) {
                // A dropped connection is worth one more try from where it stopped.
                attempt++
                if (attempt > 2) throw failed
            } finally {
                connection.disconnect()
            }
        }
    }

    /**
     * Opens the connection, following redirects by hand so the count can be capped.
     *
     * HttpURLConnection follows as many as it likes on its own, which is how a link that
     * bounces between hosts forever hangs a row with no error to show.
     */
    private fun open(already: Long): HttpURLConnection {
        var address = url
        var hops = 0
        while (true) {
            val connection = openOnce(address, already)
            val code = connection.responseCode
            if (code !in 300..399) return connection
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location.isNullOrBlank()) throw Refused(Strings.get(R.string.err_redirect_nowhere), status = code)
            hops++
            if (hops > maxRedirects) {
                throw Refused(
                    Strings.get(R.string.err_redirect_loop, hops, maxRedirects),
                    status = code,
                )
            }
            address = runCatching { URL(URL(address), location).toString() }.getOrDefault(location)
        }
    }

    private fun openOnce(address: String, already: Long): HttpURLConnection {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = 30_000
            instanceFollowRedirects = false
            requestMethod = "GET"
            // A browser's headers: a CDN that checks them answers aria2 with a closed socket.
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Accept-Language", "ar,en;q=0.8")
            headers.forEach { (key, value) -> if (key.isNotBlank()) setRequestProperty(key, value) }
            if (already > 0L) setRequestProperty("Range", "bytes=$already-")
        }
        return connection
    }

    private fun totalBytes(connection: HttpURLConnection, already: Long): Long {
        val range = connection.getHeaderField("Content-Range").orEmpty()
        val total = range.substringAfterLast('/', "").trim()
        if (total.isNotEmpty() && total != "*") {
            return (total.toLongOrNull() ?: 0L).coerceAtLeast(0L)
        }
        val length = connection.contentLengthLong
        return if (length > 0L) length + already else 0L
    }
}
