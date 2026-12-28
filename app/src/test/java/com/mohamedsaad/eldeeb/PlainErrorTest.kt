package com.mohamedsaad.eldeeb

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.engine.Aria2Exception
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rule this file guards: nothing a machine wrote - an aria2 code, an English message, a
 * page's JavaScript error - reaches the screen. Every answer is an Arabic sentence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG")
class PlainErrorTest {

    /** The sentences live in resources now, so the tests need the app context to read them. */
    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        Strings.init(context)
    }

    @Test
    fun aria2CodesBecomeSentences() {
        assertEquals(PlainError.TIMEOUT, PlainError.forAria2(2))
        assertEquals(PlainError.NOT_FOUND, PlainError.forAria2(3))
        assertEquals(PlainError.NETWORK, PlainError.forAria2(6))
        assertEquals(PlainError.NO_SPACE, PlainError.forAria2(9))
        assertEquals(PlainError.NO_HOST, PlainError.forAria2(19))
        assertEquals(PlainError.SERVER_BUSY, PlainError.forAria2(29))
    }

    @Test
    fun onlyARealHandshakeComplaintCountsAsTls() {
        // What the retry keys on. A certificate or handshake complaint is a TLS failure...
        assertTrue(PlainError.isTlsFailure("aria2 1: SSL/TLS handshake failure: unable to get local issuer certificate"))
        assertTrue(PlainError.isTlsFailure("error occurred while processing the certificate"))
        // ...while a URL, a host name or an unrelated word containing those letters is not,
        // so a plain network failure never gets described as a bad certificate.
        assertEquals(false, PlainError.isTlsFailure("Failed to connect to store4.gofile.io: connection reset"))
        assertEquals(false, PlainError.isTlsFailure("https://example.com/ssl-guide.zip"))
        assertEquals(false, PlainError.isTlsFailure(null))
    }

    @Test
    fun englishMessagesAreRead() {
        assertEquals(PlainError.TIMEOUT, PlainError.forText("Timeout."))
        assertEquals(PlainError.NETWORK, PlainError.forText("Could not connect to server"))
        assertEquals(PlainError.REFUSED, PlainError.forText("The response status is not successful. status=403"))
        assertEquals(PlainError.NEEDS_SIGN_IN, PlainError.forText("HTTP/1.1 401 Unauthorized"))
        assertEquals(PlainError.NO_SPACE, PlainError.forText("Not enough disk space"))
        assertEquals(PlainError.NO_HOST, PlainError.forText("Name resolution for host failed"))
    }

    @Test
    fun aria2ExceptionIsAnsweredByItsCode() {
        val error = Aria2Exception(9, "not enough disk space")
        assertEquals(PlainError.NO_SPACE, PlainError.forThrowable(error))
    }

    @Test
    fun ourOwnArabicPassesThrough() {
        val ours = "اللينك لازم يبدأ بـ http أو https أو magnet"
        assertEquals(ours, PlainError.forThrowable(IllegalArgumentException(ours)))
    }

    @Test
    fun nothingEnglishEverSurvives() {
        val samples = listOf(
            "Timeout.",
            "Could not connect to server",
            "HTTP/1.1 403 Forbidden",
            "aria2 2: timeout",
            "QuotaExceededError: The quota has been exceeded.",
            "java.io.FileNotFoundException: /storage/emulated/0/x (Permission denied)",
            "",
        )
        samples.forEach { sample ->
            val text = PlainError.forThrowable(RuntimeException(sample))
            assertTrue("English leaked for <$sample>: $text", PlainError.isArabic(text))
        }
        assertTrue(PlainError.isArabic(PlainError.forThrowable(null)))
    }
}
