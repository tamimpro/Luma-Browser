package com.example.core

import com.example.ui.components.LumaMotion
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebRequestError
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FullscreenSeekAndUnblockTest {

    private fun assetsDir(): File {
        val direct = File("src/main/assets")
        if (direct.exists()) return direct
        val fromRoot = File("app/src/main/assets")
        if (fromRoot.exists()) return fromRoot
        error("Could not locate app/src/main/assets")
    }

    @Test
    fun `cross-origin iframe video state preserves tabUrl converges honestly on seek and protects against empty subframe overwrite`() {
        val initial = FullscreenVideoState.fromBridgeJson(
            json = JSONObject().apply {
                put("pageUrl", "https://cdn-player.thirdparty.net/embed/9912")
                put("tabUrl", "https://videos.example.org/watch/9912")
                put("hasVideo", true)
                put("title", "Documentary")
                put("paused", false)
                put("currentTime", 30.0)
                put("duration", 600.0)
                put("canSeek", true)
            },
            tabId = "tab-embed",
            fallbackTitle = "Watch",
            previous = FullscreenVideoState(),
            activeTabUrl = "https://videos.example.org/watch/9912"
        )
        assertTrue(initial.hasActiveVideo)
        assertTrue(initial.showNativeOverlay)
        assertTrue(initial.showSeekBar)
        assertTrue(initial.showDoubleTapSeek)
        assertEquals("https://videos.example.org/watch/9912", initial.tabUrl)

        // An empty subframe update for the same tab must NOT clobber the active iframe video state
        val emptySubframe = FullscreenVideoState.fromBridgeJson(
            json = JSONObject().apply {
                put("pageUrl", "https://ads-or-wrapper.example.org/blank")
                put("hasVideo", false)
            },
            tabId = "tab-embed",
            fallbackTitle = "Watch",
            previous = initial,
            activeTabUrl = "https://videos.example.org/watch/9912"
        )
        assertTrue(emptySubframe.hasActiveVideo)
        assertEquals(30.0, emptySubframe.currentTimeSec, 0.01)

        // Optimistic pending seek stays smooth until seekConfirmed arrives with the real converged position
        val withPendingSeek = initial.copy(
            currentTimeSec = 40.0,
            seekPendingUntilMs = System.currentTimeMillis() + 2_000L
        )
        val staleTick = FullscreenVideoState.fromBridgeJson(
            json = JSONObject().apply {
                put("pageUrl", "https://cdn-player.thirdparty.net/embed/9912")
                put("hasVideo", true)
                put("currentTime", 30.5)
                put("duration", 600.0)
                put("canSeek", true)
                put("seekConfirmed", false)
            },
            tabId = "tab-embed",
            fallbackTitle = "Watch",
            previous = withPendingSeek
        )
        assertEquals(40.0, staleTick.currentTimeSec, 0.01)

        val confirmedTick = FullscreenVideoState.fromBridgeJson(
            json = JSONObject().apply {
                put("pageUrl", "https://cdn-player.thirdparty.net/embed/9912")
                put("hasVideo", true)
                put("currentTime", 39.8)
                put("duration", 600.0)
                put("canSeek", true)
                put("seekConfirmed", true)
            },
            tabId = "tab-embed",
            fallbackTitle = "Watch",
            previous = withPendingSeek
        )
        assertEquals(39.8, confirmedTick.currentTimeSec, 0.01)
        assertEquals(0L, confirmedTick.seekPendingUntilMs)
    }

    @Test
    fun `webextension scripts support Shadow DOM players real seek confirmation max quality and header capture`() {
        val extDir = File(assetsDir(), "extensions/luma_helper")
        val guardJs = File(extDir, "popup_guard.js").readText()
        val bgJs = File(extDir, "background.js").readText()

        assertTrue("popup_guard.js must traverse open shadow roots", guardJs.contains("querySelectorAllDeep"))
        assertTrue("popup_guard.js must use real seek confirmation", guardJs.contains("performRealSeek") && guardJs.contains("video_command_ack"))
        assertTrue("popup_guard.js must remove artificial quality caps", guardJs.contains("removeArtificialQualityCaps"))
        assertTrue("popup_guard.js must select maximum audio rendition", guardJs.contains("selectMaximumAudioQuality"))
        assertTrue("background.js must capture headers for multi-thread downloads", bgJs.contains("onSendHeaders") && bgJs.contains("request_headers_hint"))
        assertTrue("background.js must attach tabUrl for cross-origin iframe seek routing", bgJs.contains("tabUrl"))
    }

    @Test
    fun `UnblockNavigationPolicy plans bounded max-2 invisible auto-retries and remembers working providers`() {
        val settings = BrowserSettings(dohProvider = DohProvider.CLOUDFLARE)
        assertTrue(UnblockNavigationPolicy.isRecoverableBlockStyleError(WebRequestError.ERROR_UNKNOWN_HOST))
        assertTrue(UnblockNavigationPolicy.isRecoverableBlockStyleError(WebRequestError.ERROR_SECURITY_SSL))
        assertTrue(UnblockNavigationPolicy.isRecoverableBlockStyleError(WebRequestError.ERROR_NET_RESET))
        assertTrue(UnblockNavigationPolicy.isRecoverableBlockStyleError(WebRequestError.ERROR_NET_TIMEOUT))
        assertFalse(UnblockNavigationPolicy.isRecoverableBlockStyleError(WebRequestError.ERROR_FILE_NOT_FOUND))

        // Attempt 0 -> switches to alternate warm DoH provider automatically
        val retry1 = UnblockNavigationPolicy.planNextRetry(
            url = "https://blocked.example.com/page",
            errorCode = WebRequestError.ERROR_SECURITY_SSL,
            attemptsSoFar = 0,
            settings = settings,
            triedProviders = setOf(DohProvider.CLOUDFLARE),
            dohWarmedUp = false
        )
        assertTrue(retry1.shouldAutoRetry)
        assertEquals(1, retry1.nextAttemptNumber)
        assertEquals(DohProvider.QUAD9, retry1.nextProvider)

        // Attempt 1 -> switches to next DoH backup automatically
        val retry2 = UnblockNavigationPolicy.planNextRetry(
            url = "https://blocked.example.com/page",
            errorCode = WebRequestError.ERROR_NET_RESET,
            attemptsSoFar = 1,
            settings = settings,
            triedProviders = setOf(DohProvider.CLOUDFLARE, DohProvider.QUAD9),
            dohWarmedUp = true
        )
        assertTrue(retry2.shouldAutoRetry)
        assertEquals(2, retry2.nextAttemptNumber)
        assertNotNull(retry2.nextProvider)

        // Attempt 2 -> bounded ceiling reached, stops cleanly with honest error
        val retry3 = UnblockNavigationPolicy.planNextRetry(
            url = "https://blocked.example.com/page",
            errorCode = WebRequestError.ERROR_NET_RESET,
            attemptsSoFar = 2,
            settings = settings,
            triedProviders = setOf(DohProvider.CLOUDFLARE, DohProvider.QUAD9, DohProvider.NEXTDNS),
            dohWarmedUp = true
        )
        assertFalse("Auto-retry must stay strictly bounded to max 2 attempts", retry3.shouldAutoRetry)

        // Remembered host provider round-trip encoding/decoding
        val encoded = UnblockNavigationPolicy.encodeRememberedProviderMap(
            mapOf("blocked.example.com" to DohProvider.QUAD9, "other.org" to DohProvider.NEXTDNS)
        )
        val decoded = UnblockNavigationPolicy.decodeRememberedProviderMap(encoded)
        assertEquals(DohProvider.QUAD9, decoded["blocked.example.com"])
        assertEquals(DohProvider.NEXTDNS, decoded["other.org"])
        val chainWithRemembered = UnblockNavigationPolicy.buildProviderChain(settings, rememberedForHost = DohProvider.QUAD9)
        assertEquals(DohProvider.QUAD9, chainWithRemembered.first())
    }

    @Test
    fun `LumaMotion respects both animator scale zero and battery saver mode`() {
        assertFalse(LumaMotion.shouldReduceMotion(animatorScale = 1.0f, isPowerSaveMode = false))
        assertTrue(LumaMotion.shouldReduceMotion(animatorScale = 0.0f, isPowerSaveMode = false))
        assertTrue(LumaMotion.shouldReduceMotion(animatorScale = 1.0f, isPowerSaveMode = true))
    }
}
