package com.example

import com.example.core.AudioFocusActionType
import com.example.core.AudioFocusSignal
import com.example.core.AudioHealthStatus
import com.example.core.AudioQualitySelector
import com.example.core.AudioRecoveryPolicy
import com.example.core.AudioSessionStateMachine
import com.example.core.AudioTrackCandidate
import com.example.core.DarkWebsitePolicy
import com.example.core.DownloadDedupeTracker
import com.example.core.DownloadOrderHelper
import com.example.core.LumaThemeMode
import com.example.core.NoticeTimingPolicy
import com.example.core.PopupBlockedBannerState
import com.example.core.PopupBlockerPolicy
import com.example.core.ResolvedSiteDarkMode
import com.example.core.SiteDarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round30FixesTest {

    private fun readProjectFile(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("../$relativePath")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Missing project file: $relativePath")
        return file.readText()
    }

    // -------------------------------------------------------------------------
    // Version & integrity checks
    // -------------------------------------------------------------------------

    @Test
    fun versionIs1128WithCode30AndApplicationIdUnchanged() {
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 34"))
        assertTrue(gradle.contains("""versionName = "1.1.32""""))
    }

    // -------------------------------------------------------------------------
    // Fix 1: Adult ad patterns
    // -------------------------------------------------------------------------

    @Test
    fun adultAdDomainsAndRotatingClickTrackersAreBlocked() {
        val blockedUrls = listOf(
            "https://go.hot-india.com/click?realDomain=creative.hot-india.com&campaign=belowvid&source=BCK-BELOWVID&target=hot-india.com",
            "https://creative.hot-india.com/assets/banner.js",
            "https://trk9.hot-india.com/serve",
            "https://pxl-eu.lelylakybyhawu.com/do2/click?c=abc123",
            "https://pxl-us.randomdomain99.com/do2/click?x=1",
            "https://cdn-x.example.net/do3/click?id=99",
            "https://video.example.org/embed?campaign=belowvid&source=BCK-BELOWVID",
            "https://ads.example.org/go?realDomain=creative.hot-india.com"
        )
        for (url in blockedUrls) {
            assertTrue(
                "Expected adult/click tracker URL to be blocked: $url",
                PopupBlockerPolicy.isBlockedAdOrPopupDomain(url) ||
                    PopupBlockerPolicy.isRotatingAdultOrClickTrackerUrl(url)
            )
        }
    }

    @Test
    fun legitimateFirstPartyLinksDownloadsAndLoginArePreserved() {
        val allowedUrls = listOf(
            "https://www.google.com/search?q=android+kotlin",
            "https://accounts.google.com/ServiceLogin",
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://github.com/org/repo/releases/download/v1.0/app.apk",
            "https://example.org/files/report.pdf",
            "https://news.example.com/article/indian-cooking-spices"
        )
        for (url in allowedUrls) {
            assertFalse(
                "Expected legitimate URL to remain allowed: $url",
                PopupBlockerPolicy.isBlockedAdOrPopupDomain(url) ||
                    PopupBlockerPolicy.isRotatingAdultOrClickTrackerUrl(url)
            )
        }
    }

    @Test
    fun jsAdGuardsContainHotIndiaBelowvidAndPxlDo2ClickRules() {
        val files = listOf(
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js",
            "app/src/main/assets/extensions/luma_helper/floating_ad_guard.js"
        )
        for (path in files) {
            val content = readProjectFile(path)
            assertTrue("$path missing hot-india.com", content.contains("hot-india.com"))
            assertTrue("$path missing lelylakybyhawu.com", content.contains("lelylakybyhawu.com"))
            assertTrue("$path missing /do2/click", content.contains("/do2/click"))
            assertTrue("$path missing belowvid", content.contains("belowvid"))
        }
    }

    // -------------------------------------------------------------------------
    // Fix 2: Download speed, deduplication, and reliability
    // -------------------------------------------------------------------------

    @Test
    fun downloadDedupeBlocksRapidDuplicateTapsAndAllowsRetryAfterFinish() {
        val tracker = DownloadDedupeTracker(windowMs = 2_500L)
        assertNull(tracker.findDuplicate("https://example.com/file.zip", nowMs = 1_000L))

        tracker.register("https://example.com/file.zip", downloadId = 10L, nowMs = 1_000L)
        assertEquals(10L, tracker.findDuplicate("https://example.com/file.zip#frag", nowMs = 1_200L))

        // Still deduplicated inside the burst window even after finishing
        tracker.markFinished("https://example.com/file.zip", downloadId = 10L, nowMs = 1_500L)
        assertEquals(10L, tracker.findDuplicate("https://example.com/file.zip", nowMs = 2_000L))

        // Allowed again once burst window has elapsed
        assertNull(tracker.findDuplicate("https://example.com/file.zip", nowMs = 4_000L))
    }

    @Test
    fun startResponseDownloadDoesNotBlockOnPreProbeAndUsesFastProbeTimeouts() {
        val engineSrc = readProjectFile("app/src/main/java/com/example/engine/DownloadManagerEngine.kt")
        val startIdx = engineSrc.indexOf("fun startResponseDownload(")
        val pauseIdx = engineSrc.indexOf("fun pause(")
        assertTrue(startIdx > 0 && pauseIdx > startIdx)
        val startResponseBody = engineSrc.substring(startIdx, pauseIdx)
        assertFalse(
            "startResponseDownload must stream live body immediately without blocking on probeUrl()",
            startResponseBody.contains("probeUrl(")
        )
        assertTrue(startResponseBody.contains("dedupeTracker.findDuplicate"))
        assertTrue(startResponseBody.contains("DownloadNotificationHelper.showProgress"))
        assertTrue(NoticeTimingPolicy.FAST_PROBE_CONNECT_TIMEOUT_MS <= 4_000)
        assertTrue(NoticeTimingPolicy.FAST_PROBE_READ_TIMEOUT_MS <= 5_000)
    }

    // -------------------------------------------------------------------------
    // Fix 3 & Fix 4: Popup notice auto-dismiss and Download started notice
    // -------------------------------------------------------------------------

    @Test
    fun popupBlockedBannerMergesInPlaceAndUsesShortAutoDismissWindow() {
        assertEquals(3_000L, NoticeTimingPolicy.POPUP_BLOCKED_AUTO_DISMISS_MS)
        val first = PopupBlockedBannerState.merge(
            existing = null,
            tabId = "tab-1",
            sourceHost = "ads.example.com",
            reason = "Ad popup",
            nowMs = 1000L
        )
        assertEquals(1, first.count)
        assertEquals("Popup blocked", first.label)

        val second = PopupBlockedBannerState.merge(
            existing = first,
            tabId = "tab-1",
            sourceHost = "ads2.example.com",
            reason = "Pop-under",
            nowMs = 1500L
        )
        assertEquals(2, second.count)
        assertEquals("2 popups blocked", second.label)
        assertTrue(second.generation > first.generation)

        val otherTab = PopupBlockedBannerState.merge(
            existing = second,
            tabId = "tab-2",
            sourceHost = "other.example.com",
            reason = "Redirect popup",
            nowMs = 2000L
        )
        assertEquals(1, otherTab.count)
        assertEquals("tab-2", otherTab.tabId)
    }

    @Test
    fun downloadNoticeStaysLongerAndPinsFocusedDownloadAtTop() {
        assertTrue(NoticeTimingPolicy.DOWNLOAD_STARTED_AUTO_DISMISS_MS in 6_000L..8_000L)
        val items = listOf(101L to "a.pdf", 202L to "b.zip", 303L to "c.mp4")
        val reordered = DownloadOrderHelper.prioritizeFocused(items, 303L) { it.first }
        assertEquals(listOf(303L, 101L, 202L), reordered.map { it.first })

        val unchanged = DownloadOrderHelper.prioritizeFocused(items, 999L) { it.first }
        assertEquals(listOf(101L, 202L, 303L), unchanged.map { it.first })

        val notifSrc = readProjectFile("app/src/main/java/com/example/engine/DownloadNotificationHelper.kt")
        assertTrue(notifSrc.contains(".setContentIntent(openDownloadsIntent)"))
    }

    // -------------------------------------------------------------------------
    // Fix 5: Dark theme fallback persistence and overrides
    // -------------------------------------------------------------------------

    @Test
    fun learnedDarkFallbackPersistsPerSiteAndRespectsUserOverridesAndLightTheme() {
        val learned = DarkWebsitePolicy.withLearnedFallbackHost(
            emptySet(),
            "https://www.complex-site.example/page",
            add = true
        )
        assertTrue(DarkWebsitePolicy.isLearnedFallbackHost("https://m.complex-site.example/other", learned))
        assertTrue(DarkWebsitePolicy.isLearnedFallbackHost("https://app.complex-site.example", learned))
        assertFalse(DarkWebsitePolicy.isLearnedFallbackHost("https://other-site.example", learned))

        // AUTO uses ORIGINAL_FALLBACK when learned fallback is true
        assertEquals(
            ResolvedSiteDarkMode.ORIGINAL_FALLBACK,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "complex-site.example",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false,
                learnedOriginalFallback = true
            )
        )

        // Explicit user AMOLED override wins over learned fallback
        assertEquals(
            ResolvedSiteDarkMode.SMART_AMOLED,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "complex-site.example",
                siteMode = SiteDarkMode.AMOLED,
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false,
                learnedOriginalFallback = true
            )
        )

        // Light theme cleanly turns off dark mode
        assertEquals(
            ResolvedSiteDarkMode.OFF,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "complex-site.example",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.LUNAR_LIGHT,
                isPrivateMode = false,
                isSystemDark = false,
                hasNativeDarkSupport = false,
                learnedOriginalFallback = false
            )
        )

        val cleared = DarkWebsitePolicy.withLearnedFallbackHost(learned, "complex-site.example", add = false)
        assertFalse(DarkWebsitePolicy.isLearnedFallbackHost("complex-site.example", cleared))

        val darkJs = readProjectFile("app/src/main/assets/extensions/luma_helper/dark_mode.js")
        assertTrue(darkJs.contains("criticalFailures >= 2"))
        assertTrue(darkJs.contains("passRate < 0.85"))
        assertTrue(darkJs.contains("learnedFallbackHosts"))
    }

    // -------------------------------------------------------------------------
    // Fix 6: Audio focus, ducking, bounded recovery, quality selection
    // -------------------------------------------------------------------------

    @Test
    fun audioFocusHandlesLossTransientDuckAndGainResumeCorrectly() {
        val sm = AudioSessionStateMachine()
        sm.onFocusRequested(true)
        assertTrue(sm.hasFocus)

        // Duck keeps playing and lowers volume factor
        val duck = sm.onFocusChange(AudioFocusSignal.LOSS_TRANSIENT_CAN_DUCK, isCurrentlyPlaying = true)
        assertEquals(AudioFocusActionType.DUCK, duck.action)
        assertTrue(duck.volumeFactor < 0.5f)
        assertTrue(duck.isDucked)

        // Gain after duck restores full volume without forcing a resume toggle
        val unduck = sm.onFocusChange(AudioFocusSignal.GAIN, isCurrentlyPlaying = true)
        assertEquals(AudioFocusActionType.UNDUCK, unduck.action)
        assertEquals(1.0f, unduck.volumeFactor, 0.001f)
        assertFalse(unduck.isDucked)

        // Transient loss while playing pauses and remembers to resume on gain
        val transientLoss = sm.onFocusChange(AudioFocusSignal.LOSS_TRANSIENT, isCurrentlyPlaying = true)
        assertEquals(AudioFocusActionType.PAUSE, transientLoss.action)
        assertTrue(transientLoss.resumeOnGain)

        val resumed = sm.onFocusChange(AudioFocusSignal.GAIN, isCurrentlyPlaying = false)
        assertEquals(AudioFocusActionType.RESUME, resumed.action)
        assertFalse(resumed.resumeOnGain)

        // Permanent loss pauses and does NOT auto-resume on subsequent gain
        val permLoss = sm.onFocusChange(AudioFocusSignal.LOSS, isCurrentlyPlaying = true)
        assertEquals(AudioFocusActionType.PAUSE, permLoss.action)
        assertFalse(permLoss.resumeOnGain)

        val afterPerm = sm.onFocusChange(AudioFocusSignal.GAIN, isCurrentlyPlaying = false)
        assertEquals(AudioFocusActionType.NONE, afterPerm.action)
    }

    @Test
    fun audioRecoveryIsBoundedToSingleAttemptPreservingPosition() {
        val policy = AudioRecoveryPolicy(maxAttempts = 1)
        assertTrue(policy.onOutputFailure("sink error", positionMs = 42_500L))
        assertEquals(AudioHealthStatus.RECOVERING, policy.state.status)
        assertEquals(42_500L, policy.state.resumePositionMs)

        // Second failure exhausts retry budget and enters FAILED state
        assertFalse(policy.onOutputFailure("sink died again", positionMs = 42_800L))
        assertEquals(AudioHealthStatus.FAILED, policy.state.status)
        assertEquals("sink died again", policy.state.lastReason)

        // New playback resets health
        policy.resetForNewPlayback()
        assertEquals(AudioHealthStatus.HEALTHY, policy.state.status)
        assertEquals(0, policy.state.attemptsUsed)
    }

    @Test
    fun audioQualitySelectorPicksBestTrackAndBypassesEffectsWhenOff() {
        val tracks = listOf(
            AudioTrackCandidate(id = "low", codec = "aac", bitrateKbps = 64, channels = 2, language = "en"),
            AudioTrackCandidate(id = "opus_hi", codec = "opus", bitrateKbps = 160, channels = 2, language = "en"),
            AudioTrackCandidate(id = "flac_en", codec = "flac", bitrateKbps = 900, channels = 2, sampleRateHz = 96_000, language = "en"),
            AudioTrackCandidate(id = "flac_fr", codec = "flac", bitrateKbps = 1400, channels = 6, sampleRateHz = 96_000, language = "fr")
        )
        val bestEn = AudioQualitySelector.selectBestTrack(tracks, preferredLanguage = "en")
        assertNotNull(bestEn)
        assertEquals("flac_en", bestEn?.id)

        val bestAny = AudioQualitySelector.selectBestTrack(tracks)
        assertEquals("flac_fr", bestAny?.id)

        assertFalse(AudioQualitySelector.shouldAttachEffects(eqEnabled = false, loudnessEnabled = false))
        assertTrue(AudioQualitySelector.shouldAttachEffects(eqEnabled = true, loudnessEnabled = false))
        assertTrue(AudioQualitySelector.shouldAttachEffects(eqEnabled = false, loudnessEnabled = true))

        val audioCtrl = readProjectFile("app/src/main/java/com/example/media/AudioOutputController.kt")
        assertTrue(audioCtrl.contains("eqProbeDone"))
        assertTrue(audioCtrl.contains("loudProbeDone"))
        assertTrue(audioCtrl.contains("shouldAttachEffects"))
    }
}
