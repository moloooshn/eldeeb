package com.mohamedsaad.eldeeb.hls

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Downloads an HLS stream the way a player would, without a player.
 *
 * A playlist is not a file: it is a list of small files, sometimes encrypted, sometimes cut
 * into byte ranges, sometimes fMP4 with an initialisation segment in front. This class reads
 * the list, fetches every piece into a work folder, undoes the AES-128 envelope when there is
 * one, and joins the pieces into a single file that opens like any other video.
 *
 * Every piece is kept on disk as it arrives, so pausing and resuming is the same run again:
 * the pieces already there are not fetched twice.
 */
class HlsFetcher(
    private val headersFor: (String) -> Map<String, String> = { emptyMap() },
    private val workDir: File,
    private val onProgress: (doneBytes: Long, totalBytes: Long, speedBps: Long) -> Unit = { _, _, _ -> },
    private val isCancelled: () -> Boolean = { false },
) {

    /** Thrown when the caller asked to stop: not a failure, the pieces stay for next time. */
    class Cancelled : Exception("cancelled")

    /**
     * A playlist that never ends is not a film: it is a live stream, and saving the window we
     * happen to see would hand back a fragment. The row fails with this reason instead of
     * reporting a finished download.
     */
    class LiveStreamException(val reason: String) : Exception(reason)

    private val segmentDir = File(workDir, "segments").apply { mkdirs() }
    private val keys = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    /** The extension the finished file should carry, decided by what the stream is made of. */
    var outputExtension: String = "ts"
        private set

    /**
     * Reads the playlist and returns the media list, resolving a master playlist to its
     * best variant. Kept separate so the UI can say how big the film is before starting.
     */
    fun plan(url: String): HlsPlaylist.Media {
        var current = url
        repeat(3) {
            when (val parsed = HlsParser.parse(readText(current), current)) {
                is HlsPlaylist.Master -> {
                    // Pixels first, bitrate second. A vertical preview clip can out-bitrate the
                    // film it advertises, and picking on bandwidth alone hands back the trailer.
                    val best = parsed.variants.maxWithOrNull(
                        compareBy<HlsVariant> { pixels(it.resolution) }.thenBy { it.bandwidth },
                    ) ?: parsed.variants.first()
                    current = best.uri
                }
                is HlsPlaylist.Media -> return parsed
            }
        }
        throw IllegalArgumentException(Strings.get(R.string.err_hls_no_parts))
    }

    /**
     * Runs the whole download and returns the joined file. `outName` is the name the file will
     * have in Downloads; the extension is replaced with the one the stream really produces.
     */
    fun fetch(url: String, outName: String): File {
        var media = plan(url)
        outputExtension = if (media.segments.any { it.map != null }) "mp4" else "ts"
        totalMillis = media.segments.sumOf { it.durationSeconds }.toLong() * 1000L
        startedAt = System.currentTimeMillis()
        lastEmit = 0L
        bytesOnDisk.set(0L)
        millisOnDisk.set(0L)
        // Pieces left by an earlier run are already downloaded: they count as progress from the
        // first moment, so a resumed film does not start its counter at zero again.
        seedFromDisk(media)

        val joined = File(workDir, baseName(outName) + "." + outputExtension)
        var writtenMap: String? = null

        // A playlist without ENDLIST may be a film that is still being written out, or a live
        // channel. Read it again while it grows; stop when it ends, and refuse when it stops
        // growing without ever ending.
        val written = HashSet<Long>()
        var index = 0
        var reads = 0
        var stalls = 0
        var refreshed = false
        FileOutputStream(joined, false).use { out ->
            while (true) {
                var added = 0
                var replan = false
                // Fetch the pieces in parallel, then join them in order. One piece at a time is
                // one connection, and a CDN that throttles a connection leaves a film crawling.
                prefetch(media)
                for (segment in media.segments) {
                    if (!written.add(segment.sequence)) continue
                    added++
                    if (isCancelled()) throw Cancelled()

                    // An fMP4 stream needs its initialisation segment in front of the media ones.
                    segment.map?.let { map ->
                        val mapId = map.uri + "#" + (map.range?.offset ?: 0L)
                        if (mapId != writtenMap) {
                            val init = fetchBytes(map.uri, map.range)
                            out.write(init)
                            writtenMap = mapId
                        }
                    }

                    val piece = File(segmentDir, "seg-" + index.toString().padStart(5, '0') + ".bin")
                    index++
                    val bytes = if (piece.exists() && piece.length() > 0L) {
                        piece.readBytes()
                    } else {
                        val fetched = try {
                            fetchSegment(segment)
                        } catch (failed: SegmentFailed) {
                            // A long film is hundreds of pieces; one bad answer is not the end.
                            // If the server stopped accepting the playlist's token, read the
                            // playlist again and carry on from the pieces already on disk.
                            if (!failed.auth && !refreshed) {
                                refreshed = true
                                replan = true
                                break
                            }
                            throw IllegalStateException(failed.reason)
                        }
                        piece.writeBytes(fetched)
                        countFetched(segment, fetched.size)
                        fetched
                    }
                    out.write(bytes)
                    emitProgress(force = false)
                }
                // The token the pieces were signed with ran out: the playlist is read again
                // and the pieces already on disk are kept, so the run carries on from there
                // instead of jumping past the rest of the old list.
                if (replan) {
                    media = plan(url)
                    continue
                }

                if (media.ended || media.vod) break
                if (added == 0) stalls++ else stalls = 0
                reads++
                if (stalls >= STALL_READS || reads > GROW_READS) {
                    // A list that stopped growing and never ended is one of two things: a film
                    // written out in full without the closing tag, or a live window / a preview.
                    // An hour of segments is the film; a handful of seconds is not.
                    val doneSeconds = millisOnDisk.get() / 1000.0
                    if (doneSeconds >= FULL_SECONDS) break
                    throw LiveStreamException(
                        Strings.get(R.string.err_live_stream, doneSeconds.toInt()),
                    )
                }
                Thread.sleep(GROW_PAUSE_MS)
                if (isCancelled()) throw Cancelled()
                media = plan(url)
            }
            emitProgress(force = true)
        }

        if (joined.length() <= 0L) throw IllegalStateException(Strings.get(R.string.err_empty_file))
        return joined
    }

    /**
     * Bytes and duration already on disk, and the clock the run started at.
     *
     * These are what the row reads while a film is coming down. The first version only counted
     * bytes at the join, so a film sat at zero bytes and zero speed for the whole download and
     * then jumped to a hundred percent - which looks exactly like a download that never started.
     */
    private val bytesOnDisk = java.util.concurrent.atomic.AtomicLong(0L)
    private val millisOnDisk = java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    private var totalMillis: Long = 0L

    @Volatile
    private var startedAt: Long = 0L

    @Volatile
    private var lastEmit: Long = 0L

    private val emitLock = Any()

    /** The last few seconds of bytes, so the speed is what is happening now. */
    private val samples = ArrayDeque<Pair<Long, Long>>()

    /**
     * Bytes per second over the last few seconds.
     *
     * An average since the start reads wrong in both directions: it keeps showing a fast number
     * long after the transfer has stalled, and it hides a slow segment behind a good start. The
     * window is short enough to fall to zero when nothing arrives, and long enough not to jump
     * around between two pieces.
     */
    private fun rate(now: Long, done: Long): Long {
        samples.addLast(now to done)
        while (samples.size > 2 && now - samples.first().first > RATE_WINDOW_MS) {
            samples.removeFirst()
        }
        val first = samples.first()
        val seconds = ((now - first.first) / 1000.0).coerceAtLeast(1.0)
        val bytes = done - first.second
        return if (bytes > 0L) (bytes / seconds).toLong() else 0L
    }

    /** Counts one piece that is now on disk, and moves the row. */
    private fun countFetched(segment: HlsSegment, size: Int) {
        if (size <= 0) return
        bytesOnDisk.addAndGet(size.toLong())
        millisOnDisk.addAndGet((segment.durationSeconds * 1000.0).toLong())
    }

    /** Pieces an interrupted run left behind, counted before anything is fetched. */
    private fun seedFromDisk(media: HlsPlaylist.Media) {
        var index = 0
        while (true) {
            val piece = File(segmentDir, "seg-" + index.toString().padStart(5, '0') + ".bin")
            if (!piece.exists() || piece.length() <= 0L) break
            bytesOnDisk.addAndGet(piece.length())
            media.segments.getOrNull(index)?.let {
                millisOnDisk.addAndGet((it.durationSeconds * 1000.0).toLong())
            }
            index++
        }
    }

    /** Reports progress at most every 400 ms, or immediately when [force] is set. */
    private fun emitProgress(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastEmit < 400L) return
        synchronized(emitLock) {
            if (!force && now - lastEmit < 400L) return
            lastEmit = now
            val done = bytesOnDisk.get()
            val doneMs = millisOnDisk.get()
            // A playlist carries no sizes, so the total is the byte rate scaled by the length
            // the playlist declared. Until the first piece lands there is no honest number.
            val total = if (totalMillis > 0L && doneMs > 0L) done * totalMillis / doneMs else 0L
            onProgress(done, total, rate(now, done))
        }
    }

    /**
     * Pulls every piece that is not on disk yet, a few at a time.
     *
     * The pieces land in the work folder, so the ordered join below is a local read. A failure
     * the retries do not fix comes back as [SegmentFailed], which the caller answers by reading
     * the playlist again or by failing the row with the server's own words.
     */
    private fun prefetch(media: HlsPlaylist.Media) {
        val missing = media.segments.withIndex().filter { (index, _) ->
            val piece = File(segmentDir, "seg-" + index.toString().padStart(5, '0') + ".bin")
            !(piece.exists() && piece.length() > 0L)
        }
        if (missing.isEmpty()) return
        val queue = java.util.concurrent.ConcurrentLinkedQueue(missing)
        val failure = java.util.concurrent.atomic.AtomicReference<SegmentFailed?>(null)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(PARALLEL_PIECES)
        try {
            repeat(PARALLEL_PIECES) {
                pool.execute {
                    // Nothing may leave this thread. An exception on a pool thread goes to the
                    // default uncaught handler, and on Android that kills the process: Mo's
                    // 0.18.15 died three times exactly here, with a SocketException from a
                    // dropped mobile connection. The outer catch is the belt to the inner
                    // braces' pair of trousers.
                    try {
                        while (!isCancelled() && failure.get() == null) {
                            val item = queue.poll() ?: break
                            val index = item.index
                            try {
                                val bytes = fetchSegment(item.value)
                                File(segmentDir, "seg-" + index.toString().padStart(5, '0') + ".bin")
                                    .writeBytes(bytes)
                                // The row moves while the pieces arrive, not only when they are
                                // joined: a film is hundreds of pieces and the join is instant.
                                countFetched(item.value, bytes.size)
                                emitProgress(force = false)
                            } catch (failed: SegmentFailed) {
                                failure.compareAndSet(null, failed)
                            } catch (cancelled: Cancelled) {
                                break
                            }
                        }
                    } catch (cancelled: Cancelled) {
                        // Asked to stop: the pieces stay for next time.
                    } catch (fatal: Throwable) {
                        failure.compareAndSet(
                            null,
                            SegmentFailed(words(R.string.err_hls_segment), false),
                        )
                    }
                }
            }
            pool.shutdown()
            pool.awaitTermination(10, java.util.concurrent.TimeUnit.MINUTES)
        } finally {
            pool.shutdownNow()
        }
        if (isCancelled()) throw Cancelled()
        failure.get()?.let { throw it }
    }

    /** A piece that would not come down, with the server's own words kept for the row. */
    internal class SegmentFailed(val reason: String, val auth: Boolean) : Exception(reason)

    /**
     * Fetches one segment, undoing its AES-128 envelope when the playlist put one on it.
     *
     * Three tries with a short backoff: a mobile connection drops a request now and then, and a
     * film should not start over because of it. A 401 or 403 is different - that is the token,
     * not the network - and the caller answers it by reading the playlist again.
     */
    private fun fetchSegment(segment: HlsSegment): ByteArray {
        var last: SegmentFailed? = null
        repeat(3) { attempt ->
            if (isCancelled()) throw Cancelled()
            try {
                return fetchSegmentOnce(segment)
            } catch (cancelled: Cancelled) {
                throw cancelled
            } catch (failed: SegmentFailed) {
                last = failed
                if (failed.auth) throw failed
                Thread.sleep(600L * (attempt + 1))
            } catch (io: java.io.IOException) {
                // Belt and braces: fetchBytes already turns this into a SegmentFailed, but a
                // socket can also die while a piece is being unwrapped, and a dropped
                // connection must never travel any further than this function.
                last = SegmentFailed(words(R.string.err_connection_dropped), false)
                Thread.sleep(600L * (attempt + 1))
            }
        }
        throw last ?: SegmentFailed(words(R.string.err_hls_segment), false)
    }

    /** The words for a resource, and no crash when there is no Android context to ask. */
    private fun words(id: Int): String = runCatching { Strings.get(id) }.getOrDefault("")

    private fun fetchSegmentOnce(segment: HlsSegment): ByteArray {
        val key = segment.key?.takeIf { it.method.equals("AES-128", ignoreCase = true) }
        val raw = fetchBytes(segment.uri, segment.range)
        if (key == null) return raw
        val keyBytes = keys.getOrPut(key.uri.orEmpty()) { fetchBytes(key.uri.orEmpty(), null) }
        return decrypt(raw, keyBytes, HlsParser.ivFor(key, segment.sequence))
    }

    private fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    /**
     * One HTTP GET, with the session's headers, the byte range when the playlist asked for one,
     * and redirects followed by hand so an https-to-http hop is not refused silently.
     */
    internal fun fetchBytes(url: String, range: HlsByteRange?): ByteArray {
        var current = url
        var hops = 0
        val previousEnd = lastRangeEnd[url]
        val header = range?.header(previousEnd)
        while (true) {
            if (isCancelled()) throw Cancelled()
            try {
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("Accept", "*/*")
                headersFor(current).forEach { (k, v) -> setRequestProperty(k, v) }
                header?.let { setRequestProperty("Range", it) }
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank() || hops++ > 5) throw SegmentFailed(words(R.string.err_too_many_redirects), false)
                current = java.net.URI(current).resolve(location).toString()
                continue
            }
            if (code !in 200..299) {
                connection.disconnect()
                throw SegmentFailed(Strings.get(R.string.err_server_status, code), code == 401 || code == 403)
            }
            val bytes = connection.inputStream.use { it.readBytes() }
            connection.disconnect()
            if (range?.offset == null && range != null) {
                lastRangeEnd[url] = (previousEnd ?: 0L) + bytes.size
            }
            return bytes
            } catch (cancelled: Cancelled) {
                throw cancelled
            } catch (failed: SegmentFailed) {
                throw failed
            } catch (io: java.io.IOException) {
                // This is the 0.18.15 crash: «Software caused connection abort» while the body
                // of a piece was being read. The line dropped, the socket died, and the throw
                // went up through the worker thread into the default handler. A dropped
                // connection is a piece to fetch again - the retries above decide - and if it
                // keeps dropping, the row fails with this sentence.
                throw SegmentFailed(words(R.string.err_connection_dropped), false)
            } catch (other: Exception) {
                throw SegmentFailed(words(R.string.err_hls_segment), false)
            }
        }
    }

    /** Where a byte range without an offset continues from, per resource. */
    private val lastRangeEnd = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun pixels(resolution: String?): Long {
        val text = resolution?.trim()?.lowercase() ?: return 0L
        val width = text.substringBefore('x').toLongOrNull() ?: return 0L
        val height = text.substringAfter('x', "").toLongOrNull() ?: return 0L
        return width * height
    }

    private companion object {
        /** Reads of a growing playlist before it is called live: twelve reads, three seconds apart. */
        const val GROW_READS = 12
        const val STALL_READS = 2
        const val GROW_PAUSE_MS = 3000L
        /** Pieces fetched at the same time: enough to beat per-connection throttling. */
        const val PARALLEL_PIECES = 4
        /** Past this much playlist, an unterminated list is a film rather than a live window. */
        const val FULL_SECONDS = 60.0
        /** The window the shown speed is measured over: a live rate, not an average. */
        const val RATE_WINDOW_MS = 3000L
    }

    private fun readText(url: String): String = String(fetchBytes(url, null), Charsets.UTF_8)

    private fun baseName(name: String): String = name.substringBeforeLast('.', name).ifBlank { "video" }

    /**
     * Throws away the pieces. Called after the finished file has been published, not before:
     * until then they are what makes a resume a resume instead of a second download.
     */
    fun cleanup() {
        segmentDir.deleteRecursively()
        workDir.listFiles()?.forEach { it.delete() }
    }

    /** For tests and for the details sheet: a plain count of what the playlist holds. */
    fun segmentCount(url: String): Int = plan(url).segments.size
}
