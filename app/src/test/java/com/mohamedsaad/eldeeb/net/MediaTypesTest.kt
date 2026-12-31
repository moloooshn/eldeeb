package com.mohamedsaad.eldeeb.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mo's rule: sound, pictures, video, music - plus zip and apk, which he allowed by name.
 * Nothing else gets downloaded, and a page wearing a .mp4 name is still a page.
 */
class MediaTypesTest {

    @Test
    fun theAllowedListPasses() {
        listOf(
            "https://cdn.site/song.mp3", "https://cdn.site/track.m4a", "https://cdn.site/a.flac",
            "https://cdn.site/pic.jpg", "https://cdn.site/pic.webp", "https://cdn.site/pic.gif",
            "https://cdn.site/film.mp4", "https://cdn.site/film.mkv", "https://cdn.site/film.webm",
            "https://cdn.site/stream.m3u8", "https://cdn.site/seg.ts",
            "https://site/app.apk", "https://site/pack.zip",
        ).forEach { assertTrue(it, MediaTypes.isAllowed(it)) }
        assertTrue(MediaTypes.isAllowed("magnet:?xt=urn:btih:abc"))
    }

    @Test
    fun pagesAndDocumentsAreRefused() {
        listOf(
            "https://site/page", "https://site/index.html", "https://site/watch.php",
            "https://site/doc.pdf", "https://site/data.json", "https://site/feed.xml",
            "https://site/report.docx", "https://site/old.rar", "https://site/setup.exe",
            "https://site/photo.7z",
        ).forEach { assertFalse(it, MediaTypes.isAllowed(it)) }
    }

    @Test
    fun theServersAnswerSettlesIt() {
        // No extension, but the server says what it is.
        assertTrue(MediaTypes.isAllowed("https://cdn.site/stream/8f3a", "video/mp4"))
        assertTrue(MediaTypes.isAllowed("https://cdn.site/audio/9c1", "audio/mpeg; charset=binary"))
        assertTrue(MediaTypes.isAllowed("https://cdn.site/dl/77", "image/jpeg"))
        // A page wearing a video's name is a page.
        assertFalse(MediaTypes.isAllowed("https://site/movie.mp4", "text/html; charset=utf-8"))
        // A media file behind a script's name is still media: the server is what arrives.
        assertTrue(MediaTypes.isAllowed("https://site/play.php", "video/mp4"))
        // Nothing establishes it: refused rather than guessed.
        assertFalse(MediaTypes.isAllowed("https://site/download/123"))
        assertFalse(MediaTypes.isAllowed("https://site/x", "application/octet-stream"))
    }
}
