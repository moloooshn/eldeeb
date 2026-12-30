package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ResolveDiagnosticsTest : ArabicStringsTest() {

    @Test
    fun aNetworkFailureIsRetryable() {
        assertTrue(UnknownHostException("tiktok.com").isNetwork())
        assertTrue(SocketTimeoutException("timeout").isNetwork())
        assertTrue(SSLHandshakeException("handshake").isNetwork())
        assertTrue(IOException("connection reset").isNetwork())
        assertTrue(RuntimeException("yt-dlp failed", IOException("reset")).isNetwork())
    }

    @Test
    fun aPageWithNothingInItIsNotRetried() {
        assertFalse(IllegalStateException(ResolveError.NOT_A_MEDIA).isNetwork())
        assertFalse(RuntimeException("مفيش صيغة متاحة للفيديو ده").isNetwork())
        assertFalse(null.isNetwork())
    }

    @Test
    fun theDetailNamesTheClassTheMessageAndTheAttempts() {
        val first = UnknownHostException("Unable to resolve host \"www.tiktok.com\"")
        val retry = SocketTimeoutException("Read timed out")
        val failure = ResolveFailure(
            url = "https://www.tiktok.com/@x/video/1",
            extractor = "2024.11.18",
            attempts = listOf("first" to first, "retry" to retry),
        )
        val detail = failure.detail
        assertTrue(detail, detail.contains("java.net.UnknownHostException"))
        assertTrue(detail, detail.contains("Unable to resolve host"))
        assertTrue(detail, detail.contains("java.net.SocketTimeoutException"))
        assertTrue(detail, detail.contains("Read timed out"))
        assertTrue(detail, detail.contains("yt-dlp: 2024.11.18"))
        assertTrue(detail, detail.contains("first:"))
        assertTrue(detail, detail.contains("retry:"))
        assertTrue(failure.primary is UnknownHostException)
        assertTrue(ResolveError.message(failure.primary) == ResolveError.NETWORK)
    }

    @Test
    fun aMissingExtractorVersionSaysSoRatherThanLookingEmpty() {
        val detail = ResolveFailure(
            url = "https://www.facebook.com/watch/?v=1",
            extractor = null,
            attempts = listOf("first" to IllegalStateException("instance not initialized")),
        ).detail
        assertTrue(detail, detail.contains("yt-dlp: unknown"))
    }
}
