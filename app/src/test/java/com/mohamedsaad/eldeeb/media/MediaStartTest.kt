package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The decision that broke once: a post's gallery is a gallery, whichever screen asks for it.
 *
 * The paste sheet used to be the only caller that looked at [MediaChoice.gallery]; the share
 * sheet handed `choice.url` - the post's first image - straight to the engine, so a post shared
 * from TikTok saved one picture out of twenty. These tests hold the decision where both callers
 * now take it from.
 */
class MediaStartTest : ArabicStringsTest() {

    private fun image(url: String, index: Int) = MediaChoice(
        kind = MediaChoice.Kind.IMAGE,
        formatId = "tt-photos-$index",
        ext = "jpg",
        label = "صورة $index",
        sizeBytes = -1L,
        url = url,
        headers = mapOf("Referer" to "https://www.tiktok.com/"),
        enabled = true,
        reason = null,
    )

    private fun photoPost(images: Int): MediaChoice {
        val urls = (1..images).map { "https://cdn.example/p$it.jpg" }
        return MediaChoice(
            kind = MediaChoice.Kind.IMAGE,
            formatId = "tt-photos",
            ext = "jpg",
            label = "كل الصور · $images صور",
            sizeBytes = -1L,
            url = urls.first(),
            headers = mapOf("Referer" to "https://www.tiktok.com/"),
            enabled = true,
            reason = null,
            gallery = urls,
        )
    }

    @Test
    fun aPhotoPostIsEveryPictureInIt() {
        val choice = photoPost(14)
        val plan = MediaStart.plan(choice, "منشور تيك توك")
        assertTrue("a gallery row plans a gallery, not one file", plan is MediaStart.Plan.Gallery)
        val gallery = plan as MediaStart.Plan.Gallery
        assertEquals("every picture, in the post's order", choice.gallery, gallery.urls)
        assertEquals(14, gallery.urls.size)
        assertEquals("jpg", gallery.ext)
        assertEquals("منشور تيك توك", gallery.base)
    }

    @Test
    fun aSingleRowIsStillOneFile() {
        val video = MediaChoice(
            kind = MediaChoice.Kind.VIDEO,
            formatId = "tt-video",
            ext = "mp4",
            label = "الفيديو",
            sizeBytes = 1_000_000L,
            url = "https://cdn.example/v.mp4",
            headers = emptyMap(),
            enabled = true,
            reason = null,
        )
        val plan = MediaStart.plan(video, "فيديو تيك توك")
        assertTrue(plan is MediaStart.Plan.Direct)
        assertEquals("https://cdn.example/v.mp4", (plan as MediaStart.Plan.Direct).url)
        assertEquals("فيديو تيك توك.mp4", plan.name)
    }

    @Test
    fun aLoneImageWithoutAGalleryIsOneFile() {
        val plan = MediaStart.plan(image("https://cdn.example/one.jpg", 1), "منشور")
        assertTrue(plan is MediaStart.Plan.Direct)
        assertEquals("https://cdn.example/one.jpg", (plan as MediaStart.Plan.Direct).url)
    }

    @Test
    fun theRowSaysWhatItActuallyIs() {
        // The share sheet used to label every non-audio row «فيديو», so a photo post offered
        // its pictures under the word video.
        val images = MediaStart.noteFor(MediaChoice.Kind.IMAGE)
        assertTrue(images, images.contains("صور"))
        assertFalse(images, images.contains("فيديو"))
        assertTrue(MediaStart.noteFor(MediaChoice.Kind.VIDEO).contains("فيديو"))
        assertTrue(MediaStart.noteFor(MediaChoice.Kind.AUDIO).contains("صوت"))
    }

    /**
     * The share sheet must not go round the decision again. This is the actual regression: the
     * call there was `addDirect(choice.url)`, which is the first picture by construction.
     */
    @Test
    fun theShareSheetStartsThroughTheSharedDecision() {
        val source = listOf(
            File("src/main/java/com/mohamedsaad/eldeeb/ui/ShareOverlay.kt"),
            File("app/src/main/java/com/mohamedsaad/eldeeb/ui/ShareOverlay.kt"),
        ).firstOrNull { it.isFile }
        assertTrue("ShareOverlay.kt is readable from the test", source != null)
        val text = source!!.readText()
        assertTrue(
            "the share sheet starts downloads through MediaStart",
            text.contains("MediaStart.start("),
        )
        assertFalse(
            "the share sheet must not call the engine directly - that is how a gallery became one image",
            text.contains("addDirect("),
        )
    }
}
