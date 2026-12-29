package com.mohamedsaad.eldeeb.hls

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * What a playlist will cost before it is downloaded.
 *
 * A playlist carries no size of its own: it is a list of small files. The only honest answer is
 * to read the list and ask every piece how big it is. That is what this does, with a budget, so
 * a two hour film does not turn into two thousand requests before the sheet has drawn.
 */
data class StreamRendition(
    val url: String,
    val resolution: String?,
    val bandwidth: Long,
    val sizeBytes: Long,
    /** True when the number is an estimate: scaled from another rendition, or extrapolated. */
    val estimated: Boolean,
)

data class StreamSummary(
    val renditions: List<StreamRendition>,
    /** False when the playlist has an end: a live one keeps growing after this read. */
    val ended: Boolean,
    val segmentCount: Int,
    val durationSeconds: Int,
)

/** "1920x1080" reads as "1080p"; anything that is not a WxH pair is handed back as it came. */
fun renditionLabel(resolution: String?): String? {
    val text = resolution?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val height = text.substringAfter('x', "").toIntOrNull() ?: return text
    return if (height > 0) "${height}p" else text
}

object HlsInspect {

    private const val MAX_PLAYLIST_BYTES = 512 * 1024

    /** How many pieces are asked their size before the rest is extrapolated from the average. */
    private const val SEGMENT_BUDGET = 200

    private const val THREADS = 8

    private const val TIMEOUT_MS = 8000

    /**
     * Reads the playlist behind [url] and returns one row per rendition it offers, with the size
     * of each. A master playlist is expanded, so 1080p and 720p are separate rows rather than one
     * row whose quality is a guess. Returns null when the URL is not a playlist at all.
     */
    fun inspect(
        url: String,
        headersFor: (String) -> Map<String, String> = { emptyMap() },
        isCancelled: () -> Boolean = { false },
    ): StreamSummary? = runCatching {
        var current = url
        var master: HlsPlaylist.Master? = null
        var media: HlsPlaylist.Media? = null
        var hops = 0
        while (hops < 3 && media == null) {
            if (isCancelled()) return null
            val text = readText(current, headersFor(current)) ?: return null
            when (val parsed = HlsParser.parse(text, current)) {
                is HlsPlaylist.Master -> {
                    master = parsed
                    current = parsed.variants.maxByOrNull { it.bandwidth }?.uri ?: return null
                }
                is HlsPlaylist.Media -> media = parsed
            }
            hops++
        }
        val playlist = media ?: return null
        if (isCancelled()) return null

        val duration = playlist.segments.sumOf { it.durationSeconds }.toInt()
        val live = !playlist.ended && !playlist.vod
        val measured = if (live) Measured(0L, false) else measure(playlist, headersFor, isCancelled)
        val best = master?.variants?.maxByOrNull { it.bandwidth }
        val renditions = master?.variants?.map { variant ->
            val scaled = when {
                live -> 0L
                best != null && best.bandwidth > 0 && variant.bandwidth > 0 ->
                    measured.bytes * variant.bandwidth / best.bandwidth
                else -> measured.bytes
            }
            StreamRendition(
                url = variant.uri,
                resolution = variant.resolution,
                bandwidth = variant.bandwidth,
                sizeBytes = scaled,
                estimated = !live && (measured.approximate || variant.bandwidth != best?.bandwidth),
            )
        } ?: listOf(
            StreamRendition(
                url = current,
                resolution = null,
                bandwidth = 0L,
                sizeBytes = measured.bytes,
                estimated = measured.approximate,
            ),
        )
        StreamSummary(
            renditions = renditions,
            // `#EXT-X-PLAYLIST-TYPE:VOD` with no ENDLIST is a finished film written out by a
            // server that skipped the closing tag. Reading only ENDLIST called it live, which
            // put a «بث مباشر» badge on a normal film and blocked anything under a minute.
            ended = playlist.ended || playlist.vod,
            segmentCount = playlist.segments.size,
            durationSeconds = duration,
        )
    }.getOrNull()

    /** One file's size, from a HEAD, or from a one-byte range when the server refuses HEAD. */
    fun headSize(url: String, headers: Map<String, String> = emptyMap()): Long {
        val head = runCatching {
            val conn = open(url, headers).apply { requestMethod = "HEAD" }
            try {
                if (conn.responseCode in 200..299) conn.contentLengthLong else -1L
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(-1L)
        if (head > 0L) return head
        return runCatching {
            val conn = open(url, headers).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=0-0")
            }
            try {
                if (conn.responseCode !in 200..299) return 0L
                totalFrom(conn)
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(0L)
    }

    private class Measured(val bytes: Long, val approximate: Boolean)

    private fun measure(
        media: HlsPlaylist.Media,
        headersFor: (String) -> Map<String, String>,
        isCancelled: () -> Boolean,
    ): Measured {
        val segments = media.segments
        if (segments.isEmpty()) return Measured(0L, false)
        val budget = minOf(segments.size, SEGMENT_BUDGET)
        val sum = AtomicLong(0L)
        val next = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(THREADS)
        try {
            repeat(THREADS) {
                pool.execute {
                    // Nothing leaves a pool thread: an exception there kills the process.
                    try {
                        while (!isCancelled()) {
                            val index = next.getAndIncrement()
                            if (index >= budget) break
                            val segment = segments[index]
                            // A byte range states its own length; nothing to ask.
                            val size = segment.range?.length
                                ?: headSize(segment.uri, headersFor(segment.uri))
                            if (size > 0L) sum.addAndGet(size)
                        }
                    } catch (ignored: Throwable) {
                        // The estimate is a nicety: a piece that cannot be measured simply does
                        // not count towards it.
                    }
                }
            }
            pool.shutdown()
            pool.awaitTermination(15, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
        val exact = sum.get()
        if (exact <= 0L) return Measured(0L, false)
        return if (budget == segments.size) {
            Measured(exact, false)
        } else {
            Measured(exact * segments.size / budget, true)
        }
    }

    private fun readText(url: String, headers: Map<String, String>): String? = runCatching {
        val conn = open(url, headers).apply { requestMethod = "GET" }
        try {
            if (conn.responseCode !in 200..299) return null
            val out = ByteArrayOutputStream()
            conn.inputStream.use { stream ->
                val buffer = ByteArray(8192)
                while (out.size() < MAX_PLAYLIST_BYTES) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
            }
            String(out.toByteArray(), Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun open(url: String, headers: Map<String, String>): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "*/*")
            headers.forEach { (key, value) -> if (key.isNotBlank()) setRequestProperty(key, value) }
        }

    private fun totalFrom(conn: HttpURLConnection): Long {
        val range = conn.getHeaderField("Content-Range").orEmpty()
        val total = range.substringAfterLast('/', "").trim()
        if (total.isNotEmpty() && total != "*") return total.toLongOrNull() ?: 0L
        return conn.contentLengthLong.coerceAtLeast(0L)
    }
}
