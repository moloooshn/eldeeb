package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

/** One format as yt-dlp reported it, reduced to what the chooser needs. */
data class RawFormat(
    val formatId: String,
    val ext: String,
    val vcodec: String,
    val acodec: String,
    val height: Int,
    val abr: Int,
    val sizeBytes: Long,
    /** True when the site only estimated the size, so the row must not state it as fact. */
    val sizeApprox: Boolean = false,
    val url: String?,
    val manifestUrl: String?,
    val headers: Map<String, String>,
    val note: String?,
)

/** One row the user can pick. A disabled row is shown with the reason instead of failing later. */
data class MediaChoice(
    val kind: Kind,
    val formatId: String,
    val ext: String,
    val label: String,
    val sizeBytes: Long,
    /** True when the number came from the site's estimate, not from a measured file size. */
    val sizeApprox: Boolean = false,
    val url: String,
    val headers: Map<String, String>,
    val enabled: Boolean,
    val reason: String?,
    /** True when this row is the same audio, re-encoded as mp3 before it is saved. */
    val mp3: Boolean = false,
    /**
     * A photo post is one thing to download, not N separate choices: every image in the post,
     * in order. The queue saves them side by side, numbered.
     */
    val gallery: List<String> = emptyList(),
) {
    enum class Kind { AUDIO, VIDEO, IMAGE }
}

/**
 * Turns what yt-dlp offers into the short list a person can actually choose from.
 *
 * The build has no ffmpeg, so anything that needs a video stream and an audio stream joined
 * together cannot be produced. Those formats are listed, disabled, with the reason - better
 * than letting someone pick 1080p and watch it fail after the download starts.
 */
object MediaPicker {

    val MERGE_REASON: String get() = Strings.get(R.string.mp_merge_reason)
    val HLS_REASON: String get() = Strings.get(R.string.mp_hls_reason)
    val MP3_REASON: String get() = Strings.get(R.string.mp3_reason)
    val NO_PROGRESSIVE_NOTE: String get() = Strings.get(R.string.mp_merge_note)

    /** Flip this the day ffmpeg ships: mp3 and the merges become real choices. */
    const val HAS_FFMPEG = false
    val MP3_BITRATES = listOf(128, 192, 320)

    fun choose(raws: List<RawFormat>, maxVideoRows: Int = 6, maxAudioRows: Int = 2): List<MediaChoice> {
        val audio = raws
            .filter { it.url != null && isAudioOnly(it) }
            .sortedByDescending { it.abr }
            .distinctBy { it.ext }
            .take(maxAudioRows)
            .map {
                MediaChoice(
                    kind = MediaChoice.Kind.AUDIO,
                    formatId = it.formatId,
                    ext = it.ext,
                    label = Strings.get(R.string.mp_audio_label, it.ext) + if (it.abr > 0) " · ${it.abr} kbps" else "",
                    sizeBytes = it.sizeBytes,
                    sizeApprox = it.sizeApprox,
                    url = it.url.orEmpty(),
                    headers = it.headers,
                    enabled = true,
                    reason = null,
                )
            }

        // TikTok offers the same video twice: a clean stream and a copy stamped with the
        // watermark and a lower preference. The clean one is what a person means by "download
        // this video", so a watermarked duplicate is dropped whenever a clean one exists.
        val clean = raws.filter { it.url != null && hasBothStreams(it) && !isWatermarked(it) }
        val pool = if (clean.isNotEmpty()) clean else raws.filter { it.url != null && hasBothStreams(it) }
        // Height alone is not an identity: Facebook reports the same height (often 0) for hd
        // and sd, and the size is what tells them apart. Deduplicating on height alone threw
        // the second one away, so a video with no hd was offered with no rows at all.
        val readyRaws = pool
            .sortedByDescending { it.height }
            .distinctBy { it.height to it.sizeBytes }
            .take(maxVideoRows)
        val readyHeights = readyRaws.map { it.height }
        val ready = readyRaws
            .map {
                MediaChoice(
                    kind = MediaChoice.Kind.VIDEO,
                    formatId = it.formatId,
                    ext = it.ext,
                    label = videoLabel(it),
                    sizeBytes = it.sizeBytes,
                    sizeApprox = it.sizeApprox,
                    url = it.url.orEmpty(),
                    headers = it.headers,
                    enabled = true,
                    reason = null,
                )
            }

        // The best qualities a bigger build would offer, so the limit is visible rather than
        // mysterious.
        val needsMerge = raws
            .filter { it.vcodec != "none" && it.acodec == "none" }
            .sortedByDescending { it.height }
            .distinctBy { it.height to it.sizeBytes }
            .filter { taller -> readyHeights.none { h -> h >= taller.height } }
            .take(2)
            .map {
                MediaChoice(
                    kind = MediaChoice.Kind.VIDEO,
                    formatId = it.formatId,
                    ext = it.ext,
                    label = videoLabel(it),
                    sizeBytes = it.sizeBytes,
                    url = it.url.orEmpty(),
                    headers = it.headers,
                    enabled = false,
                    reason = MERGE_REASON,
                )
            }

        val streams = raws
            .filter { it.url == null && it.manifestUrl != null }
            .take(1)
            .map {
                MediaChoice(
                    kind = MediaChoice.Kind.VIDEO,
                    formatId = it.formatId,
                    ext = it.ext.ifBlank { "m3u8" },
                    label = Strings.get(R.string.mp_stream_label, it.ext.ifBlank { "m3u8" }),
                    sizeBytes = 0L,
                    url = it.manifestUrl.orEmpty(),
                    headers = it.headers,
                    // The app builds the file itself from the playlist: no ffmpeg needed.
                    enabled = true,
                    reason = null,
                )
            }

        // mp3 is a transcode: it cannot exist without an encoder, so without ffmpeg the rows are
        // shown greyed with the reason rather than hidden. With ffmpeg they are real choices.
        //
        // A live stream is the exception: there is no file behind it to convert, so listing
        // three mp3 rows next to it promises something that does not exist. When the site only
        // gave manifests, the HLS row stands alone and says why.
        val hasDirectUrl = raws.any { it.url != null }
        val mp3 = if (hasDirectUrl || HAS_FFMPEG) MP3_BITRATES.map { kbps ->
            MediaChoice(
                kind = MediaChoice.Kind.AUDIO,
                formatId = "mp3-$kbps",
                ext = "mp3",
                label = Strings.get(R.string.mp_mp3_label, kbps),
                sizeBytes = 0L,
                url = "",
                headers = emptyMap(),
                enabled = HAS_FFMPEG,
                reason = if (HAS_FFMPEG) null else MP3_REASON,
            )
        } else emptyList()

        return audio + mp3 + ready + needsMerge + streams
    }

    /** What to tell the person when the site offers no single file with sound and picture. */
    fun noteFor(raws: List<RawFormat>): String? {
        val hasProgressive = raws.any { it.url != null && hasBothStreams(it) }
        val hasSplit = raws.any { it.vcodec != "none" && it.acodec == "none" }
        return if (!hasProgressive && hasSplit) NO_PROGRESSIVE_NOTE else null
    }

    // yt-dlp says "none" explicitly when a stream is missing. A codec it did not report at all
    // arrives as "unknown", and that is treated as present: a single-file format listed with a
    // direct URL and no codec detail is a normal progressive file, and dropping it was how the
    // video rows disappeared from the sheet.
    private fun isWatermarked(f: RawFormat): Boolean =
        f.note?.contains("watermark", ignoreCase = true) == true

    private fun isAudioOnly(f: RawFormat): Boolean =
        f.acodec != "none" && (f.vcodec == "none" || f.vcodec == "unknown") &&
            f.acodec != "unknown"

    private fun hasBothStreams(f: RawFormat): Boolean =
        f.acodec != "none" && f.vcodec != "none"

    private fun videoLabel(f: RawFormat): String {
        val size = when {
            f.height >= 2160 -> "4K"
            f.height >= 1440 -> "2K"
            f.height >= 1080 -> "1080p"
            f.height >= 720 -> "720p"
            f.height >= 480 -> "480p"
            f.height >= 360 -> "360p"
            f.height > 0 -> "${f.height}p"
            else -> Strings.get(R.string.mp_video)
        }
        return "$size · ${f.ext}"
    }
}
