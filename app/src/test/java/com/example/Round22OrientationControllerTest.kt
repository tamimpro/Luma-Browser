package com.example

import android.content.pm.ActivityInfo
import com.example.core.FullscreenEffect
import com.example.core.FullscreenOrientation
import com.example.core.FullscreenState
import com.example.core.FullscreenStateMachine
import com.example.core.OrientationController
import com.example.core.OrientationOwner
import com.example.core.PreFullscreenOrientationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round22OrientationControllerTest {

    private fun projectRoot(): File {
        return generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")
    }

    @Test
    fun coldStartAlwaysDefaultsToUnspecifiedSensorModeWithNoOwner() {
        val controller = OrientationController()
        assertEquals(OrientationOwner.NONE, controller.state.owner)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.state.appliedRequestedOrientation)
        assertFalse(controller.state.portraitHoldActive)

        // Simulate stale state surviving from before recreation / crash recovery.
        val snap = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        )
        controller.requestFullscreenOrientation(
            owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
            targetOrientation = FullscreenOrientation.LANDSCAPE,
            reason = "pre_crash_watch",
            preLockSnapshot = snap,
            isInMultiWindow = false
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, controller.state.appliedRequestedOrientation)

        val reset = controller.resetOnColdStart("recreate_after_crash")
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, reset.requestedOrientation)
        assertEquals(OrientationOwner.NONE, controller.state.owner)
        assertFalse(controller.state.portraitHoldActive)
        assertFalse(reset.needsWatchdog)
    }

    @Test
    fun allRule4FullscreenExitPathsReleaseLockAndReturnToUnspecified() {
        val portraitSnapshot = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        )

        val exitPathNamesAndReducers: List<Pair<String, (FullscreenState) -> FullscreenState>> = listOf(
            "back_button" to { st -> FullscreenStateMachine.onBackPressed(st).state },
            "fullscreen_toggle" to { st -> FullscreenStateMachine.onExitButton(st).state },
            "pip_enter" to { st -> FullscreenStateMachine.onEnterPictureInPicture(st).state },
            "pip_exit" to { st -> FullscreenStateMachine.onExitedPictureInPicture(st).state },
            "tab_switch" to { st -> FullscreenStateMachine.onTabSwitched(st, "other_tab").state },
            "tab_close" to { st -> FullscreenStateMachine.onTabSwitched(st, null).state },
            "app_background" to { st -> FullscreenStateMachine.onAppBackgrounded(st).state },
            "app_resume_stale_clear" to { st -> FullscreenStateMachine.onAppResumed(st).state },
            "page_navigation_away" to { st -> FullscreenStateMachine.onPageLoadStarted(st, "yt").state },
            "gecko_delegate_exit" to { st ->
                FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
                    current = st,
                    tabId = "yt",
                    activeTabId = "yt",
                    entered = false,
                    settingsOverlayWasOpen = false,
                    explicitExitRequested = true
                ).state
            }
        )

        for ((pathName, reducer) in exitPathNamesAndReducers) {
            val controller = OrientationController()
            var fsState = FullscreenStateMachine.onVideoAspectReported(
                FullscreenState(),
                tabId = "yt",
                activeTabId = "yt",
                width = 1920,
                height = 1080
            ).state

            val enter = FullscreenStateMachine.onGeckoFullScreenChanged(
                current = fsState,
                tabId = "yt",
                activeTabId = "yt",
                entered = true,
                currentSnapshot = portraitSnapshot
            )
            fsState = enter.state
            val applyEffect = enter.effect as FullscreenEffect.ApplyFullscreen
            val lockAction = controller.requestFullscreenOrientation(
                owner = OrientationOwner.BROWSER_FULLSCREEN,
                targetOrientation = applyEffect.orientation,
                reason = "enter_$pathName",
                preLockSnapshot = portraitSnapshot,
                isInMultiWindow = false
            )
            assertEquals("Path $pathName enter should lock landscape", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, lockAction.requestedOrientation)

            // Execute exit path
            fsState = reducer(fsState)
            assertFalse("Path $pathName must leave fullscreen inactive", fsState.isFullscreen)

            val releaseAction = controller.releaseOwner(
                owner = OrientationOwner.BROWSER_FULLSCREEN,
                reason = pathName,
                isInMultiWindow = false,
                nowMs = 1_000L,
                immediateDefault = pathName == "pip_enter" || pathName == "app_background"
            )
            assertEquals("Path $pathName must drop owner", OrientationOwner.NONE, releaseAction.owner)
            assertFalse(
                "Path $pathName must never remain locked in landscape",
                OrientationController.isLandscapeLock(releaseAction.requestedOrientation)
            )

            // Advance watchdog past max portrait hold (< 1 second) -> MUST release to UNSPECIFIED.
            val settleAction = controller.evaluateWatchdog(
                actualRequestedOrientation = releaseAction.requestedOrientation,
                isBrowserFullscreenActive = false,
                isWatchFullscreenActive = false,
                isInMultiWindow = false,
                autoRotateEnabled = true,
                configIsPortrait = true,
                sensorDegrees = null,
                nowMs = 1_900L
            )
            if (releaseAction.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
                assertNotNull("Path $pathName watchdog must release portrait hold within 1s", settleAction)
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, settleAction!!.requestedOrientation)
            }
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.state.appliedRequestedOrientation)
        }
    }

    @Test
    fun settingsOverlayInsideFullscreenStaysLockedUntilRealExit() {
        val controller = OrientationController()
        val snap = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        )
        var fs = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "yt", activeTabId = "yt", width = 1920, height = 1080
        ).state
        fs = FullscreenStateMachine.onGeckoFullScreenChanged(fs, "yt", "yt", true, snap).state
        controller.requestFullscreenOrientation(
            OrientationOwner.BROWSER_FULLSCREEN, FullscreenOrientation.LANDSCAPE, "enter", snap, false
        )

        // Closing settings overlay sends spurious exit with settingsOverlayWasOpen=true and no exit intent.
        val overlayClose = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
            current = fs,
            tabId = "yt",
            activeTabId = "yt",
            entered = false,
            settingsOverlayWasOpen = true,
            explicitExitRequested = false
        )
        assertTrue(overlayClose.state.isFullscreen)
        assertNull(
            controller.evaluateWatchdog(
                actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                isBrowserFullscreenActive = overlayClose.state.isFullscreen,
                isWatchFullscreenActive = false,
                isInMultiWindow = false,
                autoRotateEnabled = true,
                configIsPortrait = false,
                sensorDegrees = 90,
                nowMs = 5_000L
            )
        )

        // Now real exit fires -> releases immediately.
        val realExit = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
            current = overlayClose.state,
            tabId = "yt",
            activeTabId = "yt",
            entered = false,
            settingsOverlayWasOpen = false,
            explicitExitRequested = true
        )
        assertFalse(realExit.state.isFullscreen)
        val recovery = controller.evaluateWatchdog(
            actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            isBrowserFullscreenActive = false,
            isWatchFullscreenActive = false,
            isInMultiWindow = false,
            autoRotateEnabled = true,
            configIsPortrait = false,
            sensorDegrees = 90,
            nowMs = 5_250L
        )
        assertNotNull(recovery)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, recovery!!.requestedOrientation)
        assertTrue(recovery.recoveredFromStaleLock)
    }

    @Test
    fun watchdogImmediatelyReleasesStaleLandscapeLockFromAnySourceWithinOneSecond() {
        val staleLocks = listOf(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_LOCKED
        )
        assertTrue(
            "Watchdog tick + max portrait hold must be strictly under 1 second",
            OrientationController.WATCHDOG_INTERVAL_MS <= 500L &&
                OrientationController.DEFAULT_MAX_PORTRAIT_HOLD_MS < 1000L
        )

        for (lock in staleLocks) {
            val controller = OrientationController()
            // Simulate a rogue/stale lock when neither browser nor Watch Movie fullscreen is active.
            val recovery = controller.evaluateWatchdog(
                actualRequestedOrientation = lock,
                isBrowserFullscreenActive = false,
                isWatchFullscreenActive = false,
                isInMultiWindow = false,
                autoRotateEnabled = true,
                configIsPortrait = false,
                sensorDegrees = 90,
                nowMs = 1_000L
            )
            assertNotNull("Watchdog must recover from stale lock $lock", recovery)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, recovery!!.requestedOrientation)
            assertEquals(OrientationOwner.NONE, recovery.owner)
            assertTrue(recovery.recoveredFromStaleLock)
            assertEquals(1, controller.state.staleLockRecoveries)
        }
    }

    @Test
    fun regressionTest_watchMoviePipAndPoisonedPreviousOrientationCannotTrapAppInLandscape() {
        val controller = OrientationController()
        // Simulate Watch Movie entering fullscreen from portrait.
        val snap = controller.captureSafeSnapshot(
            currentIsLandscape = false,
            currentRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = false
        )
        val lock = controller.requestFullscreenOrientation(
            owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
            targetOrientation = FullscreenOrientation.LANDSCAPE,
            reason = "watch_player_enter",
            preLockSnapshot = snap,
            isInMultiWindow = false
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, lock.requestedOrientation)

        // Simulate tapping PiP while Watch Movie player is locked in landscape.
        val pipRelease = controller.releaseOwner(
            owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
            reason = "watch_enter_pip",
            isInMultiWindow = false,
            nowMs = 2_000L,
            immediateDefault = true
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, pipRelease.requestedOrientation)
        assertEquals(OrientationOwner.NONE, controller.state.owner)

        // Even if a second re-entry captures a poisoned landscape snapshot, sanitize prevents re-locking on exit.
        val poisoned = controller.captureSafeSnapshot(
            currentIsLandscape = true,
            currentRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            isInMultiWindow = false
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, poisoned.requestedOrientation)
        assertEquals(FullscreenOrientation.PORTRAIT, poisoned.orientation)

        controller.requestFullscreenOrientation(
            owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
            targetOrientation = FullscreenOrientation.LANDSCAPE,
            reason = "watch_reenter",
            preLockSnapshot = poisoned,
            isInMultiWindow = false
        )
        // Simulate Watch Movie exiting without calling release (e.g. crash/disposal race) -> watchdog heals immediately.
        val healed = controller.evaluateWatchdog(
            actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            isBrowserFullscreenActive = false,
            isWatchFullscreenActive = false,
            isInMultiWindow = false,
            autoRotateEnabled = false,
            configIsPortrait = false,
            sensorDegrees = null,
            nowMs = 2_250L
        )
        assertNotNull(healed)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, healed!!.requestedOrientation)
        assertTrue(healed.recoveredFromStaleLock)
    }

    @Test
    fun tenRepeatedEnterExitCyclesAcrossBrowserAndWatchMovieAlwaysRestoreDefault() {
        val controller = OrientationController()
        var fsState = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(),
            tabId = "yt",
            activeTabId = "yt",
            width = 1920,
            height = 1080
        ).state

        repeat(10) { cycle ->
            val nowBase = cycle * 5_000L
            val isWatchCycle = cycle % 2 == 1
            val preLandscape = cycle % 3 == 2

            val snapshot = controller.captureSafeSnapshot(
                currentIsLandscape = preLandscape,
                currentRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
                isInMultiWindow = false
            )
            if (isWatchCycle) {
                val enter = controller.requestFullscreenOrientation(
                    owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
                    targetOrientation = FullscreenOrientation.LANDSCAPE,
                    reason = "watch_cycle_$cycle",
                    preLockSnapshot = snapshot,
                    isInMultiWindow = false
                )
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, enter.requestedOrientation)
                val exit = controller.releaseOwner(
                    owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
                    reason = "watch_exit_$cycle",
                    isInMultiWindow = false,
                    nowMs = nowBase + 500L,
                    immediateDefault = false
                )
                if (preLandscape) {
                    assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, exit.requestedOrientation)
                } else {
                    assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, exit.requestedOrientation)
                    val released = controller.evaluateWatchdog(
                        actualRequestedOrientation = exit.requestedOrientation,
                        isBrowserFullscreenActive = false,
                        isWatchFullscreenActive = false,
                        isInMultiWindow = false,
                        autoRotateEnabled = true,
                        configIsPortrait = true,
                        sensorDegrees = 0,
                        nowMs = nowBase + 900L
                    )
                    assertNotNull("Cycle $cycle must release portrait hold", released)
                    assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, released!!.requestedOrientation)
                }
            } else {
                val enterFs = FullscreenStateMachine.onGeckoFullScreenChanged(
                    current = fsState,
                    tabId = "yt",
                    activeTabId = "yt",
                    entered = true,
                    currentSnapshot = snapshot
                )
                fsState = enterFs.state
                val enter = controller.requestFullscreenOrientation(
                    owner = OrientationOwner.BROWSER_FULLSCREEN,
                    targetOrientation = (enterFs.effect as FullscreenEffect.ApplyFullscreen).orientation,
                    reason = "browser_cycle_$cycle",
                    preLockSnapshot = snapshot,
                    isInMultiWindow = false
                )
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, enter.requestedOrientation)
                val exitFs = FullscreenStateMachine.onBackPressed(fsState)
                fsState = exitFs.state
                val exit = controller.releaseOwner(
                    owner = OrientationOwner.BROWSER_FULLSCREEN,
                    reason = "browser_exit_$cycle",
                    isInMultiWindow = false,
                    nowMs = nowBase + 500L,
                    immediateDefault = !(exitFs.effect as FullscreenEffect.RestoreOrientation).holdTargetUntilUprightOrSettle
                )
                assertFalse(OrientationController.isLandscapeLock(exit.requestedOrientation))
                if (exit.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
                    val released = controller.evaluateWatchdog(
                        actualRequestedOrientation = exit.requestedOrientation,
                        isBrowserFullscreenActive = false,
                        isWatchFullscreenActive = false,
                        isInMultiWindow = false,
                        autoRotateEnabled = false,
                        configIsPortrait = true,
                        sensorDegrees = null,
                        nowMs = nowBase + 850L
                    )
                    assertNotNull("Cycle $cycle auto-rotate off must release portrait hold", released)
                    assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, released!!.requestedOrientation)
                }
            }
            assertEquals(OrientationOwner.NONE, controller.state.owner)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.state.appliedRequestedOrientation)
        }
    }

    @Test
    fun portraitFullscreenAndMultiWindowNeverFightSystemAutoRotate() {
        val controller = OrientationController()
        val snap = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        )
        val portraitVideo = controller.requestFullscreenOrientation(
            owner = OrientationOwner.BROWSER_FULLSCREEN,
            targetOrientation = FullscreenOrientation.PORTRAIT,
            reason = "shorts_fs",
            preLockSnapshot = snap,
            isInMultiWindow = false
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, portraitVideo.requestedOrientation)

        val multiWindow = controller.requestFullscreenOrientation(
            owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
            targetOrientation = FullscreenOrientation.LANDSCAPE,
            reason = "split_screen_watch",
            preLockSnapshot = snap,
            isInMultiWindow = true
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, multiWindow.requestedOrientation)
    }

    @Test
    fun staticAudit_onlyMainActivitySinkWritesRequestedOrientationAndNoEmDashes() {
        val root = projectRoot()
        val javaRoot = File(root, "app/src/main/java")
        val writePattern = Regex("""^\s*(?:[\w?]+\.)*requestedOrientation\s*=(?!=)""", RegexOption.MULTILINE)
        val dotWritePattern = Regex("""\.\s*requestedOrientation\s*=(?!=)""")
        val writers = mutableListOf<String>()
        val pureCoreFiles = setOf(
            "app/src/main/java/com/example/core/OrientationController.kt",
            "app/src/main/java/com/example/core/FullscreenStateMachine.kt"
        )

        javaRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                val text = file.readText()
                if (rel in pureCoreFiles) {
                    assertFalse("$rel must never import android.app.Activity", text.contains("import android.app.Activity"))
                    assertFalse("$rel must never assign receiver.requestedOrientation", dotWritePattern.containsMatchIn(text))
                } else if (writePattern.containsMatchIn(text)) {
                    writers.add(rel)
                }
            }

        assertEquals(
            "ONLY MainActivity.kt and WebAppActivity.kt may assign Activity.requestedOrientation (official controller sinks). Found: $writers",
            listOf(
                "app/src/main/java/com/example/MainActivity.kt",
                "app/src/main/java/com/example/webapp/WebAppActivity.kt"
            ).sorted(),
            writers.sorted()
        )

        val mainText = File(root, "app/src/main/java/com/example/MainActivity.kt").readText()
        assertEquals(
            "MainActivity.kt must have exactly ONE requestedOrientation assignment sink",
            1,
            writePattern.findAll(mainText).count()
        )
        assertTrue(mainText.contains("OrientationController"))
        assertTrue(mainText.contains("LocalOrientationController"))
        assertTrue(mainText.contains("resetOnColdStart"))

        val webAppText = File(root, "app/src/main/java/com/example/webapp/WebAppActivity.kt").readText()
        assertEquals(
            "WebAppActivity.kt must have exactly ONE requestedOrientation assignment sink",
            1,
            writePattern.findAll(webAppText).count()
        )
        assertTrue(webAppText.contains("OrientationController"))
        assertTrue(webAppText.contains("resetOnColdStart"))

        val watchPlayerText = File(root, "app/src/main/java/com/example/watchmovie/player/WatchPlayerScreen.kt").readText()
        assertFalse(watchPlayerText.contains("requestedOrientation"))
        assertFalse(watchPlayerText.contains("SCREEN_ORIENTATION_SENSOR_LANDSCAPE"))
        assertTrue(watchPlayerText.contains("LocalOrientationController"))

        val touchedFiles = listOf(
            "app/src/main/java/com/example/core/OrientationController.kt",
            "app/src/main/java/com/example/ui/OrientationHost.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/java/com/example/ui/BrowserViewModel.kt",
            "app/src/main/java/com/example/watchmovie/player/WatchPlayerScreen.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt",
            "app/src/main/java/com/example/ui/screens/TabSwitcherScreen.kt",
            "app/src/main/java/com/example/ui/screens/HomepageScreen.kt",
            "app/src/main/java/com/example/ui/screens/LibraryScreens.kt",
            "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt"
        )
        touchedFiles.forEach { rel ->
            val content = File(root, rel).readText()
            assertFalse("Em dash found in $rel", content.contains("\u2014"))
        }

        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(36, BuildConfig.VERSION_CODE)
        assertEquals("1.1.34", BuildConfig.VERSION_NAME)
    }
}
