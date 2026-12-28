package com.mohamedsaad.eldeeb.engine

/**
 * When a refused TLS handshake should be retried with the phone's own HTTP stack.
 *
 * Kept apart from the engine so the decision can be tested on its own: the first version was
 * gated on a URL the engine never recorded for a normal download, so the retry existed and
 * never ran. The words that reach this function are two: the Arabic line the row shows, and
 * the raw text the engine got back.
 */
object PlatformRetry {

    private val MARKERS = listOf(
        "ssl", "tls", "certificate", "cert", "handshake", "sslerror",
        "شهاد", "مشفّر", "مشفر", "مصافح",
    )

    /** True when the failure reads as a refused handshake rather than a missing file. */
    fun refusedHandshake(shown: String?, raw: String?): Boolean {
        val text = ((shown ?: "") + " " + (raw ?: "")).lowercase()
        if (text.isBlank()) return false
        return MARKERS.any { text.contains(it) }
    }

    /** True when this row is one the platform stack can take over. */
    fun shouldRetry(
        status: DownloadItem.Status,
        isTorrent: Boolean,
        isHls: Boolean,
        isBlob: Boolean,
        shown: String?,
        raw: String?,
        url: String?,
    ): Boolean {
        if (status != DownloadItem.Status.ERROR) return false
        if (isTorrent || isHls || isBlob) return false
        if (url.isNullOrBlank()) return false
        return refusedHandshake(shown, raw)
    }
}
