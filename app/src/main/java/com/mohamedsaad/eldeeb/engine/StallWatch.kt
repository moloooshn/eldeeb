package com.mohamedsaad.eldeeb.engine

/**
 * A row that moves no bytes is not downloading, however alive it looks.
 *
 * aria2 will happily hold a transfer open on a connection that is already gone, retry a link
 * that answers nothing, or leave a row waiting in a queue that never moves. From outside that
 * is a download that "takes a very long time and neither finishes nor fails", and it never
 * ends on its own: there is nothing to end it.
 *
 * The watch keeps one number per row - the byte count and when it was first seen at that count
 * - and calls the row dead once that count has not moved for the limit that belongs to its
 * state. A row waiting its turn gets a much longer limit than a row that is actually running,
 * because waiting behind other downloads is not a fault.
 *
 * Pure on purpose: the clock is handed in, so the rule is tested without a phone or a download.
 */
object StallWatch {

    /** Running, and no byte in two minutes: nothing is arriving. */
    const val ACTIVE_MS = 120_000L

    /** Waiting its turn for a quarter of an hour: the queue itself is stuck. */
    const val WAITING_MS = 900_000L

    /** The byte count of a row, and when it was first seen at that count. */
    data class Sample(val bytes: Long, val since: Long)

    /** How long a row in this state may stay on one byte count, or null if the watch skips it. */
    fun limit(status: DownloadItem.Status): Long? = when (status) {
        DownloadItem.Status.ACTIVE -> ACTIVE_MS
        DownloadItem.Status.WAITING -> WAITING_MS
        else -> null
    }

    /**
     * The sample to carry into the next pass.
     *
     * The clock restarts the moment a byte arrives, so a slow download that is still moving is
     * never touched; a row whose state the watch does not follow has no sample at all.
     */
    fun observe(
        status: DownloadItem.Status,
        bytes: Long,
        previous: Sample?,
        now: Long,
    ): Sample? {
        if (limit(status) == null) return null
        if (previous != null && previous.bytes == bytes) return previous
        return Sample(bytes, now)
    }

    /** True when the row has been on the same byte count for longer than its own limit. */
    fun isStalled(
        status: DownloadItem.Status,
        bytes: Long,
        previous: Sample?,
        now: Long,
    ): Boolean {
        val limit = limit(status) ?: return false
        if (previous == null) return false
        if (previous.bytes != bytes) return false
        return now - previous.since >= limit
    }
}
