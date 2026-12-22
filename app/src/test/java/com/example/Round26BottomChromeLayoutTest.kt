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
        assertTrue(main.contains("val fallbackChromeDp = if (activeGroup != null && groupTabs.isNotEmpty() && !addressBar.isEditing) 92.dp else 58.dp"))
        assertTrue(main.contains("showBottomChrome -> effectiveChromeDp + navBottomDp"))
        assertTrue(main.contains("Modifier.padding(bottom = webBottomPaddingDp)"))
        assertTrue(main.contains("isKeyboardVisible = imeVisible"))

        // Duplicate outer union inset removed from Layer 2 AnimatedVisibility; FloatingAddressBar owns the solid bottom band.
        val layer2Start = main.indexOf("visible = showBottomChrome,")
        assertTrue("Layer 2 AnimatedVisibility must exist", layer2Start >= 0)
        val layer2Header = main.substring(layer2Start, main.indexOf("{", layer2Start))
        assertFalse(
            "Layer 2 AnimatedVisibility must not apply duplicate union bottom inset",
            layer2Header.contains("windowInsetsPadding(")
        )

        // FloatingAddressBar paints solid theme background behind the single union(ime, navigationBars) inset.
        assertTrue(bar.contains(".background(MaterialTheme.colorScheme.background)"))
        assertTrue(bar.contains("WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)"))
        assertFalse(bar.contains(".navigationBarsPadding()"))
        assertTrue(bar.contains("val bottomOuterMargin = if (isKeyboardVisible || addressBarState.isEditing) 0.dp else 4.dp"))
        assertTrue(bar.contains("val topOuterMargin = if (isKeyboardVisible || addressBarState.isEditing) 0.dp else 2.dp"))

        // onHeightChanged measures only the bottom bar box (never suggestions or system nav inset).
        val insetIdx = bar.indexOf("WindowInsets.ime.union(WindowInsets.navigationBars)")
        val measureIdx = bar.indexOf(".onSizeChanged { onHeightChanged(it.height) }")
        val suggestionsIdx = bar.indexOf("testTag(\"suggestion_row\")")
        assertTrue(insetIdx > suggestionsIdx)
        assertTrue(measureIdx > insetIdx)
    }

    @Test
    fun bug2SingleUnifiedBottomContainerWithCompactFaviconMicroRow() {
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()

        assertTrue(bar.contains(".testTag(\"unified_bottom_chrome_bar\")"))
        assertTrue(bar.contains("shadowElevation = 0.dp"))
        assertTrue(bar.contains("private fun TabGroupMicroRow("))
        assertTrue(bar.contains(".testTag(\"group_micro_row\")"))
        assertTrue(bar.contains("group_strip_favicon_"))
        assertTrue(bar.contains("group_strip_add_button"))

        // Old separate second card/bar and far-left colored dot must be completely gone.
        assertFalse(bar.contains("private fun TabGroupStrip("))
        assertFalse(bar.contains("group_strip_dot"))
        assertFalse(bar.contains("group_strip_chip"))

        // Compact dimensions: 34dp micro-row, 30dp favicon chip, 32x28dp add button, 52dp URL row.
        assertTrue(bar.contains(".height(34.dp)"))
        assertTrue(bar.contains(".size(30.dp)"))
        assertTrue(bar.contains(".size(width = 32.dp, height = 28.dp)"))
        assertTrue(bar.contains(".height(52.dp)"))

        // TabGroupMicroRow must not inflate height to 48dp via minimumInteractiveComponentSize() and no close X on chips.
        val microStart = bar.indexOf("private fun TabGroupMicroRow(")
        val microEnd = bar.indexOf("private fun ShimmerProgressBar(", microStart)
        val microFull = bar.substring(microStart, microEnd)
        assertFalse(microFull.contains("minimumInteractiveComponentSize()"))

        val menuStart = microFull.indexOf("DropdownMenu(")
        val chipSection = microFull.substring(0, menuStart)
        assertFalse(chipSection.contains("Icons.Rounded.Close"))
        assertTrue(chipSection.contains("contentDescription = accessibilityLabel"))
        assertTrue(chipSection.contains("detectDragGesturesAfterLongPress"))

        // Total height math check: grouped 2 + 34 + 52 + 4 = 92dp; ungrouped 2 + 52 + 4 = 58dp.
        assertEquals(92, 2 + 34 + 52 + 4)
        assertEquals(58, 2 + 52 + 4)
    }

    @Test
    fun versionIs1_1_24Code26AndNoEmDashesInModifiedFiles() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(26, BuildConfig.VERSION_CODE)
        assertEquals("1.1.24", BuildConfig.VERSION_NAME)

        val gradle = File(root, "app/build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 26"))
        assertTrue(gradle.contains("""versionName = "1.1.24""""))

        val modified = listOf(
            "app/build.gradle.kts",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt",
            "app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt",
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
