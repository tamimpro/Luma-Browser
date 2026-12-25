package com.example

import com.example.data.BrowserRepository
import com.example.data.ShortcutEntity
import com.example.ui.components.LumaOpeningSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class Round23LogoOpeningAndShortcutTest {

    private fun projectRoot(): File {
        val direct = File(".")
        if (File(direct, "app/build.gradle.kts").exists()) return direct
        val parent = File("..")
        if (File(parent, "app/build.gradle.kts").exists()) return parent
        error("Could not locate project root from ${direct.absolutePath}")
    }

    private fun assertValidPng(file: File, expectedWidth: Int, expectedHeight: Int) {
        assertTrue("Missing PNG ${file.path}", file.exists())
        val bytes = file.readBytes()
        assertTrue("${file.path} is too small", bytes.size >= 24)
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in sig.indices) {
            assertEquals("Invalid PNG signature in ${file.path}", sig[i], bytes[i])
        }
        val w = ByteBuffer.wrap(bytes, 16, 4).int
        val h = ByteBuffer.wrap(bytes, 20, 4).int
        assertEquals("Width mismatch in ${file.path}", expectedWidth, w)
        assertEquals("Height mismatch in ${file.path}", expectedHeight, h)
    }

    @Test
    fun `source logo backup exists and all derived png assets are valid with zero old logo leftovers`() {
        val root = projectRoot()
        val sourceBackup = File(root, "app/branding/luma_logo_source.jpg")
        assertTrue("Project must keep attached logo source asset", sourceBackup.exists())
        assertTrue("Source backup must not be empty", sourceBackup.length() > 10_000L)

        val res = File(root, "app/src/main/res")
        assertValidPng(File(res, "drawable-nodpi/ic_luma_logo.png"), 512, 512)
        assertValidPng(File(res, "drawable-nodpi/ic_luma_monochrome_mark.png"), 512, 512)

        assertFalse("Old globe vector ic_stat_luma.xml must be gone", File(res, "drawable/ic_stat_luma.xml").exists())
        assertFalse("Old jpg emblem must be gone", File(res, "drawable/ic_luma_emblem_1797307442693.jpg").exists())
        listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi").forEach { den ->
            assertFalse("Old webp launcher must be gone in mipmap-$den", File(res, "mipmap-$den/ic_launcher.webp").exists())
            assertFalse("Old webp round launcher must be gone in mipmap-$den", File(res, "mipmap-$den/ic_launcher_round.webp").exists())
        }

        // Verify monochrome XML no longer contains old globe vector paths
        val monoXml = File(res, "drawable/ic_launcher_monochrome.xml").readText()
        assertFalse("Old globe vector path must not remain in monochrome icon", monoXml.contains("M33.2,59.4"))
        assertTrue(monoXml.contains("@drawable/ic_luma_monochrome_mark"))
        assertTrue(monoXml.contains("19.44%"))

        // Verify notification icons at every density
        mapOf(
            "drawable-mdpi" to 24,
            "drawable-hdpi" to 36,
            "drawable-xhdpi" to 48,
            "drawable-xxhdpi" to 72,
            "drawable-xxxhdpi" to 96
        ).forEach { (dir, px) ->
            assertValidPng(File(res, "$dir/ic_stat_luma.png"), px, px)
        }
    }

    @Test
    fun `railway removal preserves exact user custom shortcuts order and bd tickets idempotently`() {
        val persisted = listOf(
            ShortcutEntity(id = 10, title = "Custom One", url = "https://alpha.example.com", sortOrder = 0),
            ShortcutEntity(id = 11, title = "BD Tickets", url = "https://bdtickets.com/", sortOrder = 3),
            ShortcutEntity(id = 12, title = "Bangladesh Railway e-ticket", url = "https://eticket.railway.gov.bd/", sortOrder = 4),
            ShortcutEntity(id = 13, title = "Bangladesh Railway WWW", url = "https://www.eticket.railway.gov.bd/login", sortOrder = 5),
            ShortcutEntity(id = 14, title = "Custom Two", url = "https://beta.example.com/railway", sortOrder = 9)
        )

        val idsToRemove = BrowserRepository.findBangladeshRailwayShortcutIds(persisted)
        assertEquals(listOf(12L, 13L), idsToRemove)

        val afterMigration = persisted.filterNot { it.id in idsToRemove }
        assertEquals(listOf(10L, 11L, 14L), afterMigration.map { it.id })
        assertEquals(listOf(0, 3, 9), afterMigration.map { it.sortOrder })
        assertTrue(afterMigration.any { it.title == "BD Tickets" })
        assertTrue(afterMigration.any { it.title == "Custom One" })
        assertTrue(afterMigration.any { it.title == "Custom Two" })

        // Second pass must be a strict no-op
        assertTrue(BrowserRepository.findBangladeshRailwayShortcutIds(afterMigration).isEmpty())

        // Fresh install default travel list must never include Bangladesh Railway
        assertEquals(1, BrowserRepository.BD_TRAVEL_SHORTCUTS.size)
        assertEquals("BD Tickets", BrowserRepository.BD_TRAVEL_SHORTCUTS[0].first)
        assertFalse(BrowserRepository.BD_TRAVEL_SHORTCUTS.any { it.second.contains("railway", ignoreCase = true) })
    }

    @Test
    fun `startup animation contract enforces luxury timing exact footer text skip reduced motion and no em dash`() {
        val root = projectRoot()
        assertEquals("Luma Studio", LumaOpeningSpec.BRAND_FOOTER_TEXT)
        assertTrue(LumaOpeningSpec.TOTAL_DURATION_MS in 2400..3000)
        assertEquals(LumaOpeningSpec.SETTLE_DURATION_MS + LumaOpeningSpec.EXIT_DURATION_MS, LumaOpeningSpec.TOTAL_DURATION_MS)
        assertTrue(LumaOpeningSpec.REDUCED_MOTION_HOLD_MS <= 300L)

        // Cold start vs warm return vs tap skip
        assertTrue(LumaOpeningSpec.shouldPlayOpening(hasPlayedInProcess = false, skipRequested = false))
        assertFalse(LumaOpeningSpec.shouldPlayOpening(hasPlayedInProcess = true, skipRequested = false))
        assertFalse(LumaOpeningSpec.shouldPlayOpening(hasPlayedInProcess = false, skipRequested = true))
        assertEquals(180L, LumaOpeningSpec.resolveEffectiveTotalDurationMs(reducedMotion = true))
        assertEquals(LumaOpeningSpec.TOTAL_DURATION_MS.toLong(), LumaOpeningSpec.resolveEffectiveTotalDurationMs(reducedMotion = false))

        // Responsive bounds across compact landscape, phone, and tablet
        assertTrue(LumaOpeningSpec.computeSettledLogoDp(320f) in 124f..170f)
        assertEquals(184f, LumaOpeningSpec.computeSettledLogoDp(412f), 0.01f)
        assertEquals(184f, LumaOpeningSpec.computeSettledLogoDp(900f), 0.01f)

        val openingSrc = File(root, "app/src/main/java/com/example/ui/components/LumaOpeningAnimation.kt").readText()
        assertTrue("Opening must use bundled Space Grotesk font", openingSrc.contains("R.font.space_grotesk"))
        assertTrue("Opening must handle safeDrawing insets", openingSrc.contains("WindowInsets.safeDrawing"))
        assertTrue("Opening must support tap to skip", openingSrc.contains("skipRequested"))
        assertTrue("Opening must respect reducedMotion", openingSrc.contains("reducedMotion"))
        assertFalse("No old globe text comments or em dashes allowed", openingSrc.contains("\u2014"))

        // Audit touched files for zero em dashes
        listOf(
            "app/src/main/java/com/example/ui/components/LumaOpeningAnimation.kt",
            "app/src/main/java/com/example/data/BrowserRepository.kt",
            "app/src/main/java/com/example/data/SettingsStore.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt",
            "app/src/main/java/com/example/ui/dialogs/BrowserDialogs.kt"
        ).forEach { rel ->
            assertFalse("Em dash found in $rel", File(root, rel).readText().contains("\u2014"))
        }

        // Exact version 1.1.31 / versionCode 33
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(36, BuildConfig.VERSION_CODE)
        assertEquals("1.1.34", BuildConfig.VERSION_NAME)
    }
}
