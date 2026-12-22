package com.example

import android.content.pm.ActivityInfo
import com.example.core.FullscreenEffect
import com.example.core.FullscreenOrientation
import com.example.core.FullscreenState
import com.example.core.FullscreenStateMachine
import com.example.core.PreFullscreenOrientationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression tests for v1.0.15 critical bug fix:
 * Exiting YouTube fullscreen must never stay stuck in landscape orientation.
 */
class Round15FullscreenExitTest {

    @Test
    fun poisonedBrowserLandscapeLockNeverCorruptsPreFullscreenSnapshot() {
        val realUserPortrait = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = false
        )
        // Simulate re-entering fullscreen while the Activity still reports SENSOR_LANDSCAPE
        // and ORIENTATION_LANDSCAPE from the browser's own previous fullscreen lock.
        val poisonedRaw = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.LANDSCAPE,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            isInMultiWindow = false
        )

        val sanitizedWhileLocked = FullscreenStateMachine.sanitizePreFullscreenSnapshot(
            rawSnapshot = poisonedRaw,
            browserLockedForFullscreen = true,
            lastUserSnapshot = realUserPortrait
        )
        assertEquals(FullscreenOrientation.PORTRAIT, sanitizedWhileLocked.orientation)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, sanitizedWhileLocked.requestedOrientation)

        val sanitizedWithoutHistory = FullscreenStateMachine.sanitizePreFullscreenSnapshot(
            rawSnapshot = poisonedRaw,
            browserLockedForFullscreen = false,
            lastUserSnapshot = null
        )
        assertEquals(FullscreenOrientation.PORTRAIT, sanitizedWithoutHistory.orientation)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, sanitizedWithoutHistory.requestedOrientation)

        // Even if a poisoned snapshot somehow entered FullscreenState, exitFullscreen must never
        // restore SCREEN_ORIENTATION_SENSOR_LANDSCAPE.
        val poisonedState = FullscreenState(
            isFullscreen = true,
            fullscreenTabId = "yt",
            orientation = FullscreenOrientation.LANDSCAPE,
            chromeHidden = true,
            keepScreenOn = true,
            preFullscreenSnapshot = poisonedRaw
        )
        val exited = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
            current = poisonedState,
            tabId = "yt",
            activeTabId = "yt",
            entered = false,
            settingsOverlayWasOpen = false,
            explicitExitRequested = true
        )
        val restore = exited.effect as FullscreenEffect.RestoreOrientation
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, restore.restoredRequestedOrientation)
    }

    @Test
    fun simulatedYoutubeDelegateEnterExitSequenceWithRepeatedCyclesAndExitIntent() {
        val portraitSnapshot = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        )
        var state = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "yt", activeTabId = "yt", width = 1920, height = 1080
        ).state

        repeat(4) { cycle ->
            // 1. GeckoView delegate enters fullscreen
            val enter = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
                current = state,
                tabId = "yt",
                activeTabId = "yt",
                entered = true,
                settingsOverlayWasOpen = false,
                explicitExitRequested = false,
                currentSnapshot = if (cycle == 0) {
                    portraitSnapshot
                } else {
                    // Simulate mid-transition stale SENSOR_LANDSCAPE reported by Activity
                    FullscreenStateMachine.sanitizePreFullscreenSnapshot(
                        rawSnapshot = PreFullscreenOrientationSnapshot(
                            orientation = FullscreenOrientation.LANDSCAPE,
                            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        ),
                        browserLockedForFullscreen = true,
                        lastUserSnapshot = portraitSnapshot
                    )
                }
            )
            assertTrue("Cycle $cycle must enter fullscreen", enter.state.isFullscreen)
            assertEquals(FullscreenOrientation.LANDSCAPE, enter.state.orientation)
            val apply = enter.effect as FullscreenEffect.ApplyFullscreen
            assertEquals(FullscreenOrientation.LANDSCAPE, apply.orientation)

            // 2. Settings overlay close (spurious exit while overlay open, no exit intent) stays fullscreen
            val settingsDismiss = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
                current = enter.state,
                tabId = "yt",
                activeTabId = "yt",
                entered = false,
                settingsOverlayWasOpen = true,
                explicitExitRequested = false
            )
            assertTrue("Cycle $cycle closing settings must stay fullscreen", settingsDismiss.state.isFullscreen)

            // 3. Real YouTube fullscreen exit button tap sets exit intent -> must exit and restore portrait!
            val exit = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
                current = settingsDismiss.state,
                tabId = "yt",
                activeTabId = "yt",
                entered = false,
                settingsOverlayWasOpen = false,
                explicitExitRequested = true
            )
            assertFalse("Cycle $cycle must exit fullscreen", exit.state.isFullscreen)
            assertEquals(FullscreenOrientation.PORTRAIT, exit.state.orientation)
            val restore = exit.effect as FullscreenEffect.RestoreOrientation
            assertEquals(FullscreenOrientation.PORTRAIT, restore.targetOrientation)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, restore.restoredRequestedOrientation)
            assertTrue(restore.holdTargetUntilUprightOrSettle)
            state = exit.state
        }
    }

    @Test
    fun portraitHoldReleasesPromptlyForAutoRotateOffUprightAndFlatPhone() {
        // Auto-rotate OFF + portrait config -> release after min settle so no lock remains.
        assertFalse(
            FullscreenStateMachine.shouldReleasePortraitHold(
                isFullscreenNow = false,
                isInMultiWindow = false,
                autoRotateEnabled = false,
                configIsPortrait = true,
                sensorDegrees = null,
                elapsedSinceExitMs = 100L
            )
        )
        assertTrue(
            FullscreenStateMachine.shouldReleasePortraitHold(
                isFullscreenNow = false,
                isInMultiWindow = false,
                autoRotateEnabled = false,
                configIsPortrait = true,
                sensorDegrees = null,
                elapsedSinceExitMs = 400L
            )
        )

        // Auto-rotate ON + phone tilted sideways right after exit -> keep portrait briefly.
        assertFalse(
            FullscreenStateMachine.shouldReleasePortraitHold(
                isFullscreenNow = false,
                isInMultiWindow = false,
                autoRotateEnabled = true,
                configIsPortrait = true,
                sensorDegrees = 90,
                elapsedSinceExitMs = 450L
            )
        )

        // Auto-rotate ON + phone upright -> release immediately after settle.
        assertTrue(
            FullscreenStateMachine.shouldReleasePortraitHold(
                isFullscreenNow = false,
                isInMultiWindow = false,
                autoRotateEnabled = true,
                configIsPortrait = true,
                sensorDegrees = 15,
                elapsedSinceExitMs = 450L
            )
        )

        // Auto-rotate ON + flat on table (ORIENTATION_UNKNOWN / null) past max hold -> release so never stuck.
        assertTrue(
            FullscreenStateMachine.shouldReleasePortraitHold(
                isFullscreenNow = false,
                isInMultiWindow = false,
                autoRotateEnabled = true,
                configIsPortrait = true,
                sensorDegrees = null,
                elapsedSinceExitMs = 1900L
            )
        )

        // Still in fullscreen -> never release.
        assertFalse(
            FullscreenStateMachine.shouldReleasePortraitHold(
                isFullscreenNow = true,
                isInMultiWindow = false,
                autoRotateEnabled = false,
                configIsPortrait = true,
                sensorDegrees = 0,
                elapsedSinceExitMs = 5000L
            )
        )
    }

    @Test
    fun landscapeEntryRestoresLandscapeWithNoLock() {
        val preLandscape = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.LANDSCAPE,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = false
        )
        val entered = FullscreenStateMachine.onGeckoFullScreenChanged(
            current = FullscreenState(),
            tabId = "yt",
            activeTabId = "yt",
            entered = true,
            currentSnapshot = preLandscape
        )
        val exited = FullscreenStateMachine.onBackPressed(entered.state)
        assertFalse(exited.state.isFullscreen)
        val restore = exited.effect as FullscreenEffect.RestoreOrientation
        assertEquals(FullscreenOrientation.LANDSCAPE, restore.targetOrientation)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, restore.restoredRequestedOrientation)
        assertFalse(restore.holdTargetUntilUprightOrSettle)
    }

    @Test
    fun staticGuardrails_youtubeCleanScriptUsesNoTimersAndNoEmDashes() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")
        val ytJs = File(root, "app/src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        assertTrue(ytJs.contains("fullscreen_exit_intent"))
        assertTrue(ytJs.contains("fullscreenchange"))
        assertFalse(ytJs.contains("setInterval"))
        assertFalse(ytJs.contains("setTimeout"))
        assertFalse(ytJs.contains("MutationObserver"))
        assertFalse(ytJs.contains("\u2014"))

        val fsKt = File(root, "app/src/main/java/com/example/core/FullscreenStateMachine.kt").readText()
        assertFalse(fsKt.contains("\u2014"))

        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(24, BuildConfig.VERSION_CODE)
        assertEquals("1.1.22", BuildConfig.VERSION_NAME)
    }
}
