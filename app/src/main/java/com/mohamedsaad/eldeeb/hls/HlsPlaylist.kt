package com.mohamedsaad.eldeeb.hls

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import java.net.URI

/**
 * An HLS playlist, read the way the spec writes it.
 *
 * The phone has no ffmpeg, so the app has to do what ffmpeg would: read the playlist, take the
 * segments one by one, undo the AES-128 envelope when there is one, and put the pieces back in
 * order. This file is only the reading half - no network, no files - so the grammar can be
 * tested on strings that came off real servers.
 */

/** One rendition a master playlist offers. */
data class HlsVariant(
    val uri: String,
    val bandwidth: Long,
    val resolution: String?,
    val codecs: String?,
)

/** A byte window inside a resource: `#EXT-X-BYTERANGE`. */
data class HlsByteRange(val length: Long, val offset: Long?) {
    /** The `Range` header value, once the offset is known (it may carry over from the last one). */
    fun header(previousEnd: Long?): String {
        val start = offset ?: previousEnd ?: 0L
        return "bytes=$start-${start + length - 1}"
    }
}

/** `#EXT-X-KEY`: the envelope around the segments that follow it. */
data class HlsKey(val method: String, val uri: String?, val iv: ByteArray?)

/** `#EXT-X-MAP`: the initialisation segment an fMP4 stream needs before its media segments. */
data class HlsMap(val uri: String, val range: HlsByteRange?)

/** One media segment, with everything that has to be applied to it. */
data class HlsSegment(
    val uri: String,
    val durationSeconds: Double,
    val range: HlsByteRange?,
    val key: HlsKey?,
    val map: HlsMap?,
    val sequence: Long,
)

sealed class HlsPlaylist {
    data class Master(val variants: List<HlsVariant>) : HlsPlaylist()
    data class Media(
        val segments: List<HlsSegment>,
        /** False for a live stream: the list will keep growing after this read. */
        val ended: Boolean,
        val targetDuration: Int,
        /**
         * `#EXT-X-PLAYLIST-TYPE:VOD`. A finished film sometimes ships without ENDLIST, and this
         * is the only thing that says the list is complete rather than still being written.
         */
        val vod: Boolean = false,
    ) : HlsPlaylist()
}

/** A stream the app will not pretend to save: it is encrypted end to end by the studio. */
class HlsDrmException(val reason: String) : Exception(reason)

object HlsParser {

    private val DRM_METHODS = listOf("SAMPLE-AES", "SAMPLE-AES-CTR")

    fun parse(text: String, baseUrl: String): HlsPlaylist {
        if (!text.trimStart().startsWith("#EXTM3U")) {
            throw IllegalArgumentException(Strings.get(R.string.err_not_a_stream))
        }
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        return if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            parseMaster(lines, baseUrl)
        } else {
            parseMedia(lines, baseUrl)
        }
    }

    private fun parseMaster(lines: List<String>, baseUrl: String): HlsPlaylist.Master {
        val variants = ArrayList<HlsVariant>()
        var pending: String? = null
        var bandwidth = 0L
        var resolution: String? = null
        var codecs: String? = null
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> {
                    val attrs = attributes(line.substringAfter(':'))
                    pending = line
                    bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
                    resolution = attrs["RESOLUTION"]
                    codecs = attrs["CODECS"]
                }
                line.startsWith("#") -> Unit
                pending != null -> {
                    variants += HlsVariant(resolve(baseUrl, line), bandwidth, resolution, codecs)
                    pending = null
                }
            }
        }
        if (variants.isEmpty()) throw IllegalArgumentException(Strings.get(R.string.err_playlist_empty))
        return HlsPlaylist.Master(variants)
    }

    private fun parseMedia(lines: List<String>, baseUrl: String): HlsPlaylist.Media {
        val segments = ArrayList<HlsSegment>()
        var ended = false
        var vod = false
        var target = 0
        var sequence = 0L
        var duration = 0.0
        var pendingRange: HlsByteRange? = null
        var key: HlsKey? = null
        var map: HlsMap? = null

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-TARGETDURATION:") ->
                    target = line.substringAfter(':').trim().toIntOrNull() ?: 0

                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L

                line.startsWith("#EXT-X-ENDLIST") -> ended = true

                line.startsWith("#EXT-X-PLAYLIST-TYPE:") ->
                    vod = line.substringAfter(':').trim().equals("VOD", ignoreCase = true)

                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val body = line.substringAfter(':').trim()
                    val length = body.substringBefore('@').toLongOrNull() ?: 0L
                    val offset = body.substringAfter('@', "").toLongOrNull()
                    pendingRange = HlsByteRange(length, offset)
                }

                line.startsWith("#EXT-X-KEY:") -> key = parseKey(line.substringAfter(':'), baseUrl)

                line.startsWith("#EXT-X-MAP:") -> {
                    val attrs = attributes(line.substringAfter(':'))
                    val uri = attrs["URI"]?.let { resolve(baseUrl, it) } ?: continue
                    val range = attrs["BYTERANGE"]?.let {
                        HlsByteRange(it.substringBefore('@').toLongOrNull() ?: 0L, it.substringAfter('@', "").toLongOrNull())
                    }
                    map = HlsMap(uri, range)
                }

                line.startsWith("#EXTINF:") -> {
                    duration = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                }

                line.startsWith("#") -> Unit

                else -> {
                    segments += HlsSegment(
                        uri = resolve(baseUrl, line),
                        durationSeconds = duration,
                        range = pendingRange,
                        key = key,
                        map = map,
                        sequence = sequence + segments.size,
                    )
                    duration = 0.0
                    pendingRange = null
                }
            }
        }
        if (segments.isEmpty()) throw IllegalArgumentException(Strings.get(R.string.err_playlist_no_segments))
        return HlsPlaylist.Media(segments, ended, target, vod)
    }

    private fun parseKey(body: String, baseUrl: String): HlsKey? {
        val attrs = attributes(body)
        val method = attrs["METHOD"]?.uppercase() ?: return null
        if (method == "NONE") return null
        val keyFormat = attrs["KEYFORMAT"]
        if (method in DRM_METHODS || (keyFormat != null && keyFormat != "identity")) {
            throw HlsDrmException(Strings.get(R.string.err_drm))
        }
        val iv = attrs["IV"]?.removePrefix("0x")?.removePrefix("0X")?.let(::hexToBytes)
        return HlsKey(method, attrs["URI"]?.let { resolve(baseUrl, it) }, iv)
    }

    /** `KEY=value,KEY="a,b"` - quoted values may contain commas. */
    internal fun attributes(body: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < body.length) {
            val eq = body.indexOf('=', i)
            if (eq < 0) break
            val name = body.substring(i, eq).trim().trimStart(',')
            var j = eq + 1
            val value: String
            if (j < body.length && body[j] == '"') {
                val end = body.indexOf('"', j + 1).let { if (it < 0) body.length else it }
                value = body.substring(j + 1, end)
                j = end + 1
            } else {
                val end = body.indexOf(',', j).let { if (it < 0) body.length else it }
                value = body.substring(j, end).trim()
                j = end
            }
            if (name.isNotEmpty()) out[name] = value
            i = j + 1
        }
        return out
    }

    private fun resolve(baseUrl: String, reference: String): String = runCatching {
        URI(baseUrl).resolve(reference.trim()).toString()
    }.getOrDefault(reference.trim())

    internal fun hexToBytes(hex: String): ByteArray {
        val clean = hex.filter { !it.isWhitespace() }
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            out[i] = ((Character.digit(clean[i * 2], 16) shl 4) + Character.digit(clean[i * 2 + 1], 16)).toByte()
        }
        return out
    }

    /** The IV for a segment: the playlist's own, or the media sequence number as a 128-bit number. */
    fun ivFor(key: HlsKey?, sequence: Long): ByteArray {
        key?.iv?.let { return it }
        val iv = ByteArray(16)
        var value = sequence
        for (i in 15 downTo 8) {
            iv[i] = (value and 0xFF).toByte()
            value = value shr 8
        }
        return iv
    }
}
