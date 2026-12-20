package com.example.core

import kotlin.math.max

/**
 * Pure state machine controlling bottom URL bar visibility on scroll.
 * Guarantees the bar never traps itself hidden on short pages and always reveals
 * cleanly on upward scroll, overscroll, bottom-edge trigger, back first-step,
 * navigation, tab/group switch, orientation change, keyboard toggle, or fullscreen exit.
 */
data class AddressBarScrollState(
    val isVisible: Boolean = true,
    val lastScrollY: Int = 0,
    val scrollAnchorY: Int = 0,
    val scrollHeightPx: Int = 0,
    val viewportHeightPx: Int = 0,
    val isScrollAtTop: Boolean = true
)

object AddressBarScrollPolicy {

    const val MIN_SCROLLABLE_RANGE_PX = 280
    const val MIN_SCROLLABLE_VIEWPORT_RATIO = 0.35f
    const val HIDE_DELTA_PX = 28
    const val SHOW_DELTA_PX = -14
    const val TOP_REVEAL_PX = 12

    /**
     * Returns true only when the page has enough vertical scroll range to reliably
     * scroll back up and reveal the URL bar after hiding it.
     */
    fun canHideForPageMetrics(scrollHeightPx: Int, viewportHeightPx: Int): Boolean {
        if (scrollHeightPx <= 0 || viewportHeightPx <= 0) return false
        val scrollableRange = scrollHeightPx - viewportHeightPx
        val requiredRange = max(
            MIN_SCROLLABLE_RANGE_PX,
            (viewportHeightPx * MIN_SCROLLABLE_VIEWPORT_RATIO).toInt()
        )
        return scrollableRange >= requiredRange
    }

    fun onPageMetrics(
        current: AddressBarScrollState,
        scrollHeightPx: Int,
        viewportHeightPx: Int
    ): AddressBarScrollState {
        val safeScrollH = scrollHeightPx.coerceAtLeast(0)
        val safeViewportH = viewportHeightPx.coerceAtLeast(0)
        val allowHide = canHideForPageMetrics(safeScrollH, safeViewportH)
        return current.copy(
            scrollHeightPx = safeScrollH,
            viewportHeightPx = safeViewportH,
            isVisible = if (!allowHide) true else current.isVisible
        )
    }

    fun onScroll(
        current: AddressBarScrollState,
        scrollY: Int,
        isFullscreen: Boolean
    ): AddressBarScrollState {
        if (isFullscreen) return current
        val safeY = scrollY.coerceAtLeast(0)
        val atTop = safeY <= 4
        val stepDelta = safeY - current.lastScrollY

        if (safeY <= TOP_REVEAL_PX) {
            return current.copy(
                isVisible = true,
                lastScrollY = safeY,
                scrollAnchorY = safeY,
                isScrollAtTop = atTop
            )
        }

        val hasKnownMetrics = current.scrollHeightPx > 0 && current.viewportHeightPx > 0
        val canHide = if (hasKnownMetrics) {
            canHideForPageMetrics(current.scrollHeightPx, current.viewportHeightPx)
        } else {
            // Before page metrics arrive (or on pages without content-script metrics),
            // only permit hiding once the page has actually scrolled well past the threshold
            // so returning upward is guaranteed possible.
            safeY >= MIN_SCROLLABLE_RANGE_PX
        }

        if (!canHide) {
            return current.copy(
                isVisible = true,
                lastScrollY = safeY,
                scrollAnchorY = safeY,
                isScrollAtTop = atTop
            )
        }

        // Reset anchor when scroll direction reverses so small smooth steps accumulate reliably.
        val prevDelta = current.lastScrollY - current.scrollAnchorY
        val reversed = (stepDelta > 0 && prevDelta < 0) || (stepDelta < 0 && prevDelta > 0)
        val effectiveAnchor = if (reversed) current.lastScrollY else current.scrollAnchorY
        val totalDelta = safeY - effectiveAnchor

        return when {
            totalDelta <= SHOW_DELTA_PX -> current.copy(
                isVisible = true,
                lastScrollY = safeY,
                scrollAnchorY = safeY,
                isScrollAtTop = atTop
            )
            totalDelta >= HIDE_DELTA_PX -> current.copy(
                isVisible = false,
                lastScrollY = safeY,
                scrollAnchorY = safeY,
                isScrollAtTop = atTop
            )
            else -> current.copy(
                isVisible = current.isVisible,
                lastScrollY = safeY,
                scrollAnchorY = effectiveAnchor,
                isScrollAtTop = atTop
            )
        }
    }

    fun onOverscrollOrUpwardGesture(current: AddressBarScrollState): AddressBarScrollState {
        return current.copy(isVisible = true)
    }

    fun onBottomEdgeReveal(current: AddressBarScrollState): AddressBarScrollState {
        return current.copy(isVisible = true)
    }

    /**
     * First-step Back reveal: if the URL bar is hidden on a web page (outside fullscreen),
     * reveal the bar instead of immediately navigating back.
     */
    fun onBackPressed(
        current: AddressBarScrollState,
        isHomepage: Boolean,
        isFullscreen: Boolean
    ): Pair<AddressBarScrollState, Boolean> {
        if (!isHomepage && !isFullscreen && !current.isVisible) {
            return current.copy(isVisible = true) to true
        }
        return current to false
    }

    /**
     * Full reset for navigation, tab switch, group switch, or homepage.
     */
    fun resetForNavigationOrTabSwitch(): AddressBarScrollState {
        return AddressBarScrollState(
            isVisible = true,
            lastScrollY = 0,
            scrollHeightPx = 0,
            viewportHeightPx = 0,
            isScrollAtTop = true
        )
    }

    /**
     * Immediate reveal while preserving known page scroll metrics (rotation, keyboard, fullscreen exit).
     */
    fun revealPreservingMetrics(current: AddressBarScrollState): AddressBarScrollState {
        return current.copy(isVisible = true)
    }
}
