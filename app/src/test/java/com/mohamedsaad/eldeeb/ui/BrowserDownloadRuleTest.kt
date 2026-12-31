package com.mohamedsaad.eldeeb.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The interception rule has to be narrow. A file host's /download/ path is a file; everything
 * else is left to the WebView, because hijacking ordinary navigation is worse than missing a
 * download.
 */
class BrowserDownloadRuleTest {

    @Test
    fun aGofileStoreLinkIsAFile() {
        assertTrue(
            isFileHostDownload(
                "https://store1.gofile.io/download/web/b1ae97d4-106c-4b0f-a147-2fee7551f5a7/alnada-3.3.12-play.apk",
            ),
        )
        assertTrue(isFileHostDownload("https://store-eu.gofile.io/download/web/x/y.zip"))
        assertTrue(isFileHostDownload("https://gofile.io/download/abc/file.apk"))
    }

    @Test
    fun theContentPageItselfIsNotAFile() {
        assertFalse(isFileHostDownload("https://gofile.io/d/IYSyAiLX"))
        assertFalse(isFileHostDownload("https://gofile.io/"))
        assertFalse(isFileHostDownload("https://gofile.io/d/IYSyAiLX?fbclid=1"))
    }

    @Test
    fun otherSitesAreLeftToTheWebView() {
        assertFalse(isFileHostDownload("https://example.com/download/file.zip"))
        assertFalse(isFileHostDownload("https://example.com/report.pdf"))
        assertFalse(isFileHostDownload("https://notgofile.io/download/x/y.apk"))
    }

    @Test
    fun aPopupPointingAtAFileIsTreatedAsADownload() {
        assertTrue(looksLikeFileUrl("https://cdn.example/files/setup.apk"))
        assertTrue(looksLikeFileUrl("https://cdn.example/movie.mkv?token=abc"))
        assertTrue(looksLikeFileUrl("https://cdn.example/archive.ZIP"))
        assertFalse(looksLikeFileUrl("https://cdn.example/article.html"))
        assertFalse(looksLikeFileUrl("https://cdn.example/"))
        assertFalse(looksLikeFileUrl("blob:https://example.com/1234"))
        assertFalse(looksLikeFileUrl("javascript:void(0)"))
    }

    @Test
    fun otherSchemesAndJunkAreRefused() {
        assertFalse(isFileHostDownload("magnet:?xt=urn:btih:abc"))
        assertFalse(isFileHostDownload("javascript:alert(1)"))
        assertFalse(isFileHostDownload("intent://x#Intent;end"))
        assertFalse(isFileHostDownload(""))
        assertFalse(isFileHostDownload("not a url"))
    }
}
