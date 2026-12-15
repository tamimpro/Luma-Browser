package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("LumaBrowser", appName)
    }

    @Test
    fun `gecko runtime settings accepts 100 percent zoom without throwing`() {
        val built = GeckoRuntimeSettings.Builder()
            .automaticFontSizeAdjustment(false)
            .fontSizeFactor(1.0f)
            .build()
        assertFalse(built.automaticFontSizeAdjustment)
        assertEquals(1.0f, built.fontSizeFactor, 0.001f)
    }
}
