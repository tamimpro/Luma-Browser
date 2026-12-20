package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenStateMachineTest {

    @Test
    fun `video aspect outside fullscreen stores aspect without rotating`() {
        val initial = FullscreenState()
        val transition = FullscreenStateMachine.onVideoAspectReported(
            current = initial,
            tabId = "t1",
            activeTabId = "t1",
            width = 1920,
            height = 1080
        )
        assertFalse(transition.state.isFullscreen)
        assertEquals(FullscreenOrientation.PORTRAIT, transition.state.orientation)
        assertEquals(FullscreenEffect.None, transition.effect)
        assertTrue(transition.state.storedAspectByTab["t1"]?.isLandscape == true)
    }

    @Test
    fun `only active tab gecko delegate enters fullscreen and uses stored aspect`() {
        val withAspect = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "t1", activeTabId = "t1", width = 1920, height = 1080
        ).state

        val ignoredBackground = FullscreenStateMachine.onGeckoFullScreenChanged(
            withAspect, tabId = "t2", activeTabId = "t1", entered = true
        )
        assertFalse(ignoredBackground.state.isFullscreen)

        val entered = FullscreenStateMachine.onGeckoFullScreenChanged(
            withAspect, tabId = "t1", activeTabId = "t1", entered = true
        )
        assertTrue(entered.state.isFullscreen)
        assertEquals(FullscreenOrientation.LANDSCAPE, entered.state.orientation)
        assertTrue(entered.state.chromeHidden)
        assertTrue(entered.state.keepScreenOn)
    }

    @Test
    fun `portrait video and shorts stay portrait in fullscreen`() {
        val vertical = FullscreenStateMachine.onVideoAspectReported(
            FullscreenState(), tabId = "t1", activeTabId = "t1", width = 1080, height = 1920
        ).state

        val entered = FullscreenStateMachine.onGeckoFullScreenChanged(
            vertical, tabId = "t1", activeTabId = "t1", entered = true
        )
        assertTrue(entered.state.isFullscreen)
        assertEquals(FullscreenOrientation.PORTRAIT, entered.state.orientation)
    }

    @Test
    fun `every exit path is idempotent and restores portrait`() {
        val activeFs = FullscreenState(
            isFullscreen = true,
            fullscreenTabId = "t1",
            orientation = FullscreenOrientation.LANDSCAPE,
            chromeHidden = true,
            keepScreenOn = true
        )

        val paths = listOf(
            FullscreenStateMachine.onExitButton(activeFs),
            FullscreenStateMachine.onBackPressed(activeFs),
            FullscreenStateMachine.onTabSwitched(activeFs, "t2"),
            FullscreenStateMachine.onPageLoadStarted(activeFs, "t1"),
            FullscreenStateMachine.onAppBackgrounded(activeFs),
            FullscreenStateMachine.onEnterPictureInPicture(activeFs)
        )

        for (t in paths) {
            assertFalse(t.state.isFullscreen)
            assertEquals(FullscreenOrientation.PORTRAIT, t.state.orientation)
            assertFalse(t.state.chromeHidden)
            assertFalse(t.state.keepScreenOn)
            assertTrue("Expected RestoreOrientation, got ${t.effect}", t.effect is FullscreenEffect.RestoreOrientation)
            val restore = t.effect as FullscreenEffect.RestoreOrientation
            assertEquals(FullscreenOrientation.PORTRAIT, restore.targetOrientation)
            assertTrue(restore.holdTargetUntilUprightOrSettle)

            // Idempotent repeat exit
            val repeat = FullscreenStateMachine.exitFullscreen(t.state)
            assertEquals(FullscreenEffect.None, repeat.effect)
        }
    }
}
