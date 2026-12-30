package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A TikTok photo post has to be told apart from a video before the app gives up on it, so the
 * answer is "ده منشور صور" instead of the extractor's "Unsupported URL".
 */
class TikTokPhotoTest : ArabicStringsTest() {

    @Test
    fun aPhotoPostIsRecognisedFromItsPage() {
        val html = """{"itemInfo":{"itemStruct":{"imagePost":{"images":[
            {"imageURL":{"urlList":["https://p16.tiktokcdn.com/a.jpeg"]}}]}}}}"""
        assertTrue(TikTok.looksLikePhotoPost(html))
    }

    @Test
    fun aVideoPageIsNotAPhotoPost() {
        val html = """{"itemInfo":{"itemStruct":{"video":{"playAddr":"https://v16.tiktokcdn.com/x.mp4"}}}}"""
        assertFalse(TikTok.looksLikePhotoPost(html))
    }


    /**
     * The real page of one of Mo's photo posts, saved as a fixture: the parser has to pull
     * every image out of it, not just the first, or a gallery downloads as one picture.
     */
    @Test
    fun everyImageInThePostIsFound() {
        val html = javaClass.classLoader!!.getResourceAsStream("tiktok-photo.html")!!
            .bufferedReader().readText()
        val photo = TikTok.parsePhoto(html)
        assertNotNull("photo post parsed", photo)
        assertTrue("more than one image", photo!!.images.size > 1)
        // The page lists its first image three times, from two mirror hosts. Seven pictures
        // are in this post, and seven is what the queue must download.
        assertEquals("seven images in this post", 7, photo.images.size)
        assertTrue("all are https", photo.images.all { it.startsWith("https://") })
        assertTrue("no image repeats", photo.images.distinct().size == photo.images.size)
        assertNotNull("the post names itself", photo.title)
    }


    /**
     * The post that downloaded as one picture: fifteen images, and the sound and video blocks
     * listed before them. The parser has to follow the images array by its brackets, not stop
     * at the next brace it meets.
     */
    @Test
    fun aLongPostKeepsEveryImage() {
        val html = javaClass.classLoader!!.getResourceAsStream("tiktok-photo-many.html")!!
            .bufferedReader().readText()
        val photo = TikTok.parsePhoto(html)
        assertNotNull("photo post parsed", photo)
        assertEquals("fifteen images", 15, photo!!.images.size)
        assertEquals("no duplicates", 15, photo.images.distinct().size)
        assertNotNull("the sound is found too", photo.audioUrl)
    }

    @Test
    fun theMessageSaysWhatTheLinkActuallyIs() {
        assertTrue(ResolveError.PHOTO_POST.contains("منشور صور"))
        assertFalse(ResolveError.PHOTO_POST.contains("Unsupported"))
    }
}
