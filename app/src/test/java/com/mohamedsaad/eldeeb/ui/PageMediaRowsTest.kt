package com.mohamedsaad.eldeeb.ui

import com.mohamedsaad.eldeeb.hls.renditionLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMediaRowsTest {

    private fun media(url: String, stream: Boolean = false, size: Long = 0L, name: String = "x") =
        CaughtMedia(
            url = url,
            kind = if (stream) "m3u8" else "mp4",
            host = "cdn.example.com",
            isStream = stream,
            name = name,
            sizeBytes = size,
            poster = null,
        )

    @Test
    fun `the same playlist asked for three times is one row that says so`() {
        val rows = dedupeMedia(
            listOf(
                media("https://cdn.example.com/hls/index-v1-a1.m3u8?token=aaa", stream = true),
                media("https://cdn.example.com/hls/index-v1-a1.m3u8?token=bbb", stream = true),
                media("https://cdn.example.com/hls/index-v1-a1.m3u8?token=ccc", stream = true),
            ),
        )
        assertEquals(1, rows.size)
        assertEquals(3, rows[0].duplicates)
        assertEquals("https://cdn.example.com/hls/index-v1-a1.m3u8?token=aaa", rows[0].url)
    }

    @Test
    fun `two files that differ only in their query are two files`() {
        val rows = dedupeMedia(
            listOf(
                media("https://cdn.example.com/a.mp4?part=1"),
                media("https://cdn.example.com/a.mp4?part=2"),
            ),
        )
        assertEquals(2, rows.size)
    }

    @Test
    fun `a second row fills in the size the first one did not know`() {
        val rows = dedupeMedia(
            listOf(
                media("https://cdn.example.com/a.m3u8?v=1", stream = true),
                media("https://cdn.example.com/a.m3u8?v=2", stream = true, size = 1234L),
            ),
        )
        assertEquals(1234L, rows[0].sizeBytes)
        assertEquals(2, rows[0].duplicates)
    }

    @Test
    fun `a stream waits for its size and a known file does not`() {
        val stream = dedupeMedia(listOf(media("https://cdn.example.com/a.m3u8", stream = true))).first()
        val file = dedupeMedia(listOf(media("https://cdn.example.com/a.mp4", size = 900L))).first()
        assertTrue(pendingRow(stream).pending)
        assertFalse(pendingRow(file).pending)
        assertEquals(900L, pendingRow(file).sizeBytes)
    }

    @Test
    fun `a measured file keeps its row and stops waiting`() {
        val file = dedupeMedia(listOf(media("https://cdn.example.com/a.mp4"))).first()
        val row = measuredFileRow(file, 4096L)
        assertFalse(row.pending)
        assertEquals(4096L, row.sizeBytes)
    }

    @Test
    fun `resolution reads as a quality and anything else is left alone`() {
        assertEquals("1080p", renditionLabel("1920x1080"))
        assertEquals("720p", renditionLabel("1280x720"))
        assertEquals("1920x1080i", renditionLabel("1920x1080i"))
        assertEquals(null, renditionLabel(null))
        assertEquals(null, renditionLabel("  "))
    }

    @Test
    fun `bitrate reads as megabits`() {
        assertEquals("3.2", megabits(3_200_000L))
        assertEquals("0.8", megabits(800_000L))
        assertEquals("", megabits(0L))
    }

    @Test
    fun `two rows with the same url are one row, so one tap is one choice`() {
        val same = SheetRow(
            url = "https://cdn.example.com/film/index-v1-a1.m3u8",
            title = "index-v1-a1",
            kind = "m3u8",
            isStream = true,
            poster = null,
            sizeBytes = 780_000_000,
            estimated = false,
            quality = null,
            bitrateBps = 0,
            live = false,
            duplicates = 1,
            pending = false,
        )
        val rows = uniqueRows(listOf(same, same.copy(duplicates = 3)))
        assertEquals(1, rows.size)
        assertEquals(3, rows[0].duplicates)
    }

    // ---------- the media-only filter ----------

    @Test
    fun `each kind of file lands in its own family`() {
        assertEquals(MediaFamily.Video, familyOf("mp4"))
        assertEquals(MediaFamily.Video, familyOf("m3u8"))
        assertEquals(MediaFamily.Audio, familyOf("m4a"))
        assertEquals(MediaFamily.Audio, familyOf("mp3"))
        assertEquals(MediaFamily.Image, familyOf("jpg"))
        assertEquals(MediaFamily.Image, familyOf("webp"))
        // An extension the app has no opinion about is never hidden behind a filter.
        assertEquals(null, familyOf("apk"))
        assertEquals(null, familyOf(""))
    }

    @Test
    fun `the audio filter keeps the soundtrack and drops the film and the posters`() {
        val rows = listOf("mp4", "m3u8", "m4a", "jpg").map { kind ->
            SheetRow(
                url = "https://cdn.example.com/a.$kind",
                title = kind,
                kind = kind,
                isStream = kind == "m3u8",
                poster = null,
                sizeBytes = 1_000L,
                estimated = false,
                quality = null,
                bitrateBps = 0L,
                live = false,
                duplicates = 1,
                pending = false,
            )
        }
        val audio = rows.filter { MediaFamily.Audio.accepts(it.kind) }
        assertEquals(listOf("m4a"), audio.map { it.kind })
        val video = rows.filter { MediaFamily.Video.accepts(it.kind) }
        assertEquals(listOf("mp4", "m3u8"), video.map { it.kind })
        val images = rows.filter { MediaFamily.Image.accepts(it.kind) }
        assertEquals(listOf("jpg"), images.map { it.kind })
        // «الكل» is everything, including the kind nothing else claims.
        assertEquals(rows.size, rows.count { MediaFamily.All.accepts(it.kind) })
        assertEquals(0, rows.count { MediaFamily.Audio.accepts("apk") })
    }
}
