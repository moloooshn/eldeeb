package com.mohamedsaad.eldeeb.engine

/**
 * One link, one row.
 *
 * Mo asked for the same video twice, or tapped a link a second time because the first row had
 * scrolled away, and got two rows for one file - two progress bars, two copies in Downloads.
 * A link that is already moving is the same download, and the row that exists is the answer.
 *
 * Pure: the rows and their addresses are handed in, so the rule is tested without an engine.
 */
object DuplicateGuard {

    /**
     * The gid of a row that is already fetching this link, or null when it is a new download.
     *
     * Only rows that are still going count: a finished or failed row is a thing he may well
     * want again, and a second attempt at a link that broke is not a duplicate.
     */
    fun runningGid(
        rows: List<DownloadItem>,
        urlOf: (DownloadItem) -> String?,
        url: String,
    ): String? {
        val wanted = url.trim()
        if (wanted.isEmpty()) return null
        return rows.firstOrNull { row ->
            row.isRunning && urlOf(row)?.trim() == wanted
        }?.gid
    }
}
