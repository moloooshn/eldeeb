package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import com.mohamedsaad.eldeeb.media.BlobSink
import java.io.File

/**
 * One file a web page built in memory and handed over in chunks. It has no URL and no aria2
 * gid, so the engine owns it directly: same row, same progress, same cancel, but it cannot be
 * paused because the page produces the bytes on demand.
 */
class BlobDownload(
    val gid: String,
    val name: String,
    val dir: File,
    val totalBytes: Long,
    chunkSize: Int,
) {
    val sink = BlobSink(File(dir, name), totalBytes, chunkSize)

    var status: DownloadItem.Status = DownloadItem.Status.ACTIVE
    var error: String? = null
    var lastEmitAt: Long = 0L

    private var lastBytes = 0L
    private var lastAt = System.currentTimeMillis()
    private var speed = 0L

    /**
     * The reason a finished blob must fail instead of being published, or null when the bytes
     * are all there. A truncated file that looks complete is worse than a failed download.
     */
    fun shortFileError(): String? {
        if (totalBytes > 0L && sink.receivedBytes != totalBytes) {
            return Strings.get(R.string.err_short_file, sink.receivedBytes, totalBytes)
        }
        return null
    }

    fun item(): DownloadItem {
        val now = System.currentTimeMillis()
        val dt = now - lastAt
        if (dt >= 400) {
            val delta = sink.receivedBytes - lastBytes
            speed = if (delta > 0L) delta * 1000L / dt else 0L
            lastBytes = sink.receivedBytes
            lastAt = now
        }
        return DownloadItem(
            gid = gid,
            name = name,
            totalBytes = if (totalBytes > 0L) totalBytes else sink.receivedBytes,
            doneBytes = sink.receivedBytes,
            speedBps = if (status == DownloadItem.Status.ACTIVE) speed else 0L,
            status = status,
            connections = 0,
            sources = 0,
            dir = dir.absolutePath,
            error = error,
            isTorrent = false,
            isSingleServer = true,
            seeders = 0,
            isBlob = true,
        )
    }
}
