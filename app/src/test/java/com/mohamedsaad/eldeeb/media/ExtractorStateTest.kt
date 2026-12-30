package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class ExtractorStateTest : ArabicStringsTest() {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun fakePython() {
        File(Extractor.pythonDir(context), "usr").mkdirs()
    }

    private fun fakeBinary(bytes: Int = 4096) {
        val binary = Extractor.binary(context)
        binary.parentFile?.mkdirs()
        binary.writeBytes(ByteArray(bytes))
    }

    @Test
    fun aWorkingBundledExtractorWithNoRecordedVersionSaysItIsReady() {
        fakePython()
        fakeBinary()
        val state = Extractor.state(context, version = null)
        assertTrue(state.ready)
        assertEquals("جاهز · النسخة اللي جوه التطبيق", state.label)
    }

    @Test
    fun aRecordedVersionIsShownAsItIs() {
        fakePython()
        fakeBinary()
        assertEquals("2024.11.18", Extractor.state(context, "2024.11.18").label)
    }

    @Test
    fun aMissingBinaryIsPutBackFromThePackage() {
        fakePython()
        Extractor.binary(context).deleteRecursively()
        val repaired = Extractor.repair(context)
        assertTrue("repair ran", repaired)
        val binary = Extractor.binary(context)
        assertTrue("payload copied", binary.exists())
        assertTrue("payload size ${binary.length()}", binary.length() > 1_000_000)
        assertTrue(Extractor.state(context, null, repaired).binary)
    }

    @Test
    fun aMissingPythonFolderIsReportedNotHidden() {
        fakeBinary()
        File(Extractor.pythonDir(context), "usr").deleteRecursively()
        val state = Extractor.state(context, version = null)
        assertFalse(state.ready)
        assertTrue(state.label, state.label.startsWith("فشل"))
        assertTrue(state.label, state.label.contains("بايثون"))
    }
}
