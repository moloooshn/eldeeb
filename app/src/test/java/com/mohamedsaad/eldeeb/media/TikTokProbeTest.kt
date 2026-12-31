package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What decides whether a TikTok candidate becomes an option: the answer the CDN gives, not the
 * field it came from. A page or a refusal must never be offered as a file.
 */
class TikTokProbeTest {

    @Test
    fun aRealMediaAnswerIsAnOption() {
        val audio = TikTok.Probe(200, "video/mp4", 460_588)
        assertTrue(audio.isMedia)
        assertFalse(audio.isPage)
        assertTrue(TikTok.Probe(206, "audio/mpeg", 460_588).isMedia)
    }

    @Test
    fun theSitePageIsNotAnOption() {
        val page = TikTok.Probe(200, "text/html; charset=utf-8", 389_000)
        assertFalse(page.isMedia)
        assertTrue(page.isPage)
    }

    @Test
    fun aRefusalIsNotAnOptionEvenWhenItClaimsToBeMedia() {
        // The expired video URL answers 403 with "Content-Type: video/mp4" and a 511-byte body.
        val refused = TikTok.Probe(403, "video/mp4", 511)
        assertFalse(refused.isMedia)
        assertFalse(refused.isPage)
    }
}
