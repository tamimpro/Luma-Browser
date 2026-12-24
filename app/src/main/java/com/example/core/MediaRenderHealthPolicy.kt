package com.example.core

/**
 * Pure Kotlin policy for smooth, leak-free, thermally safe media rendering across all websites.
 * Defines balanced default Gecko media thresholds (lower than desktop-sized buffers) and a
 * constrained degrade profile triggered by low memory, background trimming, or thermal pressure.
 */
data class MediaRenderProfile(
    val name: String,
    val videoEvictionThresholdBytes: Int,
    val audioEvictionThresholdBytes: Int,
    val mediaCacheSizeKb: Int,
    val videoQueueDefaultSize: Int,
    val cacheReadaheadLimitSec: Int,
    val cacheResumeThresholdSec: Int,
    val forceHardwareDecode: Boolean,
    val forceLayerAcceleration: Boolean,
    val sessionBufferCapBytes: Long
)

object MediaRenderHealthPolicy {
    // Balanced mobile defaults: prevents 200+ MB MSE stalls/OOMs while preserving smooth playback & seeking.
    val BALANCED_PROFILE = MediaRenderProfile(
        name = "balanced",
        videoEvictionThresholdBytes = 100663296, // 96 MB (was 200 MB)
        audioEvictionThresholdBytes = 16777216,  // 16 MB (was 32 MB)
        mediaCacheSizeKb = 256000,               // ~250 MB (was 500 MB)
        videoQueueDefaultSize = 12,              // was 16
        cacheReadaheadLimitSec = 120,
        cacheResumeThresholdSec = 60,
        forceHardwareDecode = true,
        forceLayerAcceleration = true,
        sessionBufferCapBytes = 48L * 1024L * 1024L // 48 MB JVM heap cap (was 128 MB)
    )

    // Safe degrade profile for low-RAM devices, memory trim pressure, or sustained thermal throttling.
    val CONSTRAINED_PROFILE = MediaRenderProfile(
        name = "constrained",
        videoEvictionThresholdBytes = 41943040,  // 40 MB
        audioEvictionThresholdBytes = 8388608,   // 8 MB
        mediaCacheSizeKb = 96000,                // ~94 MB
        videoQueueDefaultSize = 6,
        cacheReadaheadLimitSec = 45,
        cacheResumeThresholdSec = 20,
        forceHardwareDecode = false,             // keeps safe hardware decode enabled without forcing unstable codecs
        forceLayerAcceleration = false,
        sessionBufferCapBytes = 12L * 1024L * 1024L // 12 MB
    )

    /** ComponentCallbacks2.TRIM_MEMORY_* integer thresholds without requiring Android framework imports. */
    private const val TRIM_MEMORY_RUNNING_MODERATE = 5
    private const val TRIM_MEMORY_RUNNING_LOW = 10
    private const val TRIM_MEMORY_RUNNING_CRITICAL = 15
    private const val TRIM_MEMORY_BACKGROUND = 40
    private const val TRIM_MEMORY_MODERATE = 60
    private const val TRIM_MEMORY_COMPLETE = 80

    fun shouldUseConstrainedProfile(
        isLowRamDevice: Boolean,
        trimMemoryLevel: Int = 0,
        isPowerSaveMode: Boolean = false,
        thermalStatusSevereOrHigher: Boolean = false
    ): Boolean {
        return isLowRamDevice ||
            isPowerSaveMode ||
            thermalStatusSevereOrHigher ||
            trimMemoryLevel >= TRIM_MEMORY_RUNNING_LOW
    }

    fun shouldTrimBufferAggressively(trimMemoryLevel: Int): Boolean {
        return trimMemoryLevel >= TRIM_MEMORY_RUNNING_CRITICAL ||
            trimMemoryLevel >= TRIM_MEMORY_MODERATE ||
            trimMemoryLevel == TRIM_MEMORY_COMPLETE
    }

    fun shouldEnableLowStorageCap(trimMemoryLevel: Int): Boolean {
        return trimMemoryLevel >= TRIM_MEMORY_RUNNING_MODERATE ||
            trimMemoryLevel >= TRIM_MEMORY_BACKGROUND
    }

    fun resolveProfile(
        isLowRamDevice: Boolean = false,
        trimMemoryLevel: Int = 0,
        isPowerSaveMode: Boolean = false,
        thermalStatusSevereOrHigher: Boolean = false
    ): MediaRenderProfile {
        return if (
            shouldUseConstrainedProfile(
                isLowRamDevice = isLowRamDevice,
                trimMemoryLevel = trimMemoryLevel,
                isPowerSaveMode = isPowerSaveMode,
                thermalStatusSevereOrHigher = thermalStatusSevereOrHigher
            )
        ) {
            CONSTRAINED_PROFILE
        } else {
            BALANCED_PROFILE
        }
    }
}
