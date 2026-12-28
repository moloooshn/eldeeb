package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The name a second download of the same file gets.
 *
 * The bug: the app handed aria2 the same `out` name every time, so with `continue=true` aria2
 * found the old complete file and reported the new download finished on the spot - 100% on the
 * card, nothing new in the folder.
 */
class UniqueNameTest {

    private fun existing(vararg names: String): (String) -> Boolean {
        val set = names.toSet()
        return { it in set }
    }

    @Test
    fun aFreeNameIsLeftAlone() {
        assertEquals("app-play-release.apk", UniqueName.free("app-play-release.apk", existing()))
    }

    @Test
    fun aTakenNameGetsTheNextNumber() {
        assertEquals("app-play-release (1).apk", UniqueName.free("app-play-release.apk", existing("app-play-release.apk")))
        assertEquals(
            "app-play-release (2).apk",
            UniqueName.free("app-play-release.apk", existing("app-play-release.apk", "app-play-release (1).apk")),
        )
    }

    @Test
    fun aNameThatAlreadyHasANumberKeepsCounting() {
        // "app (1).apk" on disk must become "app (2).apk", never "app (1) (1).apk".
        assertEquals("app (2).apk", UniqueName.free("app (1).apk", existing("app (1).apk")))
    }

    @Test
    fun aNameWithNoExtensionStillWorks() {
        assertEquals("video (1)", UniqueName.free("video", existing("video")))
    }

    @Test
    fun aDottedNameIsNotMistakenForAnExtension() {
        assertEquals(".hidden (1)", UniqueName.free(".hidden", existing(".hidden")))
    }

    /**
     * The case Mo hit, end to end at the file-system level: two downloads of the same name into
     * one folder are two files, with their own bytes, and neither overwrites the other.
     */
    @Test
    fun twoDownloadsOfTheSameNameLandAsTwoFiles() {
        val dir = Files.createTempDirectory("eldeeb-names").toFile()
        val first = "app-play-release.apk"
        val firstBytes = ByteArray(4_096) { 1 }
        File(dir, UniqueName.free(dir, first)).writeBytes(firstBytes)

        val second = UniqueName.free(dir, first)
        val secondBytes = ByteArray(8_192) { 2 }
        File(dir, second).writeBytes(secondBytes)

        val files = dir.listFiles().orEmpty().sortedBy { it.name }
        assertEquals("two files, not one", 2, files.size)
        assertEquals(listOf("app-play-release (1).apk", "app-play-release.apk"), files.map { it.name })
        assertEquals("the first file is untouched", 4_096L, files.first { it.name == first }.length())
        assertEquals("the second has its own bytes", 8_192L, files.first { it.name == second }.length())
    }

    @Test
    fun theFolderItselfIsUsedWhenNoListIsGiven() {
        val dir = Files.createTempDirectory("eldeeb-names2").toFile()
        assertTrue(UniqueName.free(dir, "file.zip") == "file.zip")
        File(dir, "file.zip").writeText("x")
        assertEquals("file (1).zip", UniqueName.free(dir, "file.zip"))
    }
}
