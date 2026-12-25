package com.example

import com.example.core.BrowserTab
import com.example.core.DarkWebsitePolicy
import com.example.core.FullscreenOverlayPlacement
import com.example.core.FullscreenOverlayPolicy
import com.example.core.FullscreenVideoState
import com.example.core.GoogleDomainPolicy
import com.example.core.LumaThemeMode
import com.example.core.PopupBlockerPolicy
import com.example.core.ResolvedSiteDarkMode
import com.example.core.SiteDarkMode
import com.example.core.TabClusterState
import com.example.core.TabGroupManager
import com.example.core.TabSessionPoolPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round31FixesTest {

    private fun readProjectFile(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("../$relativePath")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Missing file: $relativePath (cwd=${File(".").absolutePath})")
        return file.readText()
    }

    @Test
    fun versionIs1129WithCode31AndApplicationIdUnchanged() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(35, BuildConfig.VERSION_CODE)
        assertEquals("1.1.33", BuildConfig.VERSION_NAME)

        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 35"))
        assertTrue(gradle.contains("""versionName = "1.1.33""""))
    }

    // -------------------------------------------------------------------------
    // JOB 1: Dark theme placeholders & Heavens-Above legacy fallback
    // -------------------------------------------------------------------------

    @Test
    fun job1_darkModePreservesTransparentFloatingInputsAndLegacyFallback() {
        val darkJs = readProjectFile("app/src/main/assets/extensions/luma_helper/dark_mode.js")

        // Gecko placeholder & floating-label transparent input preservation
        assertTrue(darkJs.contains("data-luma-transparent-input"))
        assertTrue(darkJs.contains("input::-moz-placeholder"))
        assertTrue(darkJs.contains("-webkit-text-fill-color"))
        assertTrue(darkJs.contains("overflow: visible !important"))
        assertTrue(darkJs.contains("isFloatingLabelTransparentInput"))

        // Legacy HTML table/font/bgcolor safety gate (e.g. Heavens-Above)
        assertTrue(darkJs.contains("isLegacyLayoutUnsafeForRemap"))
        assertTrue(darkJs.contains("legacy_layout_unsafe"))
        assertTrue(darkJs.contains("insufficient_contrast_samples"))
        assertTrue(darkJs.contains("th, td, th *, td *"))
        assertTrue(darkJs.contains("font, b, strong"))

        // Policy keeps native dark, fallback, and explicit overrides intact
        assertEquals(
            ResolvedSiteDarkMode.NATIVE,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://example.org",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = true
            )
        )
        assertEquals(
            ResolvedSiteDarkMode.ORIGINAL_FALLBACK,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://www.heavens-above.com",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false,
                learnedOriginalFallback = true
            )
        )
        assertEquals(
            ResolvedSiteDarkMode.OFF,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://example.org",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.LUNAR_LIGHT,
                isPrivateMode = false,
                isSystemDark = false
            )
        )
    }

    // -------------------------------------------------------------------------
    // JOB 2: Heavy ad-block scroll smoothness & zero black holes
    // -------------------------------------------------------------------------

    @Test
    fun job2_floatingAdGuardBatchesViaRafAndRemovesDarkBackdrops() {
        val guardJs = readProjectFile("app/src/main/assets/extensions/luma_helper/floating_ad_guard.js")

        assertTrue(guardJs.contains("requestAnimationFrame(flushPendingCandidates)"))
        assertTrue(guardJs.contains("maxPerSlice = 14"))
        assertTrue(guardJs.contains("isLikelyAdMutationTarget"))
        assertTrue(guardJs.contains("removeOrphanedDarkAdBackdrops"))
        assertTrue(guardJs.contains("backdrop-filter"))
        assertTrue(guardJs.contains("lastScrollFullScanAt"))
    }

    // -------------------------------------------------------------------------
    // JOB 3: Website player timebar always visible
    // -------------------------------------------------------------------------

    @Test
    fun job3_playerTimebarsProtectedAcrossDarkModeAndAdGuards() {
        val darkJs = readProjectFile("app/src/main/assets/extensions/luma_helper/dark_mode.js")
        val guardJs = readProjectFile("app/src/main/assets/extensions/luma_helper/floating_ad_guard.js")
        val popupJs = readProjectFile("app/src/main/assets/extensions/luma_helper/popup_guard.js")

        assertTrue(darkJs.contains("isInsidePlayerControl"))
        assertTrue(darkJs.contains("plyr__controls"))
        assertTrue(darkJs.contains("timebar"))
        assertTrue(darkJs.contains("seekbar"))

        assertTrue(guardJs.contains("PLAYER_PROTECTED_ANCESTOR_SEL"))
        assertTrue(guardJs.contains("fp_controls"))
        assertTrue(guardJs.contains("kt-player"))

        assertTrue(popupJs.contains("timebar|time[-_]?bar|seekbar|seek[-_]?bar|scrubber"))
        assertTrue(popupJs.contains("[role='progressbar']"))

        // Default enhancedVideoPlayerEnabled = false leaves website controls uncovered
        val placement = FullscreenOverlayPolicy.resolvePlacement(
            isFullscreen = true,
            isInPip = false,
            activeTabUrl = "https://video.example.org/watch/1",
            videoState = FullscreenVideoState(hasActiveVideo = true, isPlaying = true),
            enhancedVideoPlayerEnabled = false
        )
        assertEquals(FullscreenOverlayPlacement.HIDDEN, placement)
    }

    // -------------------------------------------------------------------------
    // JOB 4: Block dmsik, faphouse*, html-load, go.* trackers, keep allowed sites
    // -------------------------------------------------------------------------

    @Test
    fun job4_blocksTargetAndRotatingAdProvidersWithoutBreakingAllowedSites() {
        val mustBlock = listOf(
            "https://go.dmsik.com/click?userId=12345",
            "https://dmsik.com/redirect",
            "https://faphouse4.com/promo",
            "https://cdn.faphouse99.net/banner.js",
            "https://0.stg.html-load.com/loader.min.js",
            "https://abc.stg.html-load.com/session.js",
            "https://html-load.com/load",
            "https://go.random-tracker.xyz/in?userId=42&utm_source=pop",
            "https://go.hot-india.com/?realDomain=creative.hot-india.com&campaign=belowvid&source=BCK-BELOWVID",
            "https://pxl-eu.lelylakybyhawu.com/do2/click"
        )
        mustBlock.forEach { url ->
            assertTrue("Expected blocked: $url", PopupBlockerPolicy.isBlockedAdOrPopupDomain(url))
        }

        val mustAllow = listOf(
            "https://www.google.com/search?q=luma+browser",
            "https://accounts.google.com/signin/v2/identifier",
            "https://www.gstatic.com/images/branding/googlelogo/2x/googlelogo_color_272x92dp.png",
            "https://go.microsoft.com/fwlink/?LinkId=123&utm_source=docs",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://downloads.example.org/files/app-release.apk"
        )
        mustAllow.forEach { url ->
            assertFalse("Expected allowed: $url", PopupBlockerPolicy.isBlockedAdOrPopupDomain(url))
        }

        // Strict Google allowlist invariant
        assertEquals(
            setOf("www.google.com", "accounts.google.com", "www.gstatic.com"),
            GoogleDomainPolicy.narrowFirstPartyAllowlist
        )

        // Synced into JS scripts
        listOf(
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js",
            "app/src/main/assets/extensions/luma_helper/floating_ad_guard.js"
        ).forEach { path ->
            val text = readProjectFile(path)
            assertTrue("$path missing dmsik", text.contains("dmsik.com"))
            assertTrue("$path missing faphouse regex", text.contains("faphouse[0-9a-z-]*"))
            assertTrue("$path missing html-load regex", text.contains("html-load"))
        }
    }

    // -------------------------------------------------------------------------
    // JOB 5: Many tabs (30+) LRU discard, restore, group/private separation, counts
    // -------------------------------------------------------------------------

    @Test
    fun job5_handles30PlusTabsWithLruDiscardMediaSafetyAndAccurateCounts() {
        val now = 10_000L
        val normalTabs = (1..30).map { i ->
            BrowserTab(
                id = "tab_$i",
                url = "https://site$i.example.org",
                title = "Site $i",
                isPrivate = false,
                groupId = if (i <= 10) "grp_a" else null,
                isPinned = i == 1,
                lastActiveAt = now + i * 100L
            )
        }
        val privateTabs = (1..3).map { i ->
            BrowserTab(
                id = "priv_$i",
                url = "https://private$i.example.org",
                title = "Private $i",
                isPrivate = true,
                lastActiveAt = now + i * 50L
            )
        }
        val allTabs = normalTabs + privateTabs
        val liveIds = (1..12).map { "tab_$it" }.toSet() + setOf("priv_1")

        // Tab 2 is playing audio, tab 1 is pinned, tab 12 is active -> none of those may be discarded.
        val discarded = TabSessionPoolPolicy.selectTabsToDiscard(
            tabs = allTabs,
            liveTabIds = liveIds,
            activeTabId = "tab_12",
            protectedTabIds = setOf("tab_2"),
            maxLive = TabSessionPoolPolicy.MAX_LIVE_NORMAL_SESSIONS,
            allowPrivateDiscard = false
        )
        assertEquals(7, discarded.size)
        assertFalse(discarded.contains("tab_1"))   // pinned
        assertFalse(discarded.contains("tab_2"))   // playing media
        assertFalse(discarded.contains("tab_12"))  // active
        assertFalse(discarded.contains("priv_1"))  // private kept when allowPrivateDiscard=false
        assertEquals(listOf("tab_3", "tab_4", "tab_5", "tab_6", "tab_7", "tab_8", "tab_9"), discarded)

        // Counts & group/private separation
        assertEquals(30, TabSessionPoolPolicy.countNormalTabs(allTabs))
        assertEquals(3, TabSessionPoolPolicy.countPrivateTabs(allTabs))

        // Close active tab selects most recent remaining tab inside same group/mode cleanly
        val state = TabClusterState(tabs = allTabs, groups = emptyList(), activeTabId = "tab_30")
        val afterClose = TabGroupManager.closeTab(state, "tab_30")
        assertEquals(32, afterClose.tabs.size)
        assertEquals("tab_29", afterClose.activeTabId)

        // Media owner strictly ignores closed/discarded tabs
        assertNull(
            TabSessionPoolPolicy.resolveMediaOwnerTabId(
                activeTabId = "tab_12",
                currentBridgeTabId = "tab_9",
                liveMediaTabIds = setOf("tab_2"),
                isBridgePlaying = true
            )
        )
        assertEquals(
            "tab_2",
            TabSessionPoolPolicy.resolveMediaOwnerTabId(
                activeTabId = "tab_12",
                currentBridgeTabId = "tab_2",
                liveMediaTabIds = setOf("tab_2"),
                isBridgePlaying = true
            )
        )

        // Thumbnail decode downsampling & orphan pruning
        assertEquals(4, TabSessionPoolPolicy.computeThumbnailSampleSize(1680, 3000, maxEdgePx = 420))
        assertEquals(
            listOf("old_1", "old_2"),
            TabSessionPoolPolicy.orphanThumbnailIds(
                openTabIds = setOf("tab_1", "tab_2"),
                storedThumbIds = setOf("tab_1", "old_1", "old_2")
            )
        )
    }

    // -------------------------------------------------------------------------
    // JOB 6: Adult-site skippable video ads & VAST/VMAP blocking
    // -------------------------------------------------------------------------

    @Test
    fun job6_blocksVideoAdTagsAndSkipsAdultPlayerAdsSafely() {
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://vast.exoclick.com/vast.xml?zone=1"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://syndication.exoclick.com/splash.php"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://a.tsyndicate.com/api/v1/video/preroll"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://cdn.html-load.com/loader.min.js"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=22"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://cdn.example.org/videos/movie.m3u8"))

        val popupJs = readProjectFile("app/src/main/assets/extensions/luma_helper/popup_guard.js")
        assertTrue(popupJs.contains("fp_ad_playing"))
        assertTrue(popupJs.contains("kt-ad-playing"))
        assertTrue(popupJs.contains("isMainVideoElementAlongsideAdVideo"))
        assertTrue(popupJs.contains("fp_skip"))
        assertTrue(popupJs.contains("kt-skip"))
        assertTrue(popupJs.contains("canplay"))

        // Preserve YouTube clean script timer-free invariant
        val ytJs = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertFalse(ytJs.contains("setTimeout("))
        assertFalse(ytJs.contains("setInterval("))
        assertFalse(ytJs.contains("MutationObserver"))
    }

    @Test
    fun zeroEmDashesInModifiedRound31Files() {
        val touched = listOf(
            "app/build.gradle.kts",
            "app/src/main/java/com/example/core/PopupBlockerPolicy.kt",
            "app/src/main/java/com/example/core/TabSessionPoolPolicy.kt",
            "app/src/main/java/com/example/engine/TabSessionManager.kt",
            "app/src/main/java/com/example/ui/BrowserViewModel.kt",
            "app/src/main/java/com/example/ui/screens/TabSwitcherScreen.kt",
            "app/src/main/assets/extensions/luma_helper/dark_mode.js",
            "app/src/main/assets/extensions/luma_helper/floating_ad_guard.js",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js",
            "app/src/test/java/com/example/Round31FixesTest.kt"
        )
        touched.forEach { path ->
            assertFalse("Em dash found in $path", readProjectFile(path).contains("\u2014"))
        }
    }
}
