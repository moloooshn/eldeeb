package com.mohamedsaad.eldeeb.engine

import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The bug this guards: TikTok's media URL ends in "/", so aria2 saved a real audio file as
 * "index.html" and the row said complete. The bytes decide, never the name.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG")
class ContentSniffTest {

    @Before
    fun initStrings() {
        Strings.init(ApplicationProvider.getApplicationContext())
    }


    @Test
    fun aPageIsAPageWhateverTheNameSays() {
        assertEquals(ContentSniff.PAGE, ContentSniff.reason("<!DOCTYPE html><html lang=\"ar\">"))
        assertEquals(ContentSniff.PAGE, ContentSniff.reason("\n  <html><head>"))
        assertEquals(ContentSniff.PAGE, ContentSniff.reason("<head><meta charset=utf-8>"))
        assertEquals(ContentSniff.DATA, ContentSniff.reason("{\"status\":\"error\"}"))
        assertEquals(ContentSniff.DATA, ContentSniff.reason("[1,2,3]"))
    }

    @Test
    fun aRealMediaFileIsLeftAlone() {
        // The first bytes of the actual TikTok sound: an MP4/ID3 container, not a page.
        assertNull(ContentSniff.reason("ID3\u0004YTXXXmajor_brandisom"))
        assertNull(ContentSniff.reason("\u0000\u0000\u0000\u0018ftypisom"))
        assertNull(ContentSniff.reason("PK\u0003\u0004"))
        assertNull(ContentSniff.reason(""))
    }
}
