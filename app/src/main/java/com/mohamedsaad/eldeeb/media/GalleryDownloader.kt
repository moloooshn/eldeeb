package com.mohamedsaad.eldeeb.media

import android.content.Context
import android.util.Base64
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.engine.DownloadEngine
import com.mohamedsaad.eldeeb.ui.Strings
import java.net.HttpURLConnection
import java.net.URL

/**
 * Saves a photo post's pictures one after another, without the download queue.
 *
 * A post is twenty small pictures on one CDN. Handing twenty of them to aria2 at once is how
 * the app ended up with one: the queue's rules (a limit on running downloads, control files,
 * a name per row) are built for big files, not for a gallery. This writes each picture
 * straight to disk in order, then hands it to the same saver the queue uses, so the result
 * lands in Downloads exactly like any other finished file.
 *
 * It is deliberately simple: one connection per picture, a byte counter for the message, and
 * a failure on one picture never stops the rest.
 */
object GalleryDownloader {

    data class Result(val saved: Int, val failed: List<String>)

    /** Downloads [urls] into [dir], naming them "<base>-1.jpg" and so on. */
    private const val CHUNK = 65_536

    /**
     * Each picture is registered in the engine the same way an in-page download is, so it
     * shows up in the list with its own name, its own progress bar and its own finished or
     * failed state - not as twenty silent files.
     */
    fun download(
        context: Context,
        engine: DownloadEngine,
        urls: List<String>,
        headers: Map<String, String>,
        base: String,
        ext: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): Result {
        val (saved, failures) = forEachSafely(urls) { index, url ->
            val name = base + "-" + (index + 1) + "." + ext
            // The row is created, filled and closed for this one picture; anything that goes
            // wrong is thrown with the picture's own name and caught by forEachSafely, so the
            // rest of the post still downloads.
            val gid = engine.startBlob(name, 0L, CHUNK)
            try {
                stream(url, headers, engine, gid)
                engine.blobFinish(gid)
            } catch (error: Throwable) {
                runCatching { engine.blobFail(gid, error.message.orEmpty()) }
                throw IllegalStateException(name + ": " + (error.message ?: error.javaClass.simpleName))
            }
            onProgress(index + 1, urls.size)
            name
        }
        return Result(saved, failures)
    }

    /**
     * Runs [action] over every url and keeps going after a failure.
     *
     * This is the shape the loop has to have: a picture that cannot be fetched, a row that
     * cannot be created or a save that throws counts as one failure and the rest of the post
     * still downloads. Returns the successes and the names that failed.
     */
    internal fun forEachSafely(
        urls: List<String>,
        action: (Int, String) -> String,
    ): Pair<Int, List<String>> {
        var saved = 0
        val failures = ArrayList<String>()
        urls.forEachIndexed { index, url ->
            val result = runCatching { action(index, url) }
            if (result.isSuccess) {
                saved++
            } else {
                val error = result.exceptionOrNull()
                failures += (error?.message ?: (Strings.get(R.string.media_photo_prefix) +  (index + 1)))
            }
        }
        return saved to failures
    }

    /** One picture, streamed into the engine's row; true only for a complete, non-empty file. */
    private fun stream(
        url: String,
        headers: Map<String, String>,
        engine: DownloadEngine,
        gid: String,
    ): Boolean {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", TikTok.MOBILE_UA)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP " + code)
            }
            var index = 0
            var total = 0L
            conn.inputStream.use { input ->
                val buffer = ByteArray(CHUNK)
                while (true) {
                    var read = 0
                    while (read < CHUNK) {
                        val n = input.read(buffer, read, CHUNK - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read <= 0) break
                    val slice = if (read == CHUNK) buffer else buffer.copyOf(read)
                    engine.blobChunk(gid, index, Base64.encodeToString(slice, Base64.NO_WRAP))
                    index++
                    total += read
                    if (read < CHUNK) break
                }
            }
            if (total <= 0L) throw IllegalStateException("ملف فاضي")
            true
        } finally {
            conn.disconnect()
        }
    }
}
