package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One link, one row: the same video asked for twice must not become two downloads. */
class DuplicateGuardTest {

    private fun row(gid: String, status: DownloadItem.Status) = DownloadItem(
        gid = gid,
        name = "clip.mp4",
        totalBytes = 1_000L,
        doneBytes = 0L,
        speedBps = 0L,
        status = status,
        connections = 4,
        sources = 1,
        dir = "/tmp",
        error = null,
        isTorrent = false,
        isSingleServer = false,
        seeders = 0,
    )

    private val urls = mapOf(
        "a" to "https://v16.tiktokcdn.com/video/abc.mp4",
        "b" to "https://example.com/other.mp4",
    )

    @Test
    fun aLinkThatIsStillMovingIsNotStartedTwice() {
        val rows = listOf(row("a", DownloadItem.Status.ACTIVE), row("b", DownloadItem.Status.COMPLETE))
        assertEquals("a", DuplicateGuard.runningGid(rows, { urls[it.gid] }, "https://v16.tiktokcdn.com/video/abc.mp4"))
    }

    @Test
    fun aFinishedRowDoesNotBlockAskingForTheSameLinkAgain() {
        val rows = listOf(row("b", DownloadItem.Status.COMPLETE))
        assertNull(DuplicateGuard.runningGid(rows, { urls[it.gid] }, "https://example.com/other.mp4"))
    }

    @Test
    fun aFailedRowDoesNotBlockARetry() {
        val rows = listOf(row("a", DownloadItem.Status.ERROR))
        assertNull(DuplicateGuard.runningGid(rows, { urls[it.gid] }, "https://v16.tiktokcdn.com/video/abc.mp4"))
    }

    @Test
    fun aDifferentLinkIsANewDownload() {
        val rows = listOf(row("a", DownloadItem.Status.ACTIVE))
        assertNull(DuplicateGuard.runningGid(rows, { urls[it.gid] }, "https://example.com/new.mp4"))
    }

    @Test
    fun anEmptyLinkIsNeverADuplicate() {
        val rows = listOf(row("a", DownloadItem.Status.ACTIVE))
        assertNull(DuplicateGuard.runningGid(rows, { urls[it.gid] }, "   "))
    }
}
