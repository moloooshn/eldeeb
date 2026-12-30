package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shape below is what TikTok's page actually returned when fetched with a mobile user
 * agent: escaped slashes, playAddr at the top level, the sound inside the music object.
 */
class TikTokTest : ArabicStringsTest() {

    private val page = """
        {"itemInfo":{"itemStruct":{"desc":"اول فيديو","video":{"playAddr":"https:\u002F\u002Fv16-webapp-prime.us.tiktok.com\/video\/tos\/abc.mp4",
        "downloadAddr":"https:\u002F\u002Fv16-webapp-prime.us.tiktok.com\/video\/tos\/abc-marked.mp4"},
        "music":{"id":"7300","title":"الصوت الأصلي","playUrl":"https:\u002F\u002Fv19.tiktokcdn-us.com\/music\/sound.mp4"}}}}
    """.trimIndent()

    @Test
    fun theCleanVideoAndTheSoundAreBothFound() {
        val parsed = TikTok.parse(page)!!
        assertEquals("https://v16-webapp-prime.us.tiktok.com/video/tos/abc.mp4", parsed.videoUrl)
        assertEquals("https://v19.tiktokcdn-us.com/music/sound.mp4", parsed.audioUrl)
        assertEquals("اول فيديو", parsed.title)
    }

    /** No caption: the author's name is the only name on the page that means anything. */
    @Test
    fun aPostWithNoCaptionIsNamedAfterItsAuthor() {
        val noCaption = """{"itemInfo":{"itemStruct":{"author":{"uniqueId":"ahmed_3"},"video":{"playAddr":"https:\u002F\u002Fexample.com\/v.mp4"}}}}"""
        val parsed = TikTok.parse(noCaption)!!
        assertEquals("ahmed_3", parsed.title)
    }

    @Test
    fun theSoundIsTheOneInsideTheMusicObject() {
        val other = """{"playUrl":"https:\u002F\u002Fexample.com\/wrong.mp4","music":{"playUrl":"https:\u002F\u002Fexample.com\/right.mp4"},"playAddr":"https:\u002F\u002Fexample.com\/v.mp4"}"""
        val parsed = TikTok.parse(other)!!
        assertEquals("https://example.com/right.mp4", parsed.audioUrl)
    }

    @Test
    fun aPageWithoutAVideoIsNotAPage() {
        assertNull(TikTok.parse("""{"itemInfo":{}}"""))
        assertNull(TikTok.parse("<html>nothing here</html>"))
    }

    @Test
    fun onlyTikTokHostsAreTikTok() {
        assertTrue(TikTok.isTikTok("https://www.tiktok.com/@user/video/1"))
        assertTrue(TikTok.isTikTok("https://vt.tiktok.com/ZSGGsVk8V/"))
        assertFalse(TikTok.isTikTok("https://not-tiktok.com/x"))
        assertFalse(TikTok.isTikTok("https://instagram.com/reel/x"))
    }

    /**
     * Mo: «بحمل فيديو من تيك توك حمل صورة بس وظاهر تحميل صورة بدل فيديو».
     *
     * A video post's page carries its cover image too, and the cover is served under the same
     * photomode template the gallery uses. So the presence of an image must not make a video
     * look like a photo post; the absence of a playable stream must.
     */
    @Test
    fun aVideoPostWithACoverImageIsStillAVideo() {
        val withCover = """
            {"itemInfo":{"itemStruct":{"desc":"فيديو","video":{"playAddr":"https:\u002F\u002Fv16.tiktokcdn.com\/video\/abc.mp4"},
            "imagePost":{"images":[{"imageURL":{"urlList":["https:\u002F\u002Fp16-sign.tiktokcdn.com\/cover\~tplv-photomode-image.jpeg?x=1"]}}]}}}}
        """.trimIndent()
        assertNotNull("the video is on the page", TikTok.parse(withCover))
        assertFalse("a page with a playable stream is not a photo post", TikTok.isPhotoPost(withCover))
        assertFalse(TikTok.looksLikePhotoPost("https://www.tiktok.com/@a/video/7300"))
    }

    @Test
    fun aPhotoPostWithNoStreamIsImages() {
        val photos = """
            {"itemInfo":{"itemStruct":{"desc":"صور","imagePost":{"images":[
            {"imageURL":{"urlList":["https:\u002F\u002Fp16-sign.tiktokcdn.com\/a\~tplv-photomode-image.jpeg?x=1"]}},
            {"imageURL":{"urlList":["https:\u002F\u002Fp16-sign.tiktokcdn.com\/b\~tplv-photomode-image.jpeg?x=2"]}}]}}}}
        """.trimIndent()
        assertNull(TikTok.parse(photos))
        assertTrue(TikTok.isPhotoPost(photos))
        assertEquals(2, TikTok.parsePhoto(photos)!!.images.size)
    }
}
