package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gate that decides whether a failed download is retried on the phone's own HTTP stack.
 *
 * It exists because the first version was wired to a URL the engine never recorded for a normal
 * download: the retry was there, the condition was right, and it never ran.
 */
class PlatformRetryTest : ArabicStringsTest() {

    @Test
    fun `the arabic certificate line the row shows counts as a refused handshake`() {
        assertTrue(
            PlatformRetry.refusedHandshake(
                "السيرفر بيعرض شهادة مشفّرة مش مقبولة على التليفون. دي مش مشكلة نت — جرّب سيرفر تاني لنفس الفيلم.",
                null,
            ),
        )
    }

    @Test
    fun `aria2's own words count too`() {
        assertTrue(PlatformRetry.refusedHandshake(null, "SSL/TLS handshake failure"))
        assertTrue(PlatformRetry.refusedHandshake(null, "error:0A000086:SSL routines::certificate verify failed"))
    }

    @Test
    fun `a missing file is not a handshake problem`() {
        assertFalse(PlatformRetry.refusedHandshake("السيرفر رد 404", null))
        assertFalse(PlatformRetry.refusedHandshake(null, null))
        assertFalse(PlatformRetry.refusedHandshake("", ""))
    }

    @Test
    fun `a failed plain download with a url is retried`() {
        assertTrue(
            PlatformRetry.shouldRetry(
                status = DownloadItem.Status.ERROR,
                isTorrent = false,
                isHls = false,
                isBlob = false,
                shown = "شهادة مش مقبولة",
                raw = null,
                url = "https://alnada-quran.vercel.app/latest.apk",
            ),
        )
    }

    @Test
    fun `nothing without a url, nothing that is not failed, nothing that is not a plain file`() {
        val base = DownloadItem.Status.ERROR
        assertFalse(PlatformRetry.shouldRetry(base, false, false, false, "شهادة", null, null))
        assertFalse(PlatformRetry.shouldRetry(base, false, false, false, "شهادة", null, "  "))
        assertFalse(
            PlatformRetry.shouldRetry(
                DownloadItem.Status.COMPLETE, false, false, false, "شهادة", null, "https://x/y.apk",
            ),
        )
        assertFalse(
            PlatformRetry.shouldRetry(base, true, false, false, "شهادة", null, "https://x/y.torrent"),
        )
        assertFalse(PlatformRetry.shouldRetry(base, false, true, false, "شهادة", null, "https://x/y.m3u8"))
    }
}
