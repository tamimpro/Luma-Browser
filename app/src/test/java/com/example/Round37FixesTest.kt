package com.example

import com.example.core.BrowserSettings
import com.example.core.LumaFilterEngine
import com.example.core.MediaRenderHealthPolicy
import com.example.core.MediaServiceUpdatePolicy
import com.example.core.PrivateSessionPolicy
import com.example.core.SearchEngine
import com.example.engine.GeckoEngineManager
import com.example.media.MediaCacheKey
import com.example.media.SessionVideoBufferCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round37FixesTest {

    private fun readProjectFile(relPath: String): String {
        val candidates = listOf(File(relPath), File("..", relPath))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not find $relPath from ${File(".").absolutePath}")
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun versionBumpedOnceTo1_1_35Code37AndAppIdUnchanged() {
        assertEquals(37, BuildConfig.VERSION_CODE)
        assertEquals("1.1.35", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 37"))
        assertTrue(gradle.contains("""versionName = "1.1.35""""))
    }

    @Test
    fun mediaServiceUpdatePolicyThrottlesPositionTicksAndDispatchesMeaningfulChanges() {
        val base = MediaServiceUpdatePolicy.MediaUpdateSnapshot(
            tabId = "ytm_app",
            title = "Track One",
            artist = "Artist A",
            isPlaying = true,
            isActive = true,
            hasArtwork = true,
            artworkHash = 123,
            positionMs = 10_000L,
            durationMs = 200_000L,
            playbackRate = 1.0f,
            canSeek = true,
            isStandaloneOwner = true,
            ownerAppId = "ytm_app",
            ownerStartUrl = "https://music.youtube.com/"
        )

        // First dispatch always fires.
        assertTrue(
            MediaServiceUpdatePolicy.shouldDispatchServiceUpdate(
                prev = null, next = base, serviceRunning = true, nowMs = 1_000L, lastDispatchMs = 0L
            )
        )
        // Small 500ms tick inside 5s window should be throttled.
        assertFalse(
            MediaServiceUpdatePolicy.shouldDispatchServiceUpdate(
                prev = base, next = base.copy(positionMs = 10_500L), serviceRunning = true, nowMs = 1_500L, lastDispatchMs = 1_000L
            )
        )
        // Seek jump >= 2s must dispatch immediately.
        assertTrue(
            MediaServiceUpdatePolicy.shouldDispatchServiceUpdate(
                prev = base, next = base.copy(positionMs = 13_000L), serviceRunning = true, nowMs = 1_600L, lastDispatchMs = 1_000L
            )
        )
        // Play/pause toggle must dispatch immediately.
        assertTrue(
            MediaServiceUpdatePolicy.shouldDispatchServiceUpdate(
                prev = base, next = base.copy(isPlaying = false, positionMs = 10_200L), serviceRunning = true, nowMs = 1_200L, lastDispatchMs = 1_000L
            )
        )
        // Track title change must dispatch immediately.
        assertTrue(
            MediaServiceUpdatePolicy.shouldDispatchServiceUpdate(
                prev = base, next = base.copy(title = "Track Two"), serviceRunning = true, nowMs = 1_100L, lastDispatchMs = 1_000L
            )
        )
        // Periodic sync >= 5s dispatches.
        assertTrue(
            MediaServiceUpdatePolicy.shouldDispatchServiceUpdate(
                prev = base, next = base.copy(positionMs = 11_000L), serviceRunning = true, nowMs = 6_000L, lastDispatchMs = 1_000L
            )
        )
        // Checkpoint throttling: 5s tick skipped, 15s tick persisted, pause persisted immediately.
        assertFalse(
            MediaServiceUpdatePolicy.shouldPersistCheckpoint(
                prev = base, next = base.copy(positionMs = 11_000L), nowMs = 6_000L, lastCheckpointMs = 1_000L
            )
        )
        assertTrue(
            MediaServiceUpdatePolicy.shouldPersistCheckpoint(
                prev = base, next = base.copy(positionMs = 11_000L), nowMs = 16_000L, lastCheckpointMs = 1_000L
            )
        )
        assertTrue(
            MediaServiceUpdatePolicy.shouldPersistCheckpoint(
                prev = base, next = base.copy(isPlaying = false), nowMs = 2_000L, lastCheckpointMs = 1_000L
            )
        )
    }

    @Test
    fun youtubeCleanFixesFreezeCausesAndKeepsZeroForbiddenTokens() {
        val js = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        // Forbidden tokens must stay absent.
        assertFalse(js.contains("setTimeout"))
        assertFalse(js.contains("setInterval"))
        assertFalse(js.contains("MutationObserver"))
        assertFalse(js.contains("isPremium"))
        assertFalse(js.contains("hasPremium"))

        // restoreVolume must NOT use (video.volume || 1) which broke restoring volume=0.
        assertFalse(js.contains("(video.volume || 1)"))
        assertTrue(js.contains("typeof video.volume === \"number\""))

        // YouTube Music must not trigger hard window.location.assign crossfade handoff.
        assertTrue(js.contains("function isMusicYoutubeHost()"))
        assertTrue(js.contains("if (isShortsPage() || isMusicYoutubeHost())"))
        assertFalse(js.contains("\"ytmusic-player-bar .next-button\""))

        // Video commands previously ignored must now be handled.
        assertTrue(js.contains("msg.command === \"seek_to\""))
        assertTrue(js.contains("msg.command === \"set_ducked\""))
        assertTrue(js.contains("msg.command === \"unduck\""))
        assertTrue(js.contains("msg.command === \"request_state\""))

        // Deduplicated listeners and safe detachment on video swap.
        assertTrue(js.contains("function detachBoundVideoListeners()"))
        assertEquals(1, Regex("""addEventListener\("DOMContentLoaded"""").findAll(js).count())
        assertEquals(1, Regex("""addEventListener\("yt-navigate-finish"""").findAll(js).count())
    }

    @Test
    fun videoBufferCacheGuardsOnlineMutations() {
        val js = readProjectFile("app/src/main/assets/extensions/luma_helper/video_buffer_cache.js")
        assertTrue(js.contains("function mutationMayContainVideo(mutation)"))
        assertTrue(js.contains("node.tagName === \"VIDEO\""))
    }

    @Test
    fun tabSessionManagerAndWebAppActivityGuardTransitionsAndSeeks() {
        val tsm = readProjectFile("app/src/main/java/com/example/engine/TabSessionManager.kt")
        assertTrue(tsm.contains("MediaPlaybackBridge.beginTrackTransition()"))
        assertTrue(tsm.contains("if (mediaSessions[tabId] !== mediaSession) return@safeRun"))
        assertTrue(tsm.contains("mediaSession.seekTo(targetSec, false)"))
        assertFalse(tsm.contains("GeckoEngineManager.sendVideoCommand(\"seek_to\", targetSec)"))

        val webApp = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webApp.contains("MediaPlaybackBridge.beginTrackTransition()"))
        assertTrue(webApp.contains("if (activeMediaSession === mediaSession)"))
        assertTrue(webApp.contains("thermalStatusSevereOrHigher = thermalSevere"))
    }

    @Test
    fun filterEngineIsSameSiteAndCachesDefaultExports() {
        assertTrue(LumaFilterEngine.isSameSite("music.youtube.com", "www.youtube.com"))
        assertTrue(LumaFilterEngine.isSameSite("example.com", "sub.example.com"))
        assertFalse(LumaFilterEngine.isSameSite("example.com", "other.com"))
        assertFalse(LumaFilterEngine.isSameSite("localhost", "example.com"))

        val snap = LumaFilterEngine.compileFromTexts(
            listOf(
                "||ads.example.com^\n" +
                    "@@||ok.example.com^\n" +
                    "##.banner-ad\n" +
                    "example.com##.promo-box\n" +
                    "example.com##+js(abort-on-property-read, ads)\n"
            ),
            compiledAtMs = 100L
        )
        assertSame(snap.exportBlockedHostsForExtension(), snap.exportBlockedHostsForExtension())
        assertSame(snap.exportExceptionHostsForExtension(), snap.exportExceptionHostsForExtension())
        assertSame(snap.exportGlobalCosmeticSelectors(), snap.exportGlobalCosmeticSelectors())
        assertSame(snap.exportCosmeticByHost(), snap.exportCosmeticByHost())
        assertSame(snap.exportScriptletsByHost(), snap.exportScriptletsByHost())
    }

    @Test
    fun filterListManagerUses1_1_35UaAndConditional304() {
        val flm = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.contains("LumaBrowser/1.1.35"))
        assertTrue(flm.contains("If-None-Match"))
        assertTrue(flm.contains("If-Modified-Since"))
        assertTrue(flm.contains("HTTP_NOT_MODIFIED"))
    }

    @Test
    fun geckoEngineManagerCoalescesYamlCachesFilterJsonAndUsesProfileHardwareDecode() {
        val gem = readProjectFile("app/src/main/java/com/example/engine/GeckoEngineManager.kt")
        assertTrue(gem.contains("newSingleThreadExecutor"))
        assertTrue(gem.contains("pushDarkModeToExtension"))
        assertTrue(gem.contains("ensureCachedFilterJson"))

        val yaml = GeckoEngineManager.buildRuntimeConfigYaml(BrowserSettings())
        val expectedHw = MediaRenderHealthPolicy.BALANCED_PROFILE.forceHardwareDecode
        assertTrue(yaml.contains("media.hardware-video-decoding.force-enabled: $expectedHw"))
        assertTrue(yaml.contains("gfx.canvas.accelerated: true"))
    }

    @Test
    fun backgroundJsAndDarkModeJsOptimizationsPresent() {
        val bg = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bg.contains("function isBlockedAdRequestUrl(url, preHost, preLower)"))
        assertTrue(bg.contains("isBlockedAdRequestUrl(details.url, reqHost, lowerUrl)"))
        assertTrue(bg.contains("rememberedAdDomainSetsBySite"))
        assertTrue(bg.contains("lastCosmeticBroadcastSig"))
        assertTrue(bg.contains("lastDarkVersionByTab"))

        val dark = readProjectFile("app/src/main/assets/extensions/luma_helper/dark_mode.js")
        assertTrue(dark.contains("const MAX_PENDING_NODES = 400;"))
        assertTrue(dark.contains("let pendingNodes = new Set();"))
        assertTrue(dark.contains("lastSpaRouteKey"))
    }

    @Test
    fun sessionVideoBufferCachePreservesOrderAndExitCleanupRespectsBackgroundPlayback() {
        val cache = SessionVideoBufferCache(maxTotalBytes = 1024L, lowStorageBytesCap = 512L)
        val key = MediaCacheKey(
            profileId = "default",
            isPrivate = false,
            tabId = "tab1",
            mediaIdentity = "https://example.com/song.mp4"
        )
        assertTrue(cache.putSegment(key, 0L, ByteArray(10)))
        assertTrue(cache.putSegment(key, 10L, ByteArray(10)))
        assertTrue(cache.putSegment(key, 5L, ByteArray(5)))
        val entry = cache.getEntry(key)
        assertEquals(listOf(0L, 5L, 10L), entry?.segments?.map { it.startByte })

        val cacheOpt = readProjectFile("app/src/main/java/com/example/data/CacheOptimizer.kt")
        assertTrue(cacheOpt.contains("!com.example.media.MediaPlaybackBridge.mediaInfo.value.isPlaying"))
    }

    @Test
    fun doNotRegressSearchLabelsAndAdblockBranding() {
        assertEquals("Brave Search", SearchEngine.BRAVE.displayName)
        assertEquals("Brave (Recommended)", PrivateSessionPolicy.BRAVE_LABEL)
        assertEquals("Startpage (Best in class)", PrivateSessionPolicy.STARTPAGE_LABEL)

        val adblockUi = readProjectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt")
        val adblockStart = adblockUi.indexOf("FilterListManager")
        assertTrue(adblockStart >= 0)
        assertFalse(adblockUi.substring(adblockStart).contains("brave", ignoreCase = true))
    }
}
