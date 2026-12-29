package com.mohamedsaad.eldeeb.engine

/**
 * The list as the phone actually has it, not as the engine reports it.
 *
 * aria2 is not the only way a file arrives. When its own TLS stack cannot get through a
 * handshake, the app fetches the same link with the phone's stack, and that path finishes the
 * file. What it left behind was two rows for one download: the engine's row saying
 * "failed with ... SSL/TLS handshake failure", and the row that actually downloaded the file.
 * Mo's words for it were that the sound arrived and the app said it failed.
 *
 * So a row that ended in failure is checked against the disk before it is shown. If the file is
 * there and it is the size the server promised, the row is complete - the engine's opinion is
 * worth less than the file. If the file is not there, or it is short, the row keeps its reason.
 * And when two rows describe the same file, the one that failed is dropped: one download, one
 * row.
 *
 * Pure on purpose: the disk is asked through [sizeOf], so the rule can be tested without a
 * phone, a file system, or aria2.
 */
object DownloadReconcile {

    /** `null` when the file is not there, otherwise its length in bytes. */
    fun apply(
        items: List<DownloadItem>,
        sizeOf: (DownloadItem) -> Long?,
        urlOf: (DownloadItem) -> String? = { null },
    ): List<DownloadItem> {
        val complete = HashSet<String>()
        val completeUrls = HashSet<String>()
        for (item in items) {
            if (item.status != DownloadItem.Status.COMPLETE) continue
            complete += key(item)
            urlOf(item)?.takeIf { it.isNotBlank() }?.let { completeUrls += it }
        }
        val promoted = items.map { item ->
            if (item.status != DownloadItem.Status.ERROR || item.isTorrent || item.isHls) return@map item
            val size = sizeOf(item) ?: return@map item
            if (size <= 0L) return@map item
            // The server's own total is the only promise there is; without one, a file that
            // exists is all we can check.
            if (item.totalBytes > 0L && size != item.totalBytes) return@map item
            complete += key(item)
            urlOf(item)?.takeIf { it.isNotBlank() }?.let { completeUrls += it }
            item.copy(
                status = DownloadItem.Status.COMPLETE,
                doneBytes = size,
                totalBytes = size,
                speedBps = 0L,
                error = null,
                errorRaw = null,
            )
        }
        return promoted.filterNot { row ->
            if (row.status != DownloadItem.Status.ERROR) return@filterNot false
            // Same file, or the same link under a name the retry invented: either way it is
            // one download, and the row that failed is not a second one.
            key(row) in complete || urlOf(row)?.takeIf { it.isNotBlank() }?.let { it in completeUrls } == true
        }
    }

    private fun key(item: DownloadItem): String = item.dir + "/" + item.name
}
