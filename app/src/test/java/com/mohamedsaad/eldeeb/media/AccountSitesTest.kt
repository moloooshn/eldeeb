package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Facebook and Instagram are refused at the door, in one sentence, without a request.
 *
 * They were extracted before: Facebook's share links were followed hop by hop, and an Instagram
 * post was read for the one picture its public page carries. Both are gone by his decision -
 * Facebook serves the same JavaScript shell to anything that is not a real browser, and
 * Instagram wants a login the app will never hold.
 */
class AccountSitesTest : ArabicStringsTest() {

    @Test
    fun facebookLinksAreRecognisedInEveryShape() {
        assertTrue(VideoSites.needsAccount("https://fb.watch/abc123/"))
        assertTrue(VideoSites.needsAccount("https://www.facebook.com/share/v/abc123/"))
        assertTrue(VideoSites.needsAccount("https://m.facebook.com/watch/?v=123"))
        assertTrue(VideoSites.needsAccount("https://fb.me/abc"))
    }

    @Test
    fun instagramLinksAreRecognisedInEveryShape() {
        assertTrue(VideoSites.needsAccount("https://www.instagram.com/p/DabhebYjRO2/"))
        assertTrue(VideoSites.needsAccount("https://instagram.com/reel/DNLfsd1tMLG/"))
        assertTrue(VideoSites.needsAccount("https://instagr.am/x"))
    }

    @Test
    fun theSitesThatDoWorkAreNotCaughtByThis() {
        assertFalse(VideoSites.needsAccount("https://www.tiktok.com/@x/video/123"))
        assertFalse(VideoSites.needsAccount("https://youtu.be/abc"))
        assertFalse(VideoSites.needsAccount("https://example.com/video.mp4"))
        assertFalse(VideoSites.needsAccount(""))
    }

    @Test
    fun aLookalikeHostIsNotOneOfThem() {
        // The check is on the host, not on the text of the URL.
        assertFalse(VideoSites.needsAccount("https://notfacebook.com/watch"))
        assertFalse(VideoSites.needsAccount("https://facebook.com.evil.test/x"))
    }

    @Test
    fun theSentenceNamesTheSiteAndSaysAnAccountIsNeeded() {
        assertEquals(
            Strings.get(R.string.err_facebook_needs_account),
            VideoSites.accountMessage("https://www.facebook.com/watch/?v=1"),
        )
        assertEquals(
            Strings.get(R.string.err_instagram_needs_account),
            VideoSites.accountMessage("https://www.instagram.com/reel/abc/"),
        )
        assertNull(VideoSites.accountMessage("https://www.tiktok.com/@x/video/1"))
    }

    @Test
    fun neitherSentencePromisesThatItWillWork() {
        // The two things a person reads must not suggest the app can do it with a bit of help.
        val facebook = Strings.get(R.string.err_facebook_needs_account)
        val instagram = Strings.get(R.string.err_instagram_needs_account)
        for (text in listOf(facebook, instagram)) {
            assertTrue(text, text.contains("تسجيل دخول"))
            assertFalse("$text promises a workaround", text.contains("جرّب"))
        }
    }
}
