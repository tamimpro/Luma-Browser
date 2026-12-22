package com.example

import com.example.core.AddressBarScrollPolicy
import com.example.core.AddressBarScrollState
import com.example.core.AstronomyCalculator
import com.example.core.BrowserSettings
import com.example.core.CrossfadeConfig
import com.example.core.CrossfadePhase
import com.example.core.CrossfadePolicy
import com.example.core.CrossfadeState
import com.example.core.FullscreenEffect
import com.example.core.FullscreenOrientation
import com.example.core.FullscreenState
import com.example.core.FullscreenStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class Round13FixesTest {

    // -------------------------------------------------------------------------
    // Bug 1 & 5: Anchor-based smooth scroll hiding & reveal + short page safety
    // -------------------------------------------------------------------------
    @Test
    fun `slow smooth downward scroll accumulates delta and hides bar`() {
        var state = AddressBarScrollPolicy.onPageMetrics(
            current = AddressBarScrollState(),
            scrollHeightPx = 3000,
            viewportHeightPx = 800
        )
        assertTrue(state.isVisible)

        // Small 6px steps (below single-frame HIDE_DELTA_PX) must still accumulate and hide the bar
        for (y in 6..60 step 6) {
            state = AddressBarScrollPolicy.onScroll(state, scrollY = y, isFullscreen = false)
        }
        assertFalse("URL bar must hide after accumulated downward scroll", state.isVisible)

        // Small -5px upward steps must accumulate and smoothly reveal the bar
        for (y in 55 downTo 30 step 5) {
            state = AddressBarScrollPolicy.onScroll(state, scrollY = y, isFullscreen = false)
        }
        assertTrue("URL bar must reveal after accumulated upward scroll", state.isVisible)
    }

    @Test
    fun `short non-scrollable page never hides URL bar`() {
        var state = AddressBarScrollPolicy.onPageMetrics(
            current = AddressBarScrollState(),
            scrollHeightPx = 900,
            viewportHeightPx = 800
        )
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 80, isFullscreen = false)
        assertTrue(state.isVisible)
    }

    @Test
    fun `back press reveals hidden URL bar before navigating back`() {
        val hidden = AddressBarScrollState(isVisible = false, lastScrollY = 500)
        val (next, consumed) = AddressBarScrollPolicy.onBackPressed(
            current = hidden,
            isHomepage = false,
            isFullscreen = false
        )
        assertTrue(consumed)
        assertTrue(next.isVisible)
    }

    // -------------------------------------------------------------------------
    // Bug 2: Fullscreen settings dismissal must not exit fullscreen or rotate
    // -------------------------------------------------------------------------
    @Test
    fun `closing in-player settings overlay keeps fullscreen and orientation intact`() {
        val activeFs = FullscreenState(
            isFullscreen = true,
            fullscreenTabId = "tab-yt",
            orientation = FullscreenOrientation.LANDSCAPE,
            chromeHidden = true,
            keepScreenOn = true
        )
        val guarded = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
            current = activeFs,
            tabId = "tab-yt",
            activeTabId = "tab-yt",
            entered = false,
            settingsOverlayWasOpen = true,
            explicitExitRequested = false
        )
        assertTrue("Must remain in fullscreen when closing settings", guarded.state.isFullscreen)
        assertEquals(FullscreenOrientation.LANDSCAPE, guarded.state.orientation)
        assertEquals(FullscreenEffect.None, guarded.effect)

        // Explicit exit button DOES exit fullscreen
        val exited = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
            current = activeFs,
            tabId = "tab-yt",
            activeTabId = "tab-yt",
            entered = false,
            settingsOverlayWasOpen = true,
            explicitExitRequested = true
        )
        assertFalse(exited.state.isFullscreen)
        assertEquals(FullscreenOrientation.PORTRAIT, exited.state.orientation)
        assertTrue(exited.effect is FullscreenEffect.RestoreOrientation)
        val restore = exited.effect as FullscreenEffect.RestoreOrientation
        assertEquals(FullscreenOrientation.PORTRAIT, restore.targetOrientation)
        assertTrue(restore.holdTargetUntilUprightOrSettle)
    }

    @Test
    fun `same youtube video query or hash change keeps fullscreen active`() {
        assertTrue(
            FullscreenStateMachine.isSameDocumentForFullscreen(
                "https://m.youtube.com/watch?v=abc123&t=10s",
                "https://m.youtube.com/watch?v=abc123&vq=hd720"
            )
        )
        assertTrue(
            FullscreenStateMachine.isSameDocumentForFullscreen(
                "https://example.com/video",
                "https://example.com/video#settings"
            )
        )
        assertFalse(
            FullscreenStateMachine.isSameDocumentForFullscreen(
                "https://m.youtube.com/watch?v=abc123",
                "https://m.youtube.com/watch?v=xyz789"
            )
        )
    }

    // -------------------------------------------------------------------------
    // Bug 3: Spotify-style single-session crossfade policy
    // -------------------------------------------------------------------------
    @Test
    fun `default settings enable background play and 5s crossfade`() {
        val defaults = BrowserSettings()
        assertTrue(defaults.backgroundPlayEnabled)
        assertTrue(defaults.backgroundCrossfadeEnabled)
        assertEquals(5, defaults.backgroundCrossfadeSeconds)
    }

    @Test
    fun `crossfade preloads, fades out smoothly, hands off, fades in, and cancels cleanly`() {
        val cfg = CrossfadeConfig(
            backgroundPlayEnabled = true,
            crossfadeEnabled = true,
            leadSeconds = 5
        )
        val url1 = "https://m.youtube.com/watch?v=one"
        val url2 = "https://m.youtube.com/watch?v=two"

        // Preload window (remaining = 12s <= 5 + 10)
        val preloading = CrossfadePolicy.onPlaybackTick(
            current = CrossfadeState(sourceUrl = url1),
            config = cfg,
            sourceUrl = url1,
            durationSec = 100.0,
            currentTimeSec = 88.0,
            isPaused = false,
            nextUrl = url2,
            nextTitle = "Second Track"
        )
        assertEquals(CrossfadePhase.PRELOADING, preloading.phase)
        assertEquals(1f, preloading.currentVolume, 0.001f)

        // Fade-out midpoint (remaining = 2.5s of 5s)
        val fading = CrossfadePolicy.onPlaybackTick(
            current = preloading,
            config = cfg,
            sourceUrl = url1,
            durationSec = 100.0,
            currentTimeSec = 97.5,
            isPaused = false,
            nextUrl = url2,
            nextTitle = "Second Track"
        )
        assertEquals(CrossfadePhase.FADING_OUT, fading.phase)
        assertTrue(fading.currentVolume in 0.65f..0.75f) // cos(pi/4) ~ 0.707

        // Handoff near end
        val handoff = CrossfadePolicy.onPlaybackTick(
            current = fading,
            config = cfg,
            sourceUrl = url1,
            durationSec = 100.0,
            currentTimeSec = 99.8,
            isPaused = false,
            nextUrl = url2,
            nextTitle = "Second Track"
        )
        assertEquals(CrossfadePhase.HANDOFF, handoff.phase)
        assertEquals(0f, handoff.currentVolume, 0.001f)

        // Cancel on pause restores full volume immediately
        val cancelled = CrossfadePolicy.onPlaybackTick(
            current = fading,
            config = cfg,
            sourceUrl = url1,
            durationSec = 100.0,
            currentTimeSec = 97.5,
            isPaused = true,
            nextUrl = url2,
            nextTitle = "Second Track"
        )
        assertEquals(CrossfadePhase.CANCELLED, cancelled.phase)
        assertEquals(1f, cancelled.currentVolume, 0.001f)

        // Network/handoff failure fallback restores full volume without silence loop
        val fallback = CrossfadePolicy.onHandoffFailureOrTimeout(handoff)
        assertEquals(CrossfadePhase.FALLBACK_WAIT, fallback.phase)
        assertEquals(1f, fallback.currentVolume, 0.001f)

        // Incoming track fades in smoothly via equal-power curve
        val incomingStart = CrossfadePolicy.onIncomingTrackStarted(url2, cfg)
        assertEquals(CrossfadePhase.FADING_IN, incomingStart.phase)
        val incomingDone = CrossfadePolicy.onPlaybackTick(
            current = incomingStart,
            config = cfg,
            sourceUrl = url2,
            durationSec = 120.0,
            currentTimeSec = 6.0,
            isPaused = false,
            nextUrl = null,
            nextTitle = null
        )
        assertEquals(CrossfadePhase.IDLE, incomingDone.phase)
        assertEquals(1f, incomingDone.currentVolume, 0.001f)
    }

    // -------------------------------------------------------------------------
    // Bug 7: Default sky/astronomy card uses Tangail, never Los Angeles
    // -------------------------------------------------------------------------
    @Test
    fun `default astronomy uses Tangail Dhaka even when device timezone is Los Angeles`() {
        val instant = Instant.parse("2026-12-19T12:00:00Z")
        val snap = AstronomyCalculator.computeDefault(
            deviceZone = ZoneId.of("America/Los_Angeles"),
            nowInstant = instant
        )
        assertFalse(snap.usingGpsLocation)
        assertTrue("Expected Tangail in locationLabel, got: ${snap.locationLabel}", snap.locationLabel.contains("Tangail"))
        assertTrue("Expected Dhaka in locationLabel, got: ${snap.locationLabel}", snap.locationLabel.contains("Dhaka"))
        assertTrue("Expected honest device TZ disclosure", snap.locationLabel.contains("America/Los_Angeles"))
        assertTrue("Expected truthful non-live-weather source label", snap.sourceLabel.contains("not live weather"))
        assertEquals("Asia/Dhaka", snap.timezoneId)
    }

    @Test
    fun `Asia Dhaka preset resolves to Tangail Dhaka`() {
        val zdt = ZonedDateTime.of(2026, 12, 19, 12, 0, 0, 0, ZoneId.of("Asia/Dhaka"))
        val snap = AstronomyCalculator.compute(now = zdt)
        assertFalse(snap.usingGpsLocation)
        assertTrue(snap.locationLabel.contains("Tangail"))
        assertTrue(snap.locationLabel.contains("Dhaka"))
        assertFalse(snap.locationLabel.contains("Los Angeles"))
    }

    // -------------------------------------------------------------------------
    // Bug 8: Versioned thumbnail cache key invalidates overwritten URLs
    // -------------------------------------------------------------------------
    @Test
    fun `thumbnail memory cache key incorporates lastModified and url`() {
        val k1 = com.example.ui.screens.ThumbnailMemoryCache.buildKey("/files/thumbnails/t1.jpg", 100L, "https://a.com")
        val k2 = com.example.ui.screens.ThumbnailMemoryCache.buildKey("/files/thumbnails/t1.jpg", 200L, "https://a.com")
        val k3 = com.example.ui.screens.ThumbnailMemoryCache.buildKey("/files/thumbnails/t1.jpg", 200L, "https://b.com")
        assertTrue(k1 != k2)
        assertTrue(k2 != k3)
    }

    // -------------------------------------------------------------------------
    // Extension JS invariants: zero timers/MutationObserver in youtube_clean.js
    // -------------------------------------------------------------------------
    @Test
    fun `youtube_clean js preserves zero-timer invariants and adds scroll, overlay, crossfade`() {
        val script = File("src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        assertTrue(script.contains("exportFunction"))
        assertTrue(script.contains("ytm-promoted-sparkles-web-renderer"))
        assertTrue(script.contains("ytm-promoted-video-renderer"))
        assertTrue(script.contains(".ytp-ad-overlay-container"))
        assertTrue(script.contains("page_scroll_metrics"))
        assertTrue(script.contains("close_player_overlay"))
        assertTrue(script.contains("crossfade_state"))
        assertFalse("Must never use setInterval", script.contains("setInterval"))
        assertFalse("Must never use setTimeout", script.contains("setTimeout"))
        assertFalse("Must never use MutationObserver", script.contains("MutationObserver"))
    }

    @Test
    fun `version bump is 1_1_22 versionCode 24`() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(24, BuildConfig.VERSION_CODE)
        assertEquals("1.1.22", BuildConfig.VERSION_NAME)
    }
}
