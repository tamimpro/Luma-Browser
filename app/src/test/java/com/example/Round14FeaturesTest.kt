package com.example

import android.content.pm.ActivityInfo
import com.example.core.AodVisualPolicy
import com.example.core.AodVisualStyle
import com.example.core.AudioEqPreset
import com.example.core.AudioQualityPolicy
import com.example.core.BrowserSettings
import com.example.core.DarkWebsitePolicy
import com.example.core.FullscreenEffect
import com.example.core.FullscreenOrientation
import com.example.core.FullscreenState
import com.example.core.FullscreenStateMachine
import com.example.core.LumaThemeMode
import com.example.core.PreFullscreenOrientationSnapshot
import com.example.core.SiteDarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM tests for all LumaBrowser v1.0.14 features:
 * 1. Exact pre-fullscreen orientation capture & restore (portrait, explicit lock, landscape, multi-window, PiP, resume)
 * 2. Audio quality policy (EQ presets, band clamping, dB->mB conversion, loudness clamping, spatial gating)
 * 3. YouTube lock-screen / AOD ambient visual policy (gating, burn-in drift, brightness safety, random styles)
 * 4. Complete removal of forced dark + safe legacy "forced" migration
 * 5. Nebula default theme for new installs & reset while preserving existing "deep_space" users
 */
class Round14FeaturesTest {

    // -------------------------------------------------------------------------
    // 1. Orientation / YouTube fullscreen restore
    // -------------------------------------------------------------------------

    @Test
    fun portraitEntryToLandscapeVideoRestoresPortraitAndHoldsUntilUpright() {
        val withAspect = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "t1", activeTabId = "t1", width = 1920, height = 1080
        ).state
        val snapshot = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = false
        )
        val entered = FullscreenStateMachine.onGeckoFullScreenChanged(
            current = withAspect,
            tabId = "t1",
            activeTabId = "t1",
            entered = true,
            currentSnapshot = snapshot
        )
        assertTrue(entered.state.isFullscreen)
        assertEquals(FullscreenOrientation.LANDSCAPE, entered.state.orientation)
        assertEquals(snapshot, entered.state.preFullscreenSnapshot)

        val exited = FullscreenStateMachine.onExitButton(entered.state)
        assertFalse(exited.state.isFullscreen)
        assertEquals(FullscreenOrientation.PORTRAIT, exited.state.orientation)
        assertEquals(null, exited.state.preFullscreenSnapshot)

        val restore = exited.effect as FullscreenEffect.RestoreOrientation
        assertEquals(FullscreenOrientation.PORTRAIT, restore.targetOrientation)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, restore.restoredRequestedOrientation)
        assertTrue(restore.holdTargetUntilUprightOrSettle)
        assertFalse(restore.skipOrientationLock)
    }

    @Test
    fun explicitPreFullscreenOrientationLockIsRestoredExactlyWithoutHold() {
        val withAspect = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "t1", activeTabId = "t1", width = 1920, height = 1080
        ).state
        val explicitLandscape = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.LANDSCAPE,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            isInMultiWindow = false
        )
        val entered = FullscreenStateMachine.onGeckoFullScreenChanged(
            current = withAspect,
            tabId = "t1",
            activeTabId = "t1",
            entered = true,
            currentSnapshot = explicitLandscape
        )
        val exited = FullscreenStateMachine.onBackPressed(entered.state)
        val restore = exited.effect as FullscreenEffect.RestoreOrientation
        assertEquals(FullscreenOrientation.LANDSCAPE, restore.targetOrientation)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, restore.restoredRequestedOrientation)
        assertFalse(restore.holdTargetUntilUprightOrSettle)
        assertTrue(FullscreenStateMachine.isExplicitOrientationLock(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE))
        assertFalse(FullscreenStateMachine.isExplicitOrientationLock(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED))
        assertFalse(FullscreenStateMachine.isExplicitOrientationLock(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR))
    }

    @Test
    fun multiWindowSkipsOrientationLocksOnEnterAndExit() {
        val withAspect = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "t1", activeTabId = "t1", width = 1920, height = 1080
        ).state
        val mwSnapshot = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = true
        )
        val entered = FullscreenStateMachine.onGeckoFullScreenChanged(
            current = withAspect,
            tabId = "t1",
            activeTabId = "t1",
            entered = true,
            currentSnapshot = mwSnapshot
        )
        val applyEffect = entered.effect as FullscreenEffect.ApplyFullscreen
        assertTrue(applyEffect.skipOrientationLock)

        val exited = FullscreenStateMachine.exitFullscreen(entered.state, isInMultiWindowNow = true)
        val restoreEffect = exited.effect as FullscreenEffect.RestoreOrientation
        assertTrue(restoreEffect.skipOrientationLock)
        assertFalse(restoreEffect.holdTargetUntilUprightOrSettle)
    }

    @Test
    fun onAppResumedDoesNotClobberNonFullscreenOrientation() {
        val idle = FullscreenState(isFullscreen = false, orientation = FullscreenOrientation.LANDSCAPE)
        val resumed = FullscreenStateMachine.onAppResumed(idle)
        assertEquals(FullscreenEffect.None, resumed.effect)
        assertEquals(FullscreenOrientation.LANDSCAPE, resumed.state.orientation)
    }

    @Test
    fun onExitedPictureInPictureClearsStaleFullscreenSnapshot() {
        val stale = FullscreenState(
            isFullscreen = true,
            fullscreenTabId = "t1",
            orientation = FullscreenOrientation.LANDSCAPE,
            chromeHidden = true,
            keepScreenOn = true,
            preFullscreenSnapshot = PreFullscreenOrientationSnapshot(
                orientation = FullscreenOrientation.PORTRAIT,
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            )
        )
        val afterPip = FullscreenStateMachine.onExitedPictureInPicture(stale)
        assertFalse(afterPip.state.isFullscreen)
        assertEquals(FullscreenOrientation.PORTRAIT, afterPip.state.orientation)
        assertTrue(afterPip.effect is FullscreenEffect.RestoreOrientation)
    }

    @Test
    fun repeatedEnterExitNeverLeavesStaleSnapshotOrLandscapeLock() {
        var state = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "yt", activeTabId = "yt", width = 1920, height = 1080
        ).state
        val portrait = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        )
        repeat(5) {
            val enter = FullscreenStateMachine.onGeckoFullScreenChanged(
                state, tabId = "yt", activeTabId = "yt", entered = true, currentSnapshot = portrait
            )
            assertTrue(enter.state.isFullscreen)
            val exit = FullscreenStateMachine.onExitButton(enter.state)
            assertFalse(exit.state.isFullscreen)
            assertEquals(FullscreenOrientation.PORTRAIT, exit.state.orientation)
            assertEquals(null, exit.state.preFullscreenSnapshot)
            state = exit.state
        }
    }

    // -------------------------------------------------------------------------
    // 2. Audio Quality Policy
    // -------------------------------------------------------------------------

    @Test
    fun audioEqEncodingDecodingClampingAndPresetInferenceWork() {
        val clamped = AudioQualityPolicy.normalizeBands(listOf(-99, 3, 25))
        assertEquals(listOf(-12, 3, 12, 0, 0), clamped)

        val encoded = AudioQualityPolicy.encodeBands(AudioEqPreset.BASS_BOOST.bandLevelsDb)
        assertEquals("5,3,0,0,1", encoded)
        assertEquals(AudioEqPreset.BASS_BOOST.bandLevelsDb, AudioQualityPolicy.decodeBands(encoded))
        assertEquals(AudioEqPreset.FLAT.bandLevelsDb, AudioQualityPolicy.decodeBands("invalid"))

        assertEquals(AudioEqPreset.VOCAL_CLARITY, AudioQualityPolicy.inferPresetForBands(AudioEqPreset.VOCAL_CLARITY.bandLevelsDb))
        assertEquals(AudioEqPreset.CUSTOM, AudioQualityPolicy.inferPresetForBands(listOf(2, -1, 0, 3, -2)))

        assertEquals((-1200).toShort(), AudioQualityPolicy.dbToMilliBels(-20, -1500, 1500))
        assertEquals(1200.toShort(), AudioQualityPolicy.dbToMilliBels(20, -1500, 1500))
        assertEquals((-1000).toShort(), AudioQualityPolicy.dbToMilliBels(-12, -1000, 1000))
        assertEquals(1000.toShort(), AudioQualityPolicy.dbToMilliBels(12, -1000, 1000))
        assertEquals(400.toShort(), AudioQualityPolicy.dbToMilliBels(4, -1500, 1500))

        assertEquals(0, AudioQualityPolicy.clampLoudnessMb(-100))
        assertEquals(900, AudioQualityPolicy.clampLoudnessMb(2000))
        assertEquals(350, AudioQualityPolicy.clampLoudnessMb(350))
    }

    @Test
    fun spatialAudioIsStrictlyGatedByDeviceSupportAndUserToggle() {
        assertFalse(AudioQualityPolicy.isSpatialAudioEffective(userEnabled = false, deviceSupported = true))
        assertFalse(AudioQualityPolicy.isSpatialAudioEffective(userEnabled = true, deviceSupported = false))
        assertFalse(AudioQualityPolicy.isSpatialAudioEffective(userEnabled = false, deviceSupported = false))
        assertTrue(AudioQualityPolicy.isSpatialAudioEffective(userEnabled = true, deviceSupported = true))

        val defaults = BrowserSettings()
        assertTrue(defaults.preferMaxAudioQuality)
        assertFalse(defaults.audioEqEnabled)
        assertEquals(AudioEqPreset.FLAT, defaults.audioEqPreset)
        assertFalse(defaults.audioLoudnessEnabled)
        assertFalse(defaults.spatialAudioEnabled)
        assertTrue(AudioQualityPolicy.HONEST_SOURCE_DISCLOSURE.contains("lossy"))
    }

    // -------------------------------------------------------------------------
    // 3. YouTube Screen-Off / AOD Ambient Visual Policy
    // -------------------------------------------------------------------------

    @Test
    fun aodVisualPolicyRespectsSettingPlaybackYoutubeLockAndBatterySaver() {
        assertTrue(
            AodVisualPolicy.shouldShowAodVisual(
                settingEnabled = true,
                isPlaying = true,
                isYoutubeActive = true,
                isScreenOffOrLocked = true,
                isPowerSaveActive = false
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowAodVisual(
                settingEnabled = false,
                isPlaying = true,
                isYoutubeActive = true,
                isScreenOffOrLocked = true,
                isPowerSaveActive = false
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowAodVisual(
                settingEnabled = true,
                isPlaying = false,
                isYoutubeActive = true,
                isScreenOffOrLocked = true,
                isPowerSaveActive = false
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowAodVisual(
                settingEnabled = true,
                isPlaying = true,
                isYoutubeActive = false,
                isScreenOffOrLocked = true,
                isPowerSaveActive = false
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowAodVisual(
                settingEnabled = true,
                isPlaying = true,
                isYoutubeActive = true,
                isScreenOffOrLocked = false,
                isPowerSaveActive = false
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowAodVisual(
                settingEnabled = true,
                isPlaying = true,
                isYoutubeActive = true,
                isScreenOffOrLocked = true,
                isPowerSaveActive = true
            )
        )
    }

    @Test
    fun aodBurnInDriftAndBrightnessStayBatteryAndOledSafe() {
        assertEquals(
            setOf(AodVisualStyle.STARS, AodVisualStyle.NEBULA, AodVisualStyle.WAVES, AodVisualStyle.EQUALIZER),
            AodVisualStyle.entries.toSet()
        )
        val picked = AodVisualPolicy.pickRandomStyle(seed = 42L, exclude = AodVisualStyle.STARS)
        assertNotEquals(AodVisualStyle.STARS, picked)

        val p0 = AodVisualPolicy.computeBurnInShiftPx(0L)
        val p1 = AodVisualPolicy.computeBurnInShiftPx(45L)
        assertNotEquals(p0, p1)
        assertTrue(kotlin.math.abs(p1.first) <= AodVisualPolicy.MAX_BURN_IN_SHIFT_PX + 0.01f)
        assertTrue(kotlin.math.abs(p1.second) <= AodVisualPolicy.MAX_BURN_IN_SHIFT_PX + 0.01f)

        assertEquals(AodVisualPolicy.MIN_DIM_BRIGHTNESS, AodVisualPolicy.resolveSafeBrightness(0.8f, isPowerSaveActive = true), 0.0001f)
        assertEquals(AodVisualPolicy.MAX_DIM_BRIGHTNESS, AodVisualPolicy.resolveSafeBrightness(0.9f, isPowerSaveActive = false), 0.0001f)
        assertEquals(AodVisualPolicy.MIN_DIM_BRIGHTNESS, AodVisualPolicy.resolveSafeBrightness(0.0f, isPowerSaveActive = false), 0.0001f)
    }

    // -------------------------------------------------------------------------
    // 4. Nebula Default Theme & Existing User Preservation
    // -------------------------------------------------------------------------

    @Test
    fun nebulaIsDefaultThemeWhileDeepSpaceRemainsPreservedForExistingUsers() {
        assertEquals(LumaThemeMode.NEBULA, BrowserSettings().themeMode)
        assertEquals(LumaThemeMode.NEBULA, LumaThemeMode.fromId(null))
        assertEquals(LumaThemeMode.NEBULA, LumaThemeMode.fromId(""))
        assertEquals(LumaThemeMode.NEBULA, LumaThemeMode.fromId("unknown_theme"))
        assertEquals(LumaThemeMode.DEEP_SPACE, LumaThemeMode.fromId("deep_space"))
    }

    // -------------------------------------------------------------------------
    // 5. Legacy forced-dark migration & JS invariants
    // -------------------------------------------------------------------------

    @Test
    fun darkModeJsUsesSmartAmoledWithoutGlobalInvertAndCleansOnOff() {
        val script = File("src/main/assets/extensions/luma_helper/dark_mode.js").readText()
        assertFalse("dark_mode.js must never use global invert()", script.contains("invert("))
        assertFalse("dark_mode.js must never use hue-rotate()", script.contains("hue-rotate("))
        assertFalse("dark_mode.js must not use setInterval", script.contains("setInterval"))
        assertTrue("dark_mode.js must persist host config in localStorage for zero-flash new tabs", script.contains("localStorage"))
        assertTrue("dark_mode.js must restore original styles when OFF", script.contains("restoreSmartDarkArtifacts"))
        assertTrue("dark_mode.js must use true AMOLED #000000", script.contains("#000000"))
        assertEquals(SiteDarkMode.AUTO, SiteDarkMode.fromId("forced"))
        assertTrue(DarkWebsitePolicy.shouldApplySmartDarkToHost(
            urlOrHost = "https://example.com",
            themeMode = LumaThemeMode.NEBULA,
            isPrivateMode = false,
            isSystemDark = true,
            disabledHosts = emptySet(),
            hasNativeDarkSupport = false
        ))
        assertFalse(DarkWebsitePolicy.shouldApplySmartDarkToHost(
            urlOrHost = "https://example.com",
            themeMode = LumaThemeMode.NEBULA,
            isPrivateMode = false,
            isSystemDark = true,
            disabledHosts = emptySet(),
            hasNativeDarkSupport = true
        ))
    }

    @Test
    fun versionIs1_1_22Code24WithSameApplicationId() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(39, BuildConfig.VERSION_CODE)
        assertEquals("1.1.37", BuildConfig.VERSION_NAME)
    }
}
