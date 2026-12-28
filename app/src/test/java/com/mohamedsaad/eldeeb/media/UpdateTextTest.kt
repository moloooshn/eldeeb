package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** No enum, no English and no stack text may reach the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG")
class UpdateTextTest {

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        Strings.init(context)
    }


    @Test
    fun theUpdaterEnumsBecomeArabic() {
        assertEquals(UpdateText.UP_TO_DATE, UpdateText.forResult("ALREADY_UP_TO_DATE", "2026.12.12"))
        assertTrue(UpdateText.forResult("UPDATED", "2026.12.12").contains("2026.12.12"))
        assertTrue(UpdateText.forResult("SOMETHING_NEW", null).contains("المستخرج"))
        assertFalse(UpdateText.forResult("ALREADY_UP_TO_DATE", null).contains("ALREADY"))
    }

    @Test
    fun failuresSayWhyInArabic() {
        assertTrue(UpdateText.forFailure(UnknownHostException("x")).contains("نت"))
        assertTrue(UpdateText.forFailure(RuntimeException("no space left on device")).contains("مساحة"))
        assertTrue(UpdateText.forFailure(RuntimeException("boom")).contains("ماحصلش"))
    }

    @Test
    fun currentIsRecognised() {
        assertTrue(UpdateText.isCurrent("ALREADY_UP_TO_DATE"))
        assertTrue(UpdateText.isCurrent("updated"))
        assertFalse(UpdateText.isCurrent("failed"))
    }
}
