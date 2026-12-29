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
 * And when two rows describe the same download - the same file, or the same link under a name a
 * retry invented - only one of them is shown, preferring the row that really finished.
 *
 * Pure on purpose: the disk and the links are asked through [sizeOf] and [urlOf], so the rule
 * can be tested without a phone, a file system, or aria2.
 */
object DownloadReconcile {

    /** `null` when the file is not there, otherwise its length in bytes. */
    fun apply(
        items: List<DownloadItem>,
        sizeOf: (DownloadItem) -> Long?,
        urlOf: (DownloadItem) -> String? = { null },
    ): List<DownloadItem> {
        val keep = BooleanArray(items.size) { true }
        val promoted = HashMap<Int, Long>()
        val keptKeys = HashSet<String>()
        val keptUrls = HashSet<String>()

        // Rows that already finished are the truth: they are kept first, so a failed row with
        // the same file or link is recognised as the same download and dropped.
        for ((index, item) in items.withIndex()) {
            if (item.status != DownloadItem.Status.COMPLETE) continue
            val key = key(item)
            val url = urlOf(item)?.takeIf { it.isNotBlank() }
            if (key in keptKeys || (url != null && url in keptUrls)) {
                keep[index] = false
                continue
            }
            keptKeys += key
            url?.let { keptUrls += it }
        }

        for ((index, item) in items.withIndex()) {
            if (item.status != DownloadItem.Status.ERROR || item.isTorrent || item.isHls) continue
            val key = key(item)
            val url = urlOf(item)?.takeIf { it.isNotBlank() }
            if (key in keptKeys || (url != null && url in keptUrls)) {
                // The same download is already on the list, finished: this row is its shadow.
                keep[index] = false
                continue
            }
            val size = sizeOf(item) ?: continue
            if (size <= 0L) continue
            // The server's own total is the only promise there is; without one, a file that
            // exists is all we can check.
            if (item.totalBytes > 0L && size != item.totalBytes) continue
            keptKeys += key
            url?.let { keptUrls += it }
            promoted[index] = size
        }

        val out = ArrayList<DownloadItem>(items.size)
        for ((index, item) in items.withIndex()) {
            if (!keep[index]) continue
            val size = promoted[index]
            out += if (size == null) {
                item
            } else {
                item.copy(
                    status = DownloadItem.Status.COMPLETE,
                    doneBytes = size,
                    totalBytes = size,
                    speedBps = 0L,
                    error = null,
                    errorRaw = null,
                )
            }
        }
        return out
    }

    private fun key(item: DownloadItem): String = item.dir + "/" + item.name
}
