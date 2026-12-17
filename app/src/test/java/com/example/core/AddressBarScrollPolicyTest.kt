package com.example.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressBarScrollPolicyTest {

    @Test
    fun `short pages with insufficient scroll height never hide the URL bar`() {
        assertFalse(AddressBarScrollPolicy.canHideForPageMetrics(scrollHeightPx = 900, viewportHeightPx = 800))
        assertFalse(AddressBarScrollPolicy.canHideForPageMetrics(scrollHeightPx = 1050, viewportHeightPx = 800))
        assertTrue(AddressBarScrollPolicy.canHideForPageMetrics(scrollHeightPx = 1400, viewportHeightPx = 800))

        var state = AddressBarScrollState()
        state = AddressBarScrollPolicy.onPageMetrics(state, scrollHeightPx = 980, viewportHeightPx = 800)
        // Even with downward scroll events, bar MUST remain visible on a short page
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 40, isFullscreen = false)
        assertTrue(state.isVisible)
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 120, isFullscreen = false)
        assertTrue(state.isVisible)
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 180, isFullscreen = false)
        assertTrue(state.isVisible)
    }

    @Test
    fun `tall pages hide on downward scroll and immediately reveal on upward scroll overscroll bottom edge or back`() {
        var state = AddressBarScrollState()
        state = AddressBarScrollPolicy.onPageMetrics(state, scrollHeightPx = 2800, viewportHeightPx = 800)

        // Downward scroll hides bar cleanly
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 40, isFullscreen = false)
        assertFalse(state.isVisible)

        // Small upward scroll reveals immediately
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 25, isFullscreen = false)
        assertTrue(state.isVisible)

        // Hide again, then test overscroll/upward touch reveal
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 90, isFullscreen = false)
        assertFalse(state.isVisible)
        state = AddressBarScrollPolicy.onOverscrollOrUpwardGesture(state)
        assertTrue(state.isVisible)

        // Hide again, then test bottom-edge tap/swipe reveal
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 160, isFullscreen = false)
        assertFalse(state.isVisible)
        state = AddressBarScrollPolicy.onBottomEdgeReveal(state)
        assertTrue(state.isVisible)

        // Hide again, then test system Back first-step reveals bar before navigating back
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 240, isFullscreen = false)
        assertFalse(state.isVisible)
        val (afterBack, consumed) = AddressBarScrollPolicy.onBackPressed(
            current = state,
            isHomepage = false,
            isFullscreen = false
        )
        assertTrue(consumed)
        assertTrue(afterBack.isVisible)

        // Second Back does NOT get consumed because bar is already visible
        val (_, consumedSecond) = AddressBarScrollPolicy.onBackPressed(
            current = afterBack,
            isHomepage = false,
            isFullscreen = false
        )
        assertFalse(consumedSecond)
    }

    @Test
    fun `shrinking page metrics navigation tab switch and orientation or keyboard reveal the URL bar`() {
        var state = AddressBarScrollState()
        state = AddressBarScrollPolicy.onPageMetrics(state, scrollHeightPx = 2400, viewportHeightPx = 800)
        state = AddressBarScrollPolicy.onScroll(state, scrollY = 80, isFullscreen = false)
        assertFalse(state.isVisible)

        // If page dynamically shrinks to short height, bar immediately comes back
        val afterShrink = AddressBarScrollPolicy.onPageMetrics(state, scrollHeightPx = 860, viewportHeightPx = 800)
        assertTrue(afterShrink.isVisible)

        // Orientation / keyboard / fullscreen exit reveals bar while preserving metrics
        val afterConfig = AddressBarScrollPolicy.revealPreservingMetrics(state)
        assertTrue(afterConfig.isVisible)

        // Navigation / tab switch resets all scroll state cleanly
        val afterNav = AddressBarScrollPolicy.resetForNavigationOrTabSwitch()
        assertTrue(afterNav.isVisible)
        assertTrue(afterNav.isScrollAtTop)
    }
}
