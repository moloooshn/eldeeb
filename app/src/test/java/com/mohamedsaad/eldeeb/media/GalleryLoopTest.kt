package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One bad picture must not end the post.
 *
 * The loop used to close each picture outside any guard, so a throw on the first one ended the
 * whole run: twenty pictures became one, and nothing was reported. This is the test that pins
 * the shape down.
 */
class GalleryLoopTest {

    @Test
    fun aFailingPictureDoesNotStopTheRest() {
        val urls = (1..14).map { "https://cdn.example/$it.jpg" }
        var attempted = 0
        val (saved, failures) = GalleryDownloader.forEachSafely(urls) { index, _ ->
            attempted++
            if (index == 0) throw IllegalStateException("first one broke")
            "p-$index"
        }
        assertEquals("every picture was attempted", 14, attempted)
        assertEquals("thirteen saved", 13, saved)
        assertEquals("one failed", 1, failures.size)
    }

    @Test
    fun aCleanRunSavesAllOfThem() {
        val urls = (1..20).map { "https://cdn.example/$it.jpg" }
        val (saved, failures) = GalleryDownloader.forEachSafely(urls) { index, _ -> "p-$index" }
        assertEquals(20, saved)
        assertEquals(0, failures.size)
    }
}
