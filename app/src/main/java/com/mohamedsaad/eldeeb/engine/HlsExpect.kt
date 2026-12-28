package com.mohamedsaad.eldeeb.engine

import java.util.concurrent.ConcurrentHashMap

/**
 * What the sheet promised before the download started.
 *
 * The sheet measures a playlist (length, number of pieces) and shows it as a size. The download
 * then opens the same URL again. If the two disagree - a different playlist behind the same
 * address, a token that now resolves elsewhere - the row must fail loudly instead of saving
 * whatever came back. This carries the sheet's numbers across that gap.
 */
object HlsExpect {

    private val expected = ConcurrentHashMap<String, IntArray>()

    /** Remembers the sheet's numbers for [url]: seconds first, pieces second. */
    fun remember(url: String, durationSeconds: Int, segments: Int) {
        if (durationSeconds > 0 || segments > 0) {
            expected[url] = intArrayOf(durationSeconds, segments)
        }
    }

    /** Takes (and forgets) the numbers for [url], or null when the sheet did not measure it. */
    fun take(url: String): IntArray? = expected.remove(url)
}
