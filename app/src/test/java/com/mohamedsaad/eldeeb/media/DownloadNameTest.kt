package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNameTest {

    @Test
    fun theTitleBecomesTheName() {
        assertEquals(
            "فيديو حلو - صوت.m4a",
            DownloadName.forChoice("فيديو حلو", "m4a", audioOnly = true),
        )
        assertEquals("فيديو حلو.mp4", DownloadName.forChoice("فيديو حلو", "mp4", audioOnly = false))
    }

    @Test
    fun aTitleWithSlashesCannotBreakThePath() {
        val name = DownloadName.forChoice("a/b\\c:d*e?f\"g<h>i|j", "mp4", audioOnly = false)
        assertFalse(name.contains("/"))
        assertFalse(name.contains("\\"))
        assertFalse(name.contains(":"))
        assertEquals("a b c d e f g h i j.mp4", name)
    }

    @Test
    fun aMissingTitleStillGivesAUsableName() {
        assertEquals("صوت - صوت.m4a", DownloadName.forChoice(null, "m4a", audioOnly = true))
        assertEquals("فيديو.mp4", DownloadName.forChoice("   ", "mp4", audioOnly = false))
    }

    @Test
    fun aVeryLongTitleIsCutButKeepsItsExtension() {
        val name = DownloadName.forChoice("x".repeat(300), "mp4", audioOnly = false)
        assertTrue(name.endsWith(".mp4"))
        assertTrue(name.length <= 85)
    }

    @Test
    fun hashtagsAreNotPartOfTheName() {
        // His real title: «… ياحلو_يا_حلو #بدون_موسيقى #ادم #تصميمي #fyyy»
        val name = DownloadName.forChoice(
            "ياحلو يا حلو #بدون_موسيقى #ادم #تصميمي #fyyy #foryou",
            "m4a",
            audioOnly = true,
        )
        assertEquals("ياحلو يا حلو - صوت.m4a", name)
    }

    @Test
    fun aLongTitleIsCutToSomethingAFileManagerCanShow() {
        val name = DownloadName.forChoice("كلمة ".repeat(60), "mp4", audioOnly = false)
        assertTrue(name.length <= 65)
        assertTrue(name.endsWith(".mp4"))
    }
}
