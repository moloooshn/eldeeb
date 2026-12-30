package com.mohamedsaad.eldeeb.files

import com.mohamedsaad.eldeeb.history.DownloadRecord
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The files screen's numbers, tested where they are computed rather than on the screen.
 *
 * Every count on that screen is a claim about his phone: "2 videos, 6 MB". If the counting is
 * wrong the screen is not ugly, it is lying, so the rules live here and not in the composable.
 */
class FileKindsTest {

    private fun record(
        name: String,
        outcome: DownloadRecord.Outcome = DownloadRecord.Outcome.COMPLETE,
        total: Long = 0,
        done: Long = 0,
        torrent: Boolean = false,
        endedAt: Long = 0,
    ) = DownloadRecord(
        id = name,
        name = name,
        url = "",
        dir = "/downloads",
        totalBytes = total,
        doneBytes = done,
        outcome = outcome,
        endedAt = endedAt,
        isTorrent = torrent,
    )

    @Test
    fun theExtensionDecidesTheKind() {
        assertEquals(FileKind.VIDEO, kindOf("film.mp4"))
        assertEquals(FileKind.VIDEO, kindOf("stream.ts"))
        assertEquals(FileKind.VIDEO, kindOf("clip.MKV"))
        assertEquals(FileKind.AUDIO, kindOf("song.mp3"))
        assertEquals(FileKind.AUDIO, kindOf("voice.m4a"))
        assertEquals(FileKind.ARCHIVE, kindOf("pack.zip"))
        assertEquals(FileKind.ARCHIVE, kindOf("app.apk"))
        assertEquals(FileKind.OTHER, kindOf("notes.pdf"))
        assertEquals(FileKind.OTHER, kindOf("no-extension"))
    }

    @Test
    fun onlyFinishedDownloadsAreCounted() {
        val summary = summarizeFiles(
            listOf(
                record("a.mp4", total = 100),
                record("b.mp3", total = 50),
                record("c.zip", total = 25),
                record("d.mp4", outcome = DownloadRecord.Outcome.FAILED, total = 999),
                record("e.mp4", outcome = DownloadRecord.Outcome.CANCELED, total = 999),
            ),
        )
        assertEquals(3, summary.totalCount)
        assertEquals(175L, summary.totalBytes)
        assertEquals(1, summary.of(FileKind.VIDEO).count)
        assertEquals(100L, summary.of(FileKind.VIDEO).bytes)
        assertEquals(1, summary.of(FileKind.AUDIO).count)
        assertEquals(1, summary.of(FileKind.ARCHIVE).count)
        assertEquals(0, summary.of(FileKind.OTHER).count)
    }

    @Test
    fun aRecordWithoutATotalFallsBackToWhatWasWritten() {
        val summary = summarizeFiles(listOf(record("stream.ts", total = 0, done = 4096)))
        assertEquals(4096L, summary.totalBytes)
        assertEquals(4096L, summary.of(FileKind.VIDEO).bytes)
    }

    @Test
    fun theTorrentCounterCountsOnlyFinishedTorrents() {
        val summary = summarizeFiles(
            listOf(
                record("a.mkv", torrent = true),
                record("b.mp4"),
                record("c.mkv", torrent = true, outcome = DownloadRecord.Outcome.FAILED),
            ),
        )
        assertEquals(2, summary.totalCount)
        assertEquals(1, summary.torrentCount)
    }

    @Test
    fun theListIsNewestFirstAndHonoursTheTorrentFilter() {
        val all = listOf(
            record("old.mp4", endedAt = 1),
            record("new.mp4", endedAt = 3),
            record("mid.mkv", torrent = true, endedAt = 2),
            record("failed.mp4", outcome = DownloadRecord.Outcome.FAILED, endedAt = 4),
        )
        assertEquals(listOf("new.mp4", "mid.mkv", "old.mp4"), filesNewestFirst(all).map { it.name })
        assertEquals(listOf("mid.mkv"), filesNewestFirst(all, torrentsOnly = true).map { it.name })
    }
}
