package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rule that matters: without ffmpeg, a format that needs a video and an audio stream joined
 * must never be offered as if it worked. It is listed, disabled, with the reason.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG")
class MediaPickerTest {

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        Strings.init(context)
    }


    private fun fmt(
        id: String,
        ext: String = "mp4",
        v: String = "none",
        a: String = "none",
        height: Int = 0,
        abr: Int = 0,
        size: Long = 1_000_000,
        url: String? = "https://cdn.example/" + id,
        manifest: String? = null,
    ) = RawFormat(
        formatId = id,
        ext = ext,
        vcodec = v,
        acodec = a,
        height = height,
        abr = abr,
        sizeBytes = size,
        url = url,
        manifestUrl = manifest,
        headers = emptyMap(),
        note = null,
    )

    @Test
    fun audioOnlyIsOfferedFirstAndEnabled() {
        val choices = MediaPicker.choose(
            listOf(
                fmt("137", v = "avc1", a = "none", height = 1080),
                fmt("140", ext = "m4a", a = "mp4a", abr = 128),
                fmt("18", v = "avc1", a = "mp4a", height = 360),
            ),
        )
        assertEquals(MediaChoice.Kind.AUDIO, choices.first().kind)
        assertTrue(choices.first().enabled)
        val prefix = Strings.get(R.string.mp_audio_label, "x").substringBefore("x")
        assertTrue(choices.first().label.startsWith(prefix))
    }

    @Test
    fun aFormatThatNeedsAMergeIsShownDisabledWithTheReason() {
        val choices = MediaPicker.choose(
            listOf(
                fmt("137", v = "avc1", a = "none", height = 1080),
                fmt("18", v = "avc1", a = "mp4a", height = 360),
            ),
        )
        val full = choices.first { it.formatId == "137" }
        assertFalse("1080p video-only must not be startable without ffmpeg", full.enabled)
        assertEquals(MediaPicker.MERGE_REASON, full.reason)
        val ready = choices.first { it.formatId == "18" }
        assertTrue(ready.enabled)
    }

    @Test
    fun anEstimatedSizeIsMarkedSoTheSheetCannotStateItAsAFact() {
        val exact = fmt("18", v = "avc1", a = "mp4a", height = 360, size = 1_234_567)
        val estimated = exact.copy(sizeApprox = true)
        val fromExact = MediaPicker.choose(listOf(exact)).first { it.formatId == "18" }
        val fromEstimate = MediaPicker.choose(listOf(estimated)).first { it.formatId == "18" }
        assertFalse("a measured size must not be labelled as an estimate", fromExact.sizeApprox)
        assertTrue("an estimate must be labelled", fromEstimate.sizeApprox)
    }

    @Test
    fun theCleanTikTokStreamWinsOverTheWatermarkedCopy() {
        val clean = fmt("play_addr", v = "h264", a = "aac", height = 720, size = 2_000_000)
        val marked = RawFormat(
            formatId = "download_addr",
            ext = "mp4",
            vcodec = "h264",
            acodec = "aac",
            height = 720,
            abr = 0,
            sizeBytes = 2_000_000,
            url = "https://cdn.example/watermarked.mp4",
            manifestUrl = null,
            headers = emptyMap(),
            note = "Download video, watermarked",
        )
        val choices = MediaPicker.choose(listOf(marked, clean))
        val videos = choices.filter { it.kind == MediaChoice.Kind.VIDEO && it.enabled }
        assertEquals(1, videos.size)
        assertEquals("play_addr", videos.first().formatId)
    }

    @Test
    fun aWatermarkedCopyIsStillOfferedWhenItIsAllThereIs() {
        val marked = RawFormat(
            formatId = "download_addr",
            ext = "mp4",
            vcodec = "h264",
            acodec = "aac",
            height = 720,
            abr = 0,
            sizeBytes = 2_000_000,
            url = "https://cdn.example/only.mp4",
            manifestUrl = null,
            headers = emptyMap(),
            note = "Download video, watermarked",
        )
        val videos = MediaPicker.choose(listOf(marked)).filter { it.kind == MediaChoice.Kind.VIDEO && it.enabled }
        assertEquals(1, videos.size)
        assertEquals("download_addr", videos.first().formatId)
    }

    @Test
    fun aStreamIsOfferedAndCarriesItsPlaylist() {
        val choices = MediaPicker.choose(
            listOf(
                fmt(
                    "hls-720", ext = "mp4", v = "avc1", a = "mp4a", height = 720,
                    url = null, manifest = "https://cdn.example/live.m3u8",
                ),
            ),
        )
        assertEquals(1, choices.size)
        // The app assembles HLS itself now, so the row is a real choice and points at the
        // playlist - not at a segment, and not disabled with an ffmpeg excuse.
        assertTrue(choices.first().enabled)
        assertEquals(null, choices.first().reason)
        assertEquals("https://cdn.example/live.m3u8", choices.first().url)
    }

    @Test
    fun aMergedQualityIsNotListedTwiceWhenAProgressiveOneAlreadyCoversIt() {
        val choices = MediaPicker.choose(
            listOf(
                fmt("18", v = "avc1", a = "mp4a", height = 360),
                fmt("134", v = "avc1", a = "none", height = 360),
            ),
        )
        val videoRows = choices.filter { it.kind == MediaChoice.Kind.VIDEO && it.label.startsWith("360p") }
        assertEquals(1, videoRows.size)
    }

    @Test
    fun twoFormatsWithTheSameHeightAreBothKept() {
        // Facebook reports the same height for hd and sd (often 0). Deduplicating on height
        // alone dropped the second one, so a video with no hd came back with no rows at all.
        val rows = MediaPicker.choose(
            listOf(
                fmt("hd", v = "avc1", a = "mp4a", height = 0, size = 0),
                fmt("sd", v = "avc1", a = "mp4a", height = 0, size = 4_000_000),
            ),
        ).filter { it.kind == MediaChoice.Kind.VIDEO && it.enabled }
        assertEquals(2, rows.size)
    }

    @Test
    fun anIdenticalFormatIsStillCollapsed() {
        // The same height and the same size is the same file twice, not two qualities.
        val rows = MediaPicker.choose(
            listOf(
                fmt("a", v = "avc1", a = "mp4a", height = 720, size = 5_000_000),
                fmt("b", v = "avc1", a = "mp4a", height = 720, size = 5_000_000),
            ),
        ).filter { it.kind == MediaChoice.Kind.VIDEO && it.enabled }
        assertEquals(1, rows.size)
    }
}
