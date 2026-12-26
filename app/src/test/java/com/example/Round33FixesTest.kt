package com.example

import com.example.core.AodVisualPolicy
import com.example.core.BackgroundPlaybackPolicy
import com.example.core.GoogleDomainPolicy
import com.example.core.MediaRenderHealthPolicy
import com.example.core.PopupBlockerPolicy
import com.example.core.PullToRefreshPolicy
import com.example.core.VfxRenderMode
import com.example.core.WebAppPolicy
import com.example.media.MediaCacheKey
import com.example.media.SessionVideoBufferCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round33FixesTest {

    private fun readProjectFile(relativePath: String): String {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        val found = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
        return found.readText(Charsets.UTF_8)
    }

    // -------------------------------------------------------------------------
    // Version & baseline guardrails (1.1.31 / versionCode 33)
    // -------------------------------------------------------------------------

    @Test
    fun versionBumpedOnceAndApplicationIdPreserved() {
        assertEquals(41, BuildConfig.VERSION_CODE)
        assertEquals("1.1.39", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 41"))
        assertTrue(gradle.contains("""versionName = "1.1.39""""))
    }

    // -------------------------------------------------------------------------
    // JOB 1: Block agl002.online & fygonotabozyju.com + safe pattern variants
    // -------------------------------------------------------------------------

    @Test
    fun job1_blocksExactAndVariantAdHostsWithoutFalsePositives() {
        val blockedUrls = listOf(
            "https://v-c.spix.agl002.online/js/ad.js",
            "https://spix.agl002.online/tag",
            "https://agl002.online/pop",
            "https://x-y.node.agl109.online/click",
            "https://cdn.agl07.xyz/banner.js",
            "https://a1.agl999.click/r",
            "https://cdn.fygonotabozyju.com/static/pop.js",
            "https://fygonotabozyju.com/script.js",
            "https://edge2.fygonotabozyju.net/loader.js"
        )
        for (url in blockedUrls) {
            assertTrue("Expected blocked in GoogleDomainPolicy: $url", GoogleDomainPolicy.isKnownAdOrTrackerHost(url))
            assertTrue("Expected blocked in PopupBlockerPolicy: $url", PopupBlockerPolicy.isRotatingAdultOrClickTrackerUrl(url))
        }

        val legitUrls = listOf(
            "https://www.google.com/search?q=android",
            "https://accounts.google.com/ServiceLogin",
            "https://www.gstatic.com/images/branding/product/ico/googleg_lodp.ico",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://music.youtube.com/",
            "https://cdn.example.com/assets/app.js",
            "https://eagles.online/tickets",
            "https://cdn.jsdelivr.net/npm/react/index.js"
        )
        for (url in legitUrls) {
            assertFalse("Expected allowed in GoogleDomainPolicy: $url", GoogleDomainPolicy.isKnownAdOrTrackerHost(url))
            assertFalse("Expected allowed in PopupBlockerPolicy: $url", PopupBlockerPolicy.isRotatingAdultOrClickTrackerUrl(url))
        }
    }

    @Test
    fun job1_jsExtensionsEnforceSameHostsAndPatterns() {
        val bg = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        val pg = readProjectFile("app/src/main/assets/extensions/luma_helper/popup_guard.js")
        val fg = readProjectFile("app/src/main/assets/extensions/luma_helper/floating_ad_guard.js")
        for (source in listOf(bg, pg, fg)) {
            assertTrue(source.contains("v-c.spix.agl002.online"))
            assertTrue(source.contains("cdn.fygonotabozyju.com"))
            assertTrue(source.contains("AGL_AD_HOST_RE"))
            assertTrue(source.contains("FYGONOTABOZYJU_HOST_RE"))
        }
    }

    // -------------------------------------------------------------------------
    // JOB 2: Smooth media rendering, bounded buffers, cleanup & degrade policy
    // -------------------------------------------------------------------------

    @Test
    fun job2_mediaRenderHealthPolicyScalesDownSafely() {
        val balanced = MediaRenderHealthPolicy.BALANCED_PROFILE
        val constrained = MediaRenderHealthPolicy.CONSTRAINED_PROFILE
        assertTrue(balanced.videoEvictionThresholdBytes < 209715200)
        assertTrue(balanced.mediaCacheSizeKb < 512000)
        assertTrue(constrained.videoEvictionThresholdBytes < balanced.videoEvictionThresholdBytes)
        assertTrue(constrained.audioEvictionThresholdBytes < balanced.audioEvictionThresholdBytes)
        assertTrue(constrained.mediaCacheSizeKb < balanced.mediaCacheSizeKb)
        assertTrue(constrained.videoQueueDefaultSize < balanced.videoQueueDefaultSize)
        assertFalse(constrained.forceHardwareDecode)
        assertFalse(constrained.forceLayerAcceleration)

        assertEquals(constrained, MediaRenderHealthPolicy.resolveProfile(isLowRamDevice = true))
        assertEquals(constrained, MediaRenderHealthPolicy.resolveProfile(isPowerSaveMode = true))
        assertEquals(constrained, MediaRenderHealthPolicy.resolveProfile(thermalStatusSevereOrHigher = true))
        assertEquals(constrained, MediaRenderHealthPolicy.resolveProfile(trimMemoryLevel = 15))
        assertEquals(balanced, MediaRenderHealthPolicy.resolveProfile(trimMemoryLevel = 0))
    }

    @Test
    fun job2_sessionVideoBufferCacheTrimsUnderMemoryPressure() {
        assertEquals(48L * 1024L * 1024L, SessionVideoBufferCache.DEFAULT_MAX_BYTES)
        assertEquals(12L * 1024L * 1024L, SessionVideoBufferCache.DEFAULT_LOW_STORAGE_CAP_BYTES)
        val cache = SessionVideoBufferCache(maxTotalBytes = 1024L, lowStorageBytesCap = 256L)
        val keyA = MediaCacheKey("p1", false, "t1", "videoA")
        val keyB = MediaCacheKey("p1", false, "t2", "videoB")
        assertTrue(cache.putSegment(keyA, 0L, ByteArray(200), activePlaybackByte = 0L))
        assertTrue(cache.putSegment(keyB, 0L, ByteArray(200), activePlaybackByte = -1L))
        cache.trimForMemoryPressure(aggressive = true)
        assertNotNull("Active protected segment must survive trim", cache.getEntry(keyA))
        assertNull("Unprotected idle segment should be evicted on aggressive trim", cache.getEntry(keyB))
    }

    @Test
    fun job2_contentScriptsCleanUpTimersAndObserversOnPagehide() {
        val vbc = readProjectFile("app/src/main/assets/extensions/luma_helper/video_buffer_cache.js")
        val fg = readProjectFile("app/src/main/assets/extensions/luma_helper/floating_ad_guard.js")
        val pg = readProjectFile("app/src/main/assets/extensions/luma_helper/popup_guard.js")
        val dm = readProjectFile("app/src/main/assets/extensions/luma_helper/dark_mode.js")
        for (src in listOf(vbc, fg, pg, dm)) {
            assertTrue("Expected pagehide cleanup handler", src.contains("pagehide"))
            assertTrue("Expected beforeunload cleanup handler", src.contains("beforeunload"))
        }
        assertTrue(vbc.contains("rootObserver.disconnect()"))
        assertTrue(fg.contains("lifecycleTimers"))
        assertTrue(pg.contains("cleanupPopupGuard"))
        assertTrue(dm.contains("cleanupDarkMode"))
    }

    // -------------------------------------------------------------------------
    // JOB 3: Persistent shortcut background play, owner arbitration & recovery
    // -------------------------------------------------------------------------

    @Test
    fun job3_mediaOwnerArbitrationPreventsBrowserHijackingPlayingShortcut() {
        assertTrue(BackgroundPlaybackPolicy.isStandaloneOwnerId(WebAppPolicy.YOUTUBE_APP_ID))
        assertTrue(BackgroundPlaybackPolicy.isStandaloneOwnerId(WebAppPolicy.YOUTUBE_MUSIC_APP_ID))
        assertTrue(BackgroundPlaybackPolicy.isStandaloneOwnerId("luma_pwa_abc123"))
        assertFalse(BackgroundPlaybackPolicy.isStandaloneOwnerId("tab-123"))

        // Passive metadata/activation from a browser tab must NOT steal an actively playing shortcut.
        assertFalse(
            BackgroundPlaybackPolicy.shouldAllowMediaOwnerTakeover(
                currentOwnerId = WebAppPolicy.YOUTUBE_MUSIC_APP_ID,
                incomingOwnerId = "tab-99",
                isCurrentPlaying = true,
                incomingExplicitPlay = false
            )
        )
        // Explicit user play always takes ownership.
        assertTrue(
            BackgroundPlaybackPolicy.shouldAllowMediaOwnerTakeover(
                currentOwnerId = WebAppPolicy.YOUTUBE_MUSIC_APP_ID,
                incomingOwnerId = "tab-99",
                isCurrentPlaying = true,
                incomingExplicitPlay = true
            )
        )
        // Paused shortcut may yield cleanly.
        assertTrue(
            BackgroundPlaybackPolicy.shouldAllowMediaOwnerTakeover(
                currentOwnerId = WebAppPolicy.YOUTUBE_APP_ID,
                incomingOwnerId = "tab-99",
                isCurrentPlaying = false,
                incomingExplicitPlay = false
            )
        )
    }

    @Test
    fun job3_permissionSummaryAndRecoveryHooksWired() {
        assertNull(BackgroundPlaybackPolicy.buildMissingPermissionSummary(true, true))
        assertNotNull(BackgroundPlaybackPolicy.buildMissingPermissionSummary(false, true))
        assertNotNull(BackgroundPlaybackPolicy.buildMissingPermissionSummary(true, false))
        assertNotNull(BackgroundPlaybackPolicy.buildMissingPermissionSummary(false, false))

        val service = readProjectFile("app/src/main/java/com/example/media/MediaPlaybackService.kt")
        assertTrue(service.contains("saveCheckpoint"))
        assertTrue(service.contains("loadCheckpoint"))
        assertTrue(service.contains("clearCheckpoint"))
        assertTrue(service.contains("isStandaloneOwner"))

        val webApp = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webApp.contains("override fun onCrash("))
        assertTrue(webApp.contains("override fun onKill("))
        assertTrue(webApp.contains("splashFailsafeJob"))
        assertTrue(webApp.contains("POST_NOTIFICATIONS"))
        assertTrue(webApp.contains("BatteryOptimizationHelper"))
        assertTrue(webApp.contains("geckoViewRef?.releaseSession()"))
        // onPause must NOT turn off standalone mode during screen lock/background play.
        val onPauseBlock = webApp.substringAfter("override fun onPause()").substringBefore("override fun onTrimMemory")
        assertFalse(onPauseBlock.contains("notifyStandaloneAppMode(false"))
    }

    // -------------------------------------------------------------------------
    // JOB 4: Shared shortcut storage & safe orphan cleanup
    // -------------------------------------------------------------------------

    @Test
    fun job4_webAppRegistrySharesRuntimeAndPrunesOrphans() {
        val reg = readProjectFile("app/src/main/java/com/example/data/WebAppRegistry.kt")
        assertTrue(reg.contains("pruneOrphanedAssets"))
        assertTrue(reg.contains("downloaded.recycle()"))
        val webApp = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webApp.contains("GeckoEngineManager.getOrCreateRuntime"))
        assertTrue(webApp.contains("shared browser storage"))
        assertFalse(webApp.contains("\"Remove shortcut data\""))
    }

    // -------------------------------------------------------------------------
    // JOB 5: Static low-power glow VFX fallback on limited/power-save devices
    // -------------------------------------------------------------------------

    @Test
    fun job5_vfxFallsBackToStaticLowPowerGlow() {
        assertEquals(VfxRenderMode.ANIMATED_MEDIUM_FAST, AodVisualPolicy.resolveVfxRenderMode())
        assertEquals(
            VfxRenderMode.STATIC_LOW_POWER_GLOW,
            AodVisualPolicy.resolveVfxRenderMode(isPowerSaveActive = true)
        )
        assertEquals(
            VfxRenderMode.STATIC_LOW_POWER_GLOW,
            AodVisualPolicy.resolveVfxRenderMode(isLowRamDevice = true)
        )
        assertEquals(
            VfxRenderMode.STATIC_LOW_POWER_GLOW,
            AodVisualPolicy.resolveVfxRenderMode(reduceMotionEnabled = true)
        )
        assertEquals(
            VfxRenderMode.STATIC_LOW_POWER_GLOW,
            AodVisualPolicy.resolveVfxRenderMode(renderErrorOccurred = true)
        )

        val aod = readProjectFile("app/src/main/java/com/example/media/AodVisualActivity.kt")
        assertTrue(aod.contains("StaticLowPowerGlow"))
        assertTrue(aod.contains("vfx_static_low_power_glow"))
        assertTrue(aod.contains("if (isStaticFallback) return@LaunchedEffect"))
        assertTrue(aod.contains("ANIMATOR_DURATION_SCALE"))
        assertTrue(aod.contains("isLowRamDevice"))
        assertFalse(aod.contains("FLAG_TURN_SCREEN_ON"))
        assertFalse(aod.contains("requestDismissKeyguard"))
    }

    // -------------------------------------------------------------------------
    // JOB 6: Pull-to-refresh for shortcuts paused during Shorts and video drags
    // -------------------------------------------------------------------------

    @Test
    fun job6_pullToRefreshRespectsShortsFullscreenPipAndVideoDrag() {
        assertTrue(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                pointerCount = 1,
                currentUrl = "https://m.youtube.com/"
            )
        )
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = false,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false
            )
        )
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = true,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false
            )
        )
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                currentUrl = "https://m.youtube.com/shorts/abc123"
            )
        )
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = true,
                isMenuOpen = false,
                isRefreshing = false
            )
        )
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = true,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false
            )
        )
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                pointerCount = 2
            )
        )

        assertTrue(PullToRefreshPolicy.isVerticalDownwardGesture(dx = 10f, dy = 40f))
        assertFalse(PullToRefreshPolicy.isVerticalDownwardGesture(dx = 30f, dy = 30f))
        assertTrue(PullToRefreshPolicy.computePullOffset(1000f) <= PullToRefreshPolicy.MAX_PULL_OFFSET_PX)
        assertTrue(PullToRefreshPolicy.shouldTriggerRefresh(PullToRefreshPolicy.DEFAULT_TRIGGER_THRESHOLD_PX))
        assertFalse(PullToRefreshPolicy.shouldTriggerRefresh(PullToRefreshPolicy.DEFAULT_TRIGGER_THRESHOLD_PX, isRefreshing = true))

        val yt = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(yt.contains("isDraggingMedia"))
        assertTrue(yt.contains("atTop"))
        assertTrue(yt.contains("isShorts"))
        assertFalse(yt.contains("setTimeout"))
        assertFalse(yt.contains("setInterval"))
        assertFalse(yt.contains("MutationObserver"))
        assertFalse(yt.contains("isPremium"))
        assertFalse(yt.contains("hasPremium"))
    }

    // -------------------------------------------------------------------------
    // Hygiene: zero em dashes and single requestedOrientation sink invariants
    // -------------------------------------------------------------------------

    @Test
    fun hygiene_noEmDashesInRound33Files() {
        val paths = listOf(
            "app/src/main/java/com/example/core/PrivacyConfig.kt",
            "app/src/main/java/com/example/core/PopupBlockerPolicy.kt",
            "app/src/main/java/com/example/core/MediaRenderHealthPolicy.kt",
            "app/src/main/java/com/example/core/BackgroundPlaybackPolicy.kt",
            "app/src/main/java/com/example/core/AodVisualPolicy.kt",
            "app/src/main/java/com/example/core/PullToRefreshPolicy.kt",
            "app/src/main/java/com/example/media/SessionVideoBufferCache.kt",
            "app/src/main/java/com/example/media/MediaPlaybackService.kt",
            "app/src/main/java/com/example/media/AodVisualActivity.kt",
            "app/src/main/java/com/example/data/WebAppRegistry.kt",
            "app/src/main/java/com/example/webapp/WebAppActivity.kt",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js",
            "app/src/main/assets/extensions/luma_helper/floating_ad_guard.js",
            "app/src/main/assets/extensions/luma_helper/video_buffer_cache.js",
            "app/src/main/assets/extensions/luma_helper/dark_mode.js",
            "app/src/main/assets/extensions/luma_helper/youtube_clean.js",
            "app/src/test/java/com/example/Round33FixesTest.kt"
        )
        for (p in paths) {
            assertFalse("Em dash found in $p", readProjectFile(p).contains('\u2014'))
        }
    }
}
