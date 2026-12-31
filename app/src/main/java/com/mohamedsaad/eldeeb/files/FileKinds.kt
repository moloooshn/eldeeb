package com.mohamedsaad.eldeeb.files

import com.mohamedsaad.eldeeb.history.DownloadRecord

/**
 * What the files screen counts. The design groups the downloads into videos, sound and archives;
 * these are the three it draws, plus "other" so nothing is silently dropped from a total.
 */
enum class FileKind { VIDEO, AUDIO, ARCHIVE, OTHER }

/**
 * The kind of a downloaded file, from its name alone.
 *
 * Name and not MIME type on purpose: the record keeps what aria2 saved, the extension is what
 * the phone will open it with, and a `.ts` from a stream is a video even though nothing on the
 * device reports a type for it.
 */
fun kindOf(name: String): FileKind {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "mp4", "mkv", "webm", "ts", "m4v", "avi", "mov", "flv", "3gp", "m3u8", "mpd" -> FileKind.VIDEO
        "mp3", "m4a", "aac", "opus", "ogg", "wav", "flac", "wma", "amr" -> FileKind.AUDIO
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "apk", "iso" -> FileKind.ARCHIVE
        else -> FileKind.OTHER
    }
}

/** One group of files as the screen shows it: how many, and how big together. */
data class FileGroup(val kind: FileKind, val count: Int, val bytes: Long)

/** What the screen needs from the history, worked out once so the composable only draws. */
data class FileSummary(
    val groups: List<FileGroup>,
    val totalCount: Int,
    val totalBytes: Long,
    val torrentCount: Int,
) {
    fun of(kind: FileKind): FileGroup =
        groups.firstOrNull { it.kind == kind } ?: FileGroup(kind, 0, 0L)
}

/**
 * Counts and sums the files that are actually on disk.
 *
 * Only records whose outcome is COMPLETE: a failed download left bytes that were never a file,
 * and counting it would tell him he has a video he cannot open. The size used is the size of the
 * finished file, and when the record never learned it the done-bytes figure is the best number
 * we have - it is what was written.
 */
fun summarizeFiles(records: List<DownloadRecord>): FileSummary {
    val done = records.filter { it.outcome == DownloadRecord.Outcome.COMPLETE }
    val byKind = FileKind.entries.map { kind ->
        val ofKind = done.filter { kindOf(it.name) == kind }
        FileGroup(kind, ofKind.size, ofKind.sumOf { sizeOf(it) })
    }
    return FileSummary(
        groups = byKind,
        totalCount = done.size,
        totalBytes = done.sumOf { sizeOf(it) },
        torrentCount = done.count { it.isTorrent },
    )
}

private fun sizeOf(record: DownloadRecord): Long =
    if (record.totalBytes > 0) record.totalBytes else record.doneBytes

/** The files themselves, newest first, as the list under the cards shows them. */
fun filesNewestFirst(records: List<DownloadRecord>, torrentsOnly: Boolean = false): List<DownloadRecord> =
    records
        .filter { it.outcome == DownloadRecord.Outcome.COMPLETE }
        .filter { !torrentsOnly || it.isTorrent }
        .sortedByDescending { it.endedAt }
