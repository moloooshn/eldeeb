package com.mohamedsaad.eldeeb

import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** For tests that compare Arabic sentences: loads the real resources in Arabic. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG", application = android.app.Application::class)
abstract class ArabicStringsTest {
    @Before
    fun initStrings() {
        Strings.init(ApplicationProvider.getApplicationContext())
    }
}
