package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.LumaOpeningSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrandAndOpeningTest {

    private fun resDir(): File {
        val direct = File("src/main/res")
        if (direct.exists()) return direct
        val fromRoot = File("app/src/main/res")
        if (fromRoot.exists()) return fromRoot
        error("Could not locate app/src/main/res from ${File(".").absolutePath}")
    }

    private fun readPngDimensions(file: File): Pair<Int, Int> {
        val bytes = file.readBytes()
        assertTrue("${file.path} is too small to be a PNG", bytes.size >= 24)
        // Verify PNG magic signature: 89 50 4E 47 0D 0A 1A 0A
        val expectedSig = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        )
        for (i in expectedSig.indices) {
            assertEquals("Invalid PNG signature in ${file.path}", expectedSig[i], bytes[i])
        }
        val width = ByteBuffer.wrap(bytes, 16, 4).int
        val height = ByteBuffer.wrap(bytes, 20, 4).int
        return width to height
    }

    @Test
    fun `legacy launcher icons have exact required pixel sizes and png format`() {
        val res = resDir()
        val expectedSizes = mapOf(
            "mipmap-mdpi" to 48,
            "mipmap-hdpi" to 72,
            "mipmap-xhdpi" to 96,
            "mipmap-xxhdpi" to 144,
            "mipmap-xxxhdpi" to 192
        )
        expectedSizes.forEach { (dir, px) ->
            val square = File(res, "$dir/ic_launcher.png")
            val round = File(res, "$dir/ic_launcher_round.png")
            assertTrue("Missing ${square.path}", square.exists())
            assertTrue("Missing ${round.path}", round.exists())
            assertEquals("Wrong square size for $dir", px to px, readPngDimensions(square))
            assertEquals("Wrong round size for $dir", px to px, readPngDimensions(round))
        }
    }

    @Test
    fun `brand logo source is 512x512 png and old emblem is removed`() {
        val res = resDir()
        val logoFile = File(res, "drawable-nodpi/ic_luma_logo.png")
        assertTrue("Missing ${logoFile.path}", logoFile.exists())
        assertEquals(512 to 512, readPngDimensions(logoFile))

        val oldEmblem = File(res, "drawable/ic_luma_emblem_1797307442693.jpg")
        assertFalse("Old emblem must be deleted", oldEmblem.exists())
    }

    @Test
    fun `adaptive icon layers monochrome icon and splash logo resources match spec`() {
        val res = resDir()

        val bgXml = File(res, "drawable/ic_launcher_background.xml").readText()
        assertTrue("Adaptive background must use brand black #000000", bgXml.contains("#000000") || bgXml.contains("luma_brand_navy"))

        val fgXml = File(res, "drawable/ic_launcher_foreground.xml").readText()
        assertTrue("Adaptive foreground must reference ic_luma_logo", fgXml.contains("@drawable/ic_luma_logo"))
        assertTrue("Adaptive foreground must enforce >= 18% safe-zone padding (19.44%)", fgXml.contains("19.44%"))

        val monoFile = File(res, "drawable/ic_launcher_monochrome.xml")
        assertTrue("Missing monochrome adaptive icon layer", monoFile.exists())
        val monoXml = monoFile.readText()
        assertTrue("Monochrome must reference actual-pixel derived mark", monoXml.contains("@drawable/ic_luma_monochrome_mark"))
        val monoPng = File(res, "drawable-nodpi/ic_luma_monochrome_mark.png")
        assertTrue("Missing ic_luma_monochrome_mark.png", monoPng.exists())
        assertEquals(512 to 512, readPngDimensions(monoPng))

        // Old globe vector notification icon must be removed and replaced by density PNG32s
        assertFalse("Old globe ic_stat_luma.xml must be deleted", File(res, "drawable/ic_stat_luma.xml").exists())
        mapOf(
            "drawable-mdpi" to 24,
            "drawable-hdpi" to 36,
            "drawable-xhdpi" to 48,
            "drawable-xxhdpi" to 72,
            "drawable-xxxhdpi" to 96
        ).forEach { (dir, px) ->
            val statPng = File(res, "$dir/ic_stat_luma.png")
            assertTrue("Missing ${statPng.path}", statPng.exists())
            assertEquals("Wrong notification icon size for $dir", px to px, readPngDimensions(statPng))
        }

        listOf("mipmap-anydpi-v26/ic_launcher.xml", "mipmap-anydpi-v26/ic_launcher_round.xml").forEach { rel ->
            val content = File(res, rel).readText()
            assertTrue("$rel must wire background", content.contains("@drawable/ic_launcher_background"))
            assertTrue("$rel must wire foreground", content.contains("@drawable/ic_launcher_foreground"))
            assertTrue("$rel must wire monochrome", content.contains("@drawable/ic_launcher_monochrome"))
        }

        val splashLogoXml = File(res, "drawable/ic_splash_logo.xml").readText()
        assertTrue("Splash logo must lock 288dp outer bounds", splashLogoXml.contains("288dp"))
        assertTrue("Splash logo must center 169dp logo", splashLogoXml.contains("169dp"))
        assertTrue("Splash logo must reference ic_luma_logo", splashLogoXml.contains("@drawable/ic_luma_logo"))
        assertTrue("Splash backing must match #000000", splashLogoXml.contains("#000000"))

        val v31ThemeXml = File(res, "values-v31/themes.xml").readText()
        assertTrue("v31 theme must set brand splash background", v31ThemeXml.contains("luma_brand_navy"))
        assertTrue("v31 theme must set ic_splash_logo animated icon", v31ThemeXml.contains("@drawable/ic_splash_logo"))

        val colorsXml = File(res, "values/colors.xml").readText()
        assertTrue("luma_brand_navy must be #000000 for seamless handoff", colorsXml.contains("#000000"))

        assertTrue("Bundled Space Grotesk font must exist for Luma Studio wordmark", File(res, "font/space_grotesk.ttf").exists())
    }

    @Test
    fun `opening animation timing frame0 size match and responsive tablet bounds are valid`() {
        assertTrue(
            "Opening total duration must be 2400..3000ms, got ${LumaOpeningSpec.TOTAL_DURATION_MS}",
            LumaOpeningSpec.TOTAL_DURATION_MS in 2400..3000
        )
        assertEquals("Luma Studio", LumaOpeningSpec.BRAND_FOOTER_TEXT)
        assertEquals(0.92f, LumaOpeningSpec.START_SCALE, 0.001f)
        assertTrue(LumaOpeningSpec.shouldPlayOpening(hasPlayedInProcess = false, skipRequested = false))
        assertFalse(LumaOpeningSpec.shouldPlayOpening(hasPlayedInProcess = true, skipRequested = false))
        assertFalse(LumaOpeningSpec.shouldPlayOpening(hasPlayedInProcess = false, skipRequested = true))
        assertEquals(LumaOpeningSpec.REDUCED_MOTION_HOLD_MS, LumaOpeningSpec.resolveEffectiveTotalDurationMs(true))
        assertEquals(LumaOpeningSpec.TOTAL_DURATION_MS.toLong(), LumaOpeningSpec.resolveEffectiveTotalDurationMs(false))

        // Standard phone (360dp / 412dp): Frame 0 matches 169dp system splash within 0.5dp
        val phoneSettled = LumaOpeningSpec.computeSettledLogoDp(412f)
        assertEquals(184f, phoneSettled, 0.01f)
        val phoneStart = LumaOpeningSpec.computeStartLogoDp(412f)
        assertTrue(
            "Start size $phoneStart should match system splash ${LumaOpeningSpec.SYSTEM_SPLASH_LOGO_DP}",
            abs(phoneStart - LumaOpeningSpec.SYSTEM_SPLASH_LOGO_DP) < 0.5f
        )

        // Compact landscape phone (320dp height) stays cleanly scaled inside viewport
        val landscapeSettled = LumaOpeningSpec.computeSettledLogoDp(320f)
        assertTrue("Landscape logo should scale down gracefully: $landscapeSettled", landscapeSettled in 124f..170f)

        // Large tablet (800dp / 1024dp) is strictly capped so logo never looks giant
        assertEquals(184f, LumaOpeningSpec.computeSettledLogoDp(800f), 0.01f)
        assertEquals(184f, LumaOpeningSpec.computeSettledLogoDp(1024f), 0.01f)
    }

    @Test
    fun `cold start tracker plays once per process and skips warm returns`() {
        ColdStartOpeningTracker.resetForTesting()
        assertFalse("Fresh process should play opening", ColdStartOpeningTracker.hasPlayedOpening)
        ColdStartOpeningTracker.markPlayed()
        assertTrue("Warm return in same process must not replay opening", ColdStartOpeningTracker.hasPlayedOpening)
    }

    @Test
    fun `brand logo pre-decodes cleanly at 512x512 and adaptive drawables inflate without error`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        LumaBrandAssets.preload(context)
        val bitmap = LumaBrandAssets.getOrDecodeLogo(context)
        assertNotNull("Pre-decoded logo bitmap must not be null", bitmap)
        assertEquals(512, bitmap!!.width)
        assertEquals(512, bitmap.height)

        assertNotNull(context.getDrawable(R.drawable.ic_launcher_background))
        assertNotNull(context.getDrawable(R.drawable.ic_launcher_foreground))
        assertNotNull(context.getDrawable(R.drawable.ic_launcher_monochrome))
        assertNotNull(context.getDrawable(R.drawable.ic_stat_luma))
        assertNotNull(context.getDrawable(R.drawable.ic_splash_logo))
        assertNotNull(context.getDrawable(R.mipmap.ic_launcher))
        assertNotNull(context.getDrawable(R.mipmap.ic_launcher_round))
    }

    @Test
    fun `version bump and application id are exact`() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(25, BuildConfig.VERSION_CODE)
        assertEquals("1.1.23", BuildConfig.VERSION_NAME)
    }
}
