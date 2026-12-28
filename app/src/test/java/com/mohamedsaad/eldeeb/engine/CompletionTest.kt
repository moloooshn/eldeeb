package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Complete" has to mean a file is there, at the right size.
 *
 * The failure this holds down: a row that reached 100% and then had nothing behind it - the
 * person was told the download was done and the file was not on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG")
class CompletionTest {

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        Strings.init(context)
    }


    private fun tempDir(): File = Files.createTempDirectory("eldeeb-complete").toFile()

    @Test
    fun aFileThatIsThereAndTheRightSizeIsFine() {
        val dir = tempDir()
        File(dir, "app-play-release.apk").writeBytes(ByteArray(1_024))
        assertNull(Completion.problem(dir, "app-play-release.apk", 1_024))
    }

    @Test
    fun aMissingFileSaysSoInArabic() {
        val dir = tempDir()
        val problem = Completion.problem(dir, "app-play-release.apk", 1_024)
        assertNotNull("a missing file must not pass as complete", problem)
        assertTrue(problem!!, problem.contains("مش موجود"))
    }

    @Test
    fun anEmptyFileIsAFailure() {
        val dir = tempDir()
        File(dir, "empty.apk").writeBytes(ByteArray(0))
        val problem = Completion.problem(dir, "empty.apk", 0)
        assertNotNull(problem)
        assertTrue(problem!!, problem.contains("فاضي"))
    }

    @Test
    fun aShortFileIsAFailureWithBothNumbers() {
        val dir = tempDir()
        File(dir, "short.apk").writeBytes(ByteArray(512 * 1024))
        val problem = Completion.problem(dir, "short.apk", 2L * 1024 * 1024)
        assertNotNull("a file smaller than the transfer promised is not complete", problem)
        assertTrue(problem!!, problem.contains("ناقص"))
        assertTrue(problem, problem.contains("2.0"))
    }

    @Test
    fun anUnknownTotalStillChecksTheFileExists() {
        // aria2 does not always know the size up front; the file still has to be there.
        val dir = tempDir()
        assertNotNull(Completion.problem(dir, "x.bin", 0))
        File(dir, "x.bin").writeBytes(ByteArray(10))
        assertNull(Completion.problem(dir, "x.bin", 0))
    }

    @Test
    fun theMessageIsForThePersonNotTheLog() {
        val dir = tempDir()
        val problem = Completion.problem(dir, "gone.apk", 100)
        assertEquals(
            "التحميل خلص بس الملف مش موجود على الموبايل. جرّب تنزّله تاني.",
            problem,
        )
    }
}
