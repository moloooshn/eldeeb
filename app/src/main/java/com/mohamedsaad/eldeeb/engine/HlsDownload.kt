package com.mohamedsaad.eldeeb.engine

import kotlinx.coroutines.Job
import java.io.File

/**
 * One HLS stream the app is downloading itself.
 *
 * aria2 sees a playlist as a 4 KB text file and calls it complete, so an m3u8 never goes
 * through it: this row is owned here, the same way a page-made blob is. It has progress, a
 * speed, a pause that keeps the pieces on disk, and a resume that carries on from the piece
 * after the last one.
 */
class HlsDownload(
    val gid: String,
    val url: String,
    val baseName: String,
    val dir: File,
    val workDir: File,
    val headers: Map<String, String>,
) {
    @Volatile
    var status: DownloadItem.Status = DownloadItem.Status.ACTIVE

    @Volatile
    var error: String? = null

    @Volatile
    var doneBytes: Long = 0L

    @Volatile
    var totalBytes: Long = 0L

    @Volatile
    var speedBps: Long = 0L

    /** The name the finished file carries; it only settles once the stream says .ts or .mp4. */
    @Volatile
    var name: String = baseName

    @Volatile
    var job: Job? = null

    @Volatile
    var cancelRequested: Boolean = false

    /** A plain sentence for the row: not a failure, but not nothing either. */
    @Volatile
    var note: String? = null

    fun item(): DownloadItem = DownloadItem(
        gid = gid,
        name = name,
        totalBytes = totalBytes,
        doneBytes = doneBytes,
        speedBps = if (status == DownloadItem.Status.ACTIVE) speedBps else 0L,
        status = status,
        // A stream is fetched as several pieces at once; saying zero while bytes arrive is a lie.
        connections = if (status == DownloadItem.Status.ACTIVE) 4 else 0,
        sources = 0,
        dir = dir.absolutePath,
        error = error,
        note = note,
        isTorrent = false,
        isSingleServer = true,
        seeders = 0,
        isHls = true,
    )
}
