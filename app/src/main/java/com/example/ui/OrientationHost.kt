package com.example.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Single CompositionLocal bridge allowing in-app fullscreen players (Watch Movie) to request
 * and release orientation through MainActivity's single OrientationController.
 * No screen, composable, overlay, or delegate may set Activity.requestedOrientation directly.
 */
interface OrientationHost {
    fun requestWatchMovieLandscape(reason: String)
    fun releaseWatchMovieOrientation(reason: String, immediateDefault: Boolean = false)
    fun isWatchMovieOrientationLocked(): Boolean
    fun onWatchPlayerActiveChanged(active: Boolean)
    fun isInPipModeNow(): Boolean
}

private object NoOpOrientationHost : OrientationHost {
    override fun requestWatchMovieLandscape(reason: String) = Unit
    override fun releaseWatchMovieOrientation(reason: String, immediateDefault: Boolean) = Unit
    override fun isWatchMovieOrientationLocked(): Boolean = false
    override fun onWatchPlayerActiveChanged(active: Boolean) = Unit
    override fun isInPipModeNow(): Boolean = false
}

val LocalOrientationController = staticCompositionLocalOf<OrientationHost> { NoOpOrientationHost }
