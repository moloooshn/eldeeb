package com.mohamedsaad.eldeeb.engine

import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import kotlin.random.Random

/**
 * A blob that arrives short must fail loudly. This is the rule that decides it, tested without
 * Android so it runs everywhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG")
class BlobDownloadTest {

    @Before
    fun initStrings() {
        Strings.init(ApplicationProvider.getApplicationContext())
    }


    private val chunk = 64 * 1024

    @Test
    fun aShortFileIsRefusedAndAWholeOneIsNot() {
        val dir = createTempDir()
        val src = Random(11).nextBytes(chunk * 2)
        val blob = BlobDownload("blob-1", "f.bin", dir, src.size.toLong(), chunk)

        assertTrue(blob.sink.accept(0, Base64.getEncoder().encodeToString(src.copyOfRange(0, chunk))))
        val short = blob.shortFileError()
        assertNotNull(short)
        assertTrue(short!!.contains("ناقص"))

        assertTrue(blob.sink.accept(1, Base64.getEncoder().encodeToString(src.copyOfRange(chunk, src.size))))
        assertNull(blob.shortFileError())

        val out = blob.sink.finish()
        assertNotNull(out)
        assertTrue(out!!.readBytes().contentEquals(src))
        dir.deleteRecursively()
    }

    @Test
    fun theRowIsMarkedAsABlobSoPauseCanBeRefused() {
        val dir = createTempDir()
        val blob = BlobDownload("blob-2", "g.bin", dir, 1000L, chunk)
        val item = blob.item()
        assertTrue(item.isBlob)
        assertTrue(item.name == "g.bin")
        dir.deleteRecursively()
    }
}
