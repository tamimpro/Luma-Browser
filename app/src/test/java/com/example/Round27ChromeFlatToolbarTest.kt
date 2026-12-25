package com.example

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.example.core.LumaThemeMode
import com.example.ui.theme.resolveChromeToolbarColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class Round27ChromeFlatToolbarTest {

    private val root: File by lazy {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        if (File(cwd, "build.gradle.kts").exists() && cwd.name == "app") cwd.parentFile else cwd
    }

    @Test
    fun flatFullWidthToolbarHasNoCardNoGlowNoSquareChips() {
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()

        // Must be edge-to-edge flat container with subtle top hairline drawn behind windowInsetsPadding.
        assertTrue(bar.contains(".fillMaxWidth()"))
        assertTrue(bar.contains(".background(toolbarColors.toolbarBg)"))
        assertTrue(bar.contains(".drawBehind {"))
        assertTrue(bar.contains("toolbarColors.topHairline"))
        assertTrue(bar.contains("WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)"))
        assertTrue(bar.contains("WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)"))
        assertTrue(bar.contains(".testTag(\"unified_bottom_chrome_bar\")"))

        // Old floating card / rounded rectangle outer container / glowing border / box around plus must be gone.
        assertFalse(bar.contains("capsuleCornerRadius"))
        assertFalse(bar.contains("capsuleBorderColor"))
        assertFalse(bar.contains("barFocusScale"))
        assertFalse(bar.contains("barSwipeOffset"))
        assertFalse(bar.contains("focusHorizontalInset"))
        assertFalse(bar.contains("bottomOuterMargin"))
        assertFalse(bar.contains("topOuterMargin"))
        assertFalse(bar.contains("group_strip_dot"))
        assertFalse(bar.contains("private fun TabGroupStrip("))
        assertFalse(bar.contains("private fun TabGroupMicroRow("))
        assertFalse(bar.contains("RoundedCornerShape(9.dp)"))
    }

    @Test
    fun groupRowHasCircularFaviconChipsActiveRingCloseBadgePlainPlusAndChevron() {
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()
        val favicon = File(root, "app/src/main/java/com/example/ui/components/SiteFavicon.kt").readText()

        assertTrue(bar.contains("private fun TabGroupChromeRow("))
        assertTrue(bar.contains(".height(60.dp)"))
        assertTrue(bar.contains(".size(46.dp)"))
        assertTrue(bar.contains(".clip(CircleShape)"))
        assertTrue(bar.contains("Modifier.border(width = 2.dp, color = ringColor, shape = CircleShape)"))
        assertTrue(bar.contains("size = 24.dp"))
        assertTrue(bar.contains("cornerRadius = 12.dp"))
        assertTrue(bar.contains("useNeutralGlobeFallback = true"))
        assertTrue(bar.contains(".testTag(\"group_strip_close_active_badge\")"))
        assertTrue(bar.contains(".align(Alignment.TopEnd)"))
        assertTrue(bar.contains(".testTag(\"group_strip_add_button\")"))
        assertTrue(bar.contains(".testTag(\"group_strip_expand_button\")"))
        assertTrue(bar.contains("Icons.Rounded.KeyboardArrowUp"))
        assertTrue(bar.contains("onOpenGroupOverview"))

        // Missing favicon uses neutral globe fallback cleanly inside SiteFavicon.
        assertTrue(favicon.contains("useNeutralGlobeFallback: Boolean = false"))
        assertTrue(favicon.contains("private fun NeutralGlobeBadge("))
        assertTrue(favicon.contains("Icons.Rounded.Public"))

        // No visible Text labels inside the group row before DropdownMenu.
        val start = bar.indexOf("private fun TabGroupChromeRow(")
        val menuStart = bar.indexOf("DropdownMenu(", start)
        val stripBody = bar.substring(start, menuStart)
        assertFalse("Group row must have zero visible Text labels", stripBody.contains("Text("))
        assertFalse(stripBody.contains("group.name"))
        assertFalse(stripBody.contains("groupTabs.size.toString"))

        // Fixed right controls (+ and chevron-up) live outside LazyRow as plain IconButtons with no box background.
        val rowEnd = bar.indexOf("@OptIn(ExperimentalFoundationApi::class)\n@Composable\nprivate fun HomeChromeButton(")
        val fullGroupRow = bar.substring(start, rowEnd)
        val rightControlsStart = fullGroupRow.indexOf("        // Fixed plain '+' icon button")
        assertTrue("Fixed '+' button must follow LazyRow", rightControlsStart > fullGroupRow.indexOf("LazyRow("))
        val rightControls = fullGroupRow.substring(rightControlsStart)
        assertTrue(rightControls.contains("IconButton("))
        assertTrue(rightControls.contains("Icons.Rounded.Add"))
        assertTrue(rightControls.contains("Icons.Rounded.KeyboardArrowUp"))
        assertFalse(rightControls.contains(".background("))
    }

    @Test
    fun urlRowMatchesChromeArrangementWithoutVisibleRefreshIcon() {
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()
        val menu = File(root, "app/src/main/java/com/example/ui/dialogs/BrowserDialogs.kt").readText()

        assertTrue(bar.contains(".height(64.dp)"))
        assertTrue(bar.contains(".testTag(\"chrome_url_row\")"))
        assertTrue(bar.contains("HomeChromeButton("))
        assertTrue(bar.contains("NewTabChromeButton("))
        assertTrue(bar.contains("TabCountPillButton("))
        assertTrue(bar.contains("MenuChromeButton("))
        assertTrue(bar.contains(".testTag(\"shield_button\")"))

        // Order check: Home -> Omnibox -> New tab (+) -> Tab count -> Menu.
        val urlStart = bar.indexOf(".testTag(\"chrome_url_row\")")
        val rowSlice = bar.substring(bar.lastIndexOf("// URL row:", urlStart), bar.indexOf("// Thin progress indicator", urlStart))
        val homeIdx = rowSlice.indexOf("HomeChromeButton(")
        val pillIdx = rowSlice.indexOf("shield_button")
        val plusIdx = rowSlice.indexOf("NewTabChromeButton(")
        val countIdx = rowSlice.indexOf("TabCountPillButton(")
        val menuIdx = rowSlice.indexOf("MenuChromeButton(")
        assertTrue(homeIdx in 1 until pillIdx)
        assertTrue(pillIdx < plusIdx)
        assertTrue(plusIdx < countIdx)
        assertTrue(countIdx < menuIdx)

        // No visible Refresh button cluttering the Chrome URL row; Reload remains in Browser Menu.
        assertFalse(bar.contains("Icons.Rounded.Refresh"))
        assertFalse(bar.contains("ReloadChromeButton"))
        assertTrue(menu.contains("Icons.Rounded.Refresh"))
        assertTrue(menu.contains(""""Reload""""))
    }

    @Test
    fun nebulaAndDarkThemesUseCalmNeutralToolbarNotBrightPurpleCard() {
        val darkScheme = darkColorScheme()
        val lightScheme = lightColorScheme()

        val nebula = resolveChromeToolbarColors(LumaThemeMode.NEBULA, isPrivateMode = false, colorScheme = darkScheme)
        // Must be dark neutral (low RGB, small channel spread so it is not purple).
        assertTrue(nebula.toolbarBg.red < 0.12f)
        assertTrue(nebula.toolbarBg.green < 0.12f)
        assertTrue(nebula.toolbarBg.blue < 0.14f)
        assertTrue(abs(nebula.toolbarBg.blue - nebula.toolbarBg.green) < 0.04f)
        assertTrue(abs(nebula.toolbarBg.red - nebula.toolbarBg.green) < 0.04f)
        assertTrue(nebula.omniboxBg.red > nebula.toolbarBg.red)

        val amoled = resolveChromeToolbarColors(LumaThemeMode.AMOLED_BLACK, isPrivateMode = false, colorScheme = darkScheme)
        assertTrue(amoled.toolbarBg.red < 0.08f)
        assertTrue(amoled.omniboxBg.red > amoled.toolbarBg.red)

        val lunar = resolveChromeToolbarColors(LumaThemeMode.LUNAR_LIGHT, isPrivateMode = false, colorScheme = lightScheme)
        assertTrue(lunar.toolbarBg.red > 0.9f)
        assertTrue(lunar.omniboxBg.red < lunar.toolbarBg.red)
    }

    @Test
    fun versionIs1_1_25Code27AndZeroEmDashesInModifiedFiles() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(34, BuildConfig.VERSION_CODE)
        assertEquals("1.1.32", BuildConfig.VERSION_NAME)

        val files = listOf(
            "app/build.gradle.kts",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/java/com/example/ui/theme/Theme.kt",
            "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt",
            "app/src/main/java/com/example/ui/components/SiteFavicon.kt",
            "app/src/test/java/com/example/Round27ChromeFlatToolbarTest.kt"
        )
        files.forEach { rel ->
            val content = File(root, rel).readText()
            assertFalse("Unexpected em dash in $rel", content.contains("\u2014"))
        }
    }
}
