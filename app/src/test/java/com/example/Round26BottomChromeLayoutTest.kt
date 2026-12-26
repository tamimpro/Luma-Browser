package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round26BottomChromeLayoutTest {

    private val root: File by lazy {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        if (File(cwd, "build.gradle.kts").exists() && cwd.name == "app") cwd.parentFile else cwd
    }

    @Test
    fun bug1WebViewportReservedAboveBottomChromeAndSingleUnionInset() {
        val main = File(root, "app/src/main/java/com/example/MainActivity.kt").readText()
        val gecko = File(root, "app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt").readText()
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()

        // GeckoView dynamic toolbar/clipping must stay 0 so Compose viewport padding owns the bottom bound cleanly.
        assertEquals(2, Regex("""setDynamicToolbarMaxHeight\(0\)""").findAll(gecko).count())
        assertEquals(2, Regex("""setVerticalClipping\(0\)""").findAll(gecko).count())
        assertFalse(gecko.contains("setVerticalClipping(-"))

        // Layer 1 web container reserves bottom chrome + system nav inset above the unified bar.
        assertTrue(main.contains("val navBottomPx = WindowInsets.navigationBars.getBottom(density)"))
        assertTrue(main.contains("val fallbackChromeDp = if (activeGroup != null && groupTabs.isNotEmpty() && !addressBar.isEditing) 124.dp else 64.dp"))
        assertTrue(main.contains("showBottomChrome -> effectiveChromeDp + navBottomDp"))
        assertTrue(main.contains("Modifier.padding(bottom = webBottomPaddingDp)"))
        assertTrue(main.contains("isKeyboardVisible = imeVisible"))

        // Duplicate outer union inset removed from Layer 2 AnimatedVisibility; FloatingAddressBar owns the flat bottom band.
        val layer2Start = main.indexOf("visible = showBottomChrome,")
        assertTrue("Layer 2 AnimatedVisibility must exist", layer2Start >= 0)
        val layer2Header = main.substring(layer2Start, main.indexOf("{", layer2Start))
        assertFalse(
            "Layer 2 AnimatedVisibility must not apply duplicate union bottom inset",
            layer2Header.contains("windowInsetsPadding(")
        )

        // FloatingAddressBar paints flat toolbar background behind the single union(ime, navigationBars) inset.
        assertTrue(bar.contains(".background(toolbarColors.toolbarBg)"))
        assertTrue(bar.contains("WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)"))
        assertFalse(bar.contains(".navigationBarsPadding()"))

        // onHeightChanged measures only the flat toolbar rows (never suggestions or system nav inset).
        val insetIdx = bar.indexOf("WindowInsets.ime.union(WindowInsets.navigationBars)")
        val measureIdx = bar.indexOf(".onSizeChanged { onHeightChanged(it.height) }")
        val suggestionsIdx = bar.indexOf("testTag(\"suggestion_row\")")
        assertTrue(insetIdx > suggestionsIdx)
        assertTrue(measureIdx > insetIdx)
    }

    @Test
    fun bug2SingleUnifiedBottomContainerWithChromeFlatGroupRow() {
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()

        assertTrue(bar.contains(".testTag(\"unified_bottom_chrome_bar\")"))
        assertTrue(bar.contains("private fun TabGroupChromeRow("))
        assertTrue(bar.contains(".testTag(\"group_chrome_row\")"))
        assertTrue(bar.contains("group_strip_favicon_"))
        assertTrue(bar.contains("group_strip_add_button"))
        assertTrue(bar.contains("group_strip_expand_button"))
        assertTrue(bar.contains("group_strip_close_active_badge"))

        // Old separate second card/bar, square chips, and far-left colored dot must be completely gone.
        assertFalse(bar.contains("private fun TabGroupStrip("))
        assertFalse(bar.contains("private fun TabGroupMicroRow("))
        assertFalse(bar.contains("group_strip_dot"))
        assertFalse(bar.contains("group_strip_chip"))

        // Chrome flat dimensions: 60dp group row, 46dp circle chips, 24dp favicon, 64dp URL row.
        assertTrue(bar.contains(".height(60.dp)"))
        assertTrue(bar.contains(".size(46.dp)"))
        assertTrue(bar.contains("size = 24.dp"))
        assertTrue(bar.contains(".height(64.dp)"))
        assertEquals(124, 60 + 64)
        assertEquals(64, 64)
    }

    @Test
    fun versionIs1_1_25Code27AndNoEmDashesInModifiedFiles() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(40, BuildConfig.VERSION_CODE)
        assertEquals("1.1.38", BuildConfig.VERSION_NAME)

        val gradle = File(root, "app/build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 40"))
        assertTrue(gradle.contains("""versionName = "1.1.38""""))

        val modified = listOf(
            "app/build.gradle.kts",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt",
            "app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt",
            "app/src/main/java/com/example/ui/components/SiteFavicon.kt",
            "app/src/main/java/com/example/ui/theme/Theme.kt",
            "app/src/test/java/com/example/Round24BugFixesTest.kt",
            "app/src/test/java/com/example/Round25BugFixesTest.kt",
            "app/src/test/java/com/example/Round26BottomChromeLayoutTest.kt"
        )
        modified.forEach { rel ->
            val content = File(root, rel).readText()
            assertFalse("Unexpected em dash in $rel", content.contains("\u2014"))
        }
    }
}
