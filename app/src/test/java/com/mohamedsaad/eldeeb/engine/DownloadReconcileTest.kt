package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mo, twice: the sound arrived, and the app said it failed. The engine's row and the file on
 * the phone are two different things, and the row has to follow the file.
 */
class DownloadReconcileTest {

    private fun row(
        gid: String = "b10b9a622b15e112",
        name: String = "صوت - صوت.m4a",
        status: DownloadItem.Status = DownloadItem.Status.ERROR,
        total: Long = 389_000L,
        done: Long = 0L,
    ) = DownloadItem(
        gid = gid,
        name = name,
        totalBytes = total,
        doneBytes = done,
        speedBps = 0L,
        status = status,
        connections = 0,
        sources = 0,
        dir = "/storage/emulated/0/Android/data/com.mohamedsaad.eldeeb.app/files/downloads",
        error = "SSL/TLS handshake failure: self signed certificate in certificate chain",
        errorRaw = "SSL/TLS handshake failure",
        isTorrent = false,
        isSingleServer = true,
        seeders = 0,
    )

    /** The engine failed, the file is there at the size the server promised: it downloaded. */
    @Test
    fun aFailedRowWhoseFileIsOnDiskIsComplete() {
        val out = DownloadReconcile.apply(items = listOf(row()), sizeOf = { 389_000L })

        assertEquals(1, out.size)
        assertEquals(DownloadItem.Status.COMPLETE, out[0].status)
        assertEquals(389_000L, out[0].doneBytes)
        assertNull("a finished row must not carry a failure sentence", out[0].error)
    }

    /** No file: the failure stands, with the reason it had. */
    @Test
    fun aFailedRowWithNoFileStaysFailed() {
        val out = DownloadReconcile.apply(items = listOf(row()), sizeOf = { null })

        assertEquals(DownloadItem.Status.ERROR, out[0].status)
        assertTrue(out[0].error!!.contains("handshake"))
    }

    /** A file that stopped short is not the file: the failure stands. */
    @Test
    fun aFailedRowWithAShortFileStaysFailed() {
        val out = DownloadReconcile.apply(items = listOf(row()), sizeOf = { 120_000L })

        assertEquals(DownloadItem.Status.ERROR, out[0].status)
    }

    /** A zero-byte file is not a download either. */
    @Test
    fun anEmptyFileIsNotADownload() {
        val out = DownloadReconcile.apply(items = listOf(row()), sizeOf = { 0L })

        assertEquals(DownloadItem.Status.ERROR, out[0].status)
    }

    /** The engine's row and the row that finished the file are one download: keep one. */
    @Test
    fun theFailedTwinOfAFinishedFileIsDropped() {
        val failed = row(gid = "b10b9a622b15e112")
        val finished = row(gid = "http-1234", status = DownloadItem.Status.COMPLETE, done = 389_000L)

        val out = DownloadReconcile.apply(items = listOf(failed, finished), sizeOf = { 389_000L })

        assertEquals(1, out.size)
        assertEquals("http-1234", out[0].gid)
        assertEquals(DownloadItem.Status.COMPLETE, out[0].status)
    }

    /** Without a total from the server, a file that exists is the only check there is. */
    @Test
    fun anUnknownTotalStillCompletesWhenTheFileIsThere() {
        val out = DownloadReconcile.apply(items = listOf(row(total = 0L)), sizeOf = { 12_345L })

        assertEquals(DownloadItem.Status.COMPLETE, out[0].status)
        assertEquals(12_345L, out[0].totalBytes)
    }

    /**
     * The retry saved the file under a name it invented - "صوت (2)" next to "صوت (3)" - so the
     * two rows do not share a file name. The link is the same link, and one download is one row.
     */
    @Test
    fun theFailedTwinUnderAnotherNameIsDroppedByItsLink() {
        val failed = row(gid = "b10b9a622b15e112", name = "صوت - صوت (3).m4a")
        val finished = row(
            gid = "http-99",
            name = "صوت - صوت (2).m4a",
            status = DownloadItem.Status.COMPLETE,
            done = 389_000L,
        )
        val url = "https://v77.tiktokcdn.com/x?a=1233&mime_type=audio_mp4"

        val out = DownloadReconcile.apply(
            items = listOf(failed, finished),
            sizeOf = { 389_000L },
            urlOf = { url },
        )

        assertEquals(1, out.size)
        assertEquals("http-99", out[0].gid)
    }

    /** A torrent is many files under one name, and an HLS stream is pieces: leave them alone. */
    @Test
    fun torrentsAndStreamsAreNotJudgedByOneFile() {
        val torrent = row().copy(isTorrent = true)
        val stream = row(gid = "hls-1").copy(isHls = true)

        val out = DownloadReconcile.apply(items = listOf(torrent, stream), sizeOf = { 389_000L })

        assertEquals(DownloadItem.Status.ERROR, out[0].status)
        assertEquals(DownloadItem.Status.ERROR, out[1].status)
    }
}
