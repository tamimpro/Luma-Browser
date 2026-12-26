package com.example

import com.example.core.YouTubeMusicPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round41FixesTest {

    private fun readProjectFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun versionBumpedOnceTo1_1_39_vc41_andGeckoViewUnchanged() {
        assertEquals(41, BuildConfig.VERSION_CODE)
        assertEquals("1.1.39", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 41"))
        assertTrue(gradle.contains("""versionName = "1.1.39""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        val flm = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.contains("LumaBrowser/1.1.39"))
        val toml = readProjectFile("gradle/libs.versions.toml")
        assertTrue(toml.contains("""geckoview = "162.0.20261218144139""""))
    }

    @Test
    fun miniPlayerLayoutBudgetHasZeroOverlapAtNarrow360AndNormal412Widths() {
        assertTrue(YouTubeMusicPolicy.MINI_PLAYER_HEIGHT_DP in 64..72)
        assertTrue(YouTubeMusicPolicy.MINI_PLAYER_THUMB_SIZE_DP in 48..56)
        assertEquals(12, YouTubeMusicPolicy.MINI_PLAYER_INFO_MARGIN_LEFT_DP)
        assertTrue(YouTubeMusicPolicy.MINI_PLAYER_CONTENT_BOTTOM_PAD_DP > YouTubeMusicPolicy.MINI_PLAYER_HEIGHT_DP)

        val narrow = YouTubeMusicPolicy.computeMiniPlayerLayout(360)
        assertFalse(narrow.hasOverlap)
        assertEquals(8, narrow.thumbStartDp)
        assertEquals(56, narrow.thumbEndDp)
        assertEquals(68, narrow.infoStartDp)
        assertTrue("Expected readable title width at 360dp, got ${narrow.infoWidthDp}", narrow.infoWidthDp >= 140)
        assertTrue(narrow.infoStartDp - narrow.thumbEndDp == 12)

        val normal = YouTubeMusicPolicy.computeMiniPlayerLayout(412)
        assertFalse(normal.hasOverlap)
        assertTrue("Expected readable title width at 412dp, got ${normal.infoWidthDp}", normal.infoWidthDp >= 190)
        assertTrue(normal.infoStartDp - normal.thumbEndDp == 12)
    }

    @Test
    fun miniPlayerCssUsesReservedSpaceNoNegativeMarginsAndNoConflictingHacks() {
        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        // Removed conflicting 1.1.37/1.1.38 rules.
        assertFalse(ytClean.contains("top: -11px !important"))
        assertFalse(ytClean.contains("top: -10px !important"))
        assertFalse(ytClean.contains("z-index: 2 !important; \" +\n        \"margin: 0"))
        // Single-source-of-truth constants match YouTubeMusicPolicy.
        assertTrue(ytClean.contains("var YTM_MINI_HEIGHT_PX = ${YouTubeMusicPolicy.MINI_PLAYER_HEIGHT_DP};"))
        assertTrue(ytClean.contains("var YTM_MINI_THUMB_PX = ${YouTubeMusicPolicy.MINI_PLAYER_THUMB_SIZE_DP};"))
        assertTrue(ytClean.contains("var YTM_MINI_INFO_GAP_PX = ${YouTubeMusicPolicy.MINI_PLAYER_INFO_MARGIN_LEFT_DP};"))
        assertTrue(ytClean.contains("var YTM_MINI_CONTENT_PAD_PX = ${YouTubeMusicPolicy.MINI_PLAYER_CONTENT_BOTTOM_PAD_DP};"))
        // Thumbnail is strictly in-flow flex-shrink 0, z-index 0, never above text.
        assertTrue(ytClean.contains("ytmusic-player-bar [data-luma-mini-thumb='1']"))
        assertTrue(ytClean.contains("flex-shrink: 0 !important"))
        assertTrue(ytClean.contains("z-index: 0 !important"))
        // Title+artist column reserves explicit 12px gap after thumbnail with flex 1, min-width 0, z-index 1.
        assertTrue(ytClean.contains("ytmusic-player-bar [data-luma-mini-info='1']"))
        assertTrue(ytClean.contains("min-width: 0 !important"))
        assertTrue(ytClean.contains("margin: 0 \" + YTM_MINI_INFO_RIGHT_GAP_PX + \"px 0 \" + YTM_MINI_INFO_GAP_PX + \"px !important"))
        assertTrue(ytClean.contains("z-index: 1 !important"))
        // Floating mini-video overlay kept above mini player bar; list content gets bottom padding.
        assertTrue(ytClean.contains("ytmusic-player[player-ui-state='MINIPLAYER']"))
        assertTrue(ytClean.contains("padding-bottom: \" + YTM_MINI_CONTENT_PAD_PX + \"px !important"))
        // DOM normalizer and cleanup across track change, rotation, transition, background return.
        assertTrue(ytClean.contains("normalizeYtMusicMiniPlayer"))
        assertTrue(ytClean.contains("clearYtMusicMiniPlayerNormalization"))
        assertTrue(ytClean.contains("orientationchange"))
        assertTrue(ytClean.contains("transitionend"))
        // Zero forbidden tokens.
        val forbidden = listOf("setTimeout", "setInterval", "MutationObserver", "isPremium", "hasPremium")
        for (tok in forbidden) {
            assertFalse("Forbidden token $tok found in youtube_clean.js", ytClean.contains(tok))
        }
    }

    @Test
    fun noNativeMiniPlayerOverlayConflictsWithWebPlayerBar() {
        val mainActivity = readProjectFile("app/src/main/java/com/example/MainActivity.kt")
        val webApp = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertFalse(mainActivity.contains("ytmusic-player-bar"))
        assertFalse(webApp.contains("ytmusic-player-bar"))
        assertTrue(mainActivity.contains("Modifier.padding(bottom = webBottomPaddingDp)"))
    }
}
