package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNameTest : ArabicStringsTest() {

    @Test
    fun theTitleBecomesTheName() {
        assertEquals("فيديو حلو.m4a", DownloadName.forChoice("فيديو حلو", "m4a", audioOnly = true))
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
        assertEquals("صوت.m4a", DownloadName.forChoice(null, "m4a", audioOnly = true))
        assertEquals("فيديو.mp4", DownloadName.forChoice("   ", "mp4", audioOnly = false))
    }

    @Test
    fun aVeryLongTitleIsCutButKeepsItsExtension() {
        val name = DownloadName.forChoice("x".repeat(300), "mp4", audioOnly = false)
        assertTrue(name.endsWith(".mp4"))
        assertTrue(name.length <= 85)
    }


    /** A sound that carries no title of its own is not called "صوت - صوت" any more. */
    @Test
    fun aSoundWithNoTitleIsNotNamedAfterItsKindTwice() {
        assertEquals("صوت.m4a", DownloadName.forChoice("صوت", "m4a", audioOnly = true))
    }

    /** The author's name is a name; the media kind is not. */
    @Test
    fun anAuthorNameIsAUsableName() {
        assertEquals("ahmed_3.m4a", DownloadName.forChoice("ahmed_3", "m4a", audioOnly = true))
    }

    /** Control characters print as nothing: they must not reach the file system. */
    @Test
    fun controlCharactersAreStripped() {
        val name = DownloadName.forChoice("a\u0007b\u0000c\u009Fd", "mp4", audioOnly = false)
        assertEquals("a b c d.mp4", name)
    }

    @Test
    fun hashtagsAreNotPartOfTheName() {
        // His real title: «… ياحلو_يا_حلو #بدون_موسيقى #ادم #تصميمي #fyyy»
        val name = DownloadName.forChoice(
            "ياحلو يا حلو #بدون_موسيقى #ادم #تصميمي #fyyy #foryou",
            "m4a",
            audioOnly = true,
        )
        assertEquals("ياحلو يا حلو.m4a", name)
    }

    @Test
    fun aLongTitleIsCutToSomethingAFileManagerCanShow() {
        val name = DownloadName.forChoice("كلمة ".repeat(60), "mp4", audioOnly = false)
        assertTrue(name.length <= 65)
        assertTrue(name.endsWith(".mp4"))
        // Cut at a word: what is left before the extension is a whole word, not a stub.
        val base = name.removeSuffix(".mp4")
        assertTrue(base == "كلمة" || base.endsWith("كلمة"))
    }
}
