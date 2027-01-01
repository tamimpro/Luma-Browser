package com.example.core

/**
 * Pure Kotlin policy for persistent supported background playback, task removal survival,
 * network-drop recovery, battery optimization consent gating, and OEM battery guidance.
 */
enum class ManufacturerFamily(val displayName: String) {
    SAMSUNG("Samsung"),
    XIAOMI("Xiaomi / Redmi / POCO"),
    OPPO("OPPO"),
    REALME("Realme"),
    VIVO("Vivo / iQOO"),
    ONEPLUS("OnePlus"),
    HUAWEI("Huawei / Honor"),
    GOOGLE("Google Pixel"),
    OTHER("Android")
}

data class BatteryGuidance(
    val manufacturer: ManufacturerFamily,
    val title: String,
    val steps: List<String>,
    val settingsHint: String
)

data class BackgroundPermissionSnapshot(
    val runtimeNotificationGranted: Boolean,
    val appNotificationsEnabled: Boolean,
    val channelEnabled: Boolean,
    val channelLockscreenVisible: Boolean,
    val batteryUnrestricted: Boolean
) {
    val notificationsFullyVisibleOnLockscreen: Boolean
        get() = runtimeNotificationGranted &&
            appNotificationsEnabled &&
            channelEnabled &&
            channelLockscreenVisible
}

object BackgroundPlaybackPolicy {
    const val WAKE_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L

    fun shouldKeepServiceAlive(
        backgroundPlayEnabled: Boolean,
        isMediaActive: Boolean,
        isTransitioningTrack: Boolean,
        userExplicitlyStopped: Boolean
    ): Boolean {
        if (userExplicitlyStopped) return false
        if (!backgroundPlayEnabled && !isTransitioningTrack) return false
        return isMediaActive || isTransitioningTrack
    }

    fun resolveStartStickyMode(
        backgroundPlayEnabled: Boolean,
        isMediaActive: Boolean,
        isTransitioningTrack: Boolean,
        userExplicitlyStopped: Boolean
    ): Boolean {
        return shouldKeepServiceAlive(
            backgroundPlayEnabled = backgroundPlayEnabled,
            isMediaActive = isMediaActive,
            isTransitioningTrack = isTransitioningTrack,
            userExplicitlyStopped = userExplicitlyStopped
        )
    }

    fun shouldKeepNotificationOnTaskRemoved(
        backgroundPlayEnabled: Boolean,
        isMediaActive: Boolean,
        isPlaying: Boolean,
        userExplicitlyStopped: Boolean,
        isTransitioningTrack: Boolean = false
    ): Boolean {
        if (!backgroundPlayEnabled || userExplicitlyStopped) return false
        return (isMediaActive && isPlaying) || isTransitioningTrack
    }

    fun shouldRenewWakeLockOnScreenOff(
        backgroundPlayEnabled: Boolean,
        isMediaActive: Boolean,
        isPlaying: Boolean,
        userExplicitlyStopped: Boolean,
        isTransitioningTrack: Boolean = false
    ): Boolean {
        if (!backgroundPlayEnabled || userExplicitlyStopped) return false
        return (isMediaActive && isPlaying) || isTransitioningTrack
    }

    fun shouldResumeAfterNetworkRestore(
        backgroundPlayEnabled: Boolean,
        isMediaActive: Boolean,
        lostDuringPlayback: Boolean,
        userExplicitlyPaused: Boolean,
        userExplicitlyStopped: Boolean
    ): Boolean {
        return backgroundPlayEnabled &&
            isMediaActive &&
            lostDuringPlayback &&
            !userExplicitlyPaused &&
            !userExplicitlyStopped
    }

    fun shouldAcquireWakeLock(
        backgroundPlayEnabled: Boolean,
        isMediaActive: Boolean,
        isPlaying: Boolean,
        userExplicitlyStopped: Boolean,
        isTransitioningTrack: Boolean = false
    ): Boolean {
        return backgroundPlayEnabled &&
            !userExplicitlyStopped &&
            ((isMediaActive && isPlaying) || isTransitioningTrack)
    }

    fun shouldOfferBatteryExemption(
        backgroundPlayEnabled: Boolean,
        isIgnoringOptimizations: Boolean,
        userDismissedOrDeclined: Boolean = false
    ): Boolean {
        return backgroundPlayEnabled && !isIgnoringOptimizations && !userDismissedOrDeclined
    }

    fun isStandaloneOwnerId(ownerId: String): Boolean {
        if (ownerId.isBlank()) return false
        return ownerId == WebAppPolicy.YOUTUBE_APP_ID ||
            ownerId == WebAppPolicy.YOUTUBE_MUSIC_APP_ID ||
            ownerId.startsWith("luma_pwa_")
    }

    /**
     * Prevents a background browser tab from silently hijacking MediaPlaybackBridge callbacks
     * (notification, lock screen, headset keys) while a standalone shortcut is actively playing.
     * Explicit user-initiated play actions (`incomingExplicitPlay = true`) always take ownership.
     */
    fun shouldAllowMediaOwnerTakeover(
        currentOwnerId: String,
        incomingOwnerId: String,
        isCurrentPlaying: Boolean,
        currentOwnerIsStandalone: Boolean = isStandaloneOwnerId(currentOwnerId),
        incomingOwnerIsStandalone: Boolean = isStandaloneOwnerId(incomingOwnerId),
        incomingExplicitPlay: Boolean = false
    ): Boolean {
        if (incomingOwnerId.isBlank()) return false
        if (currentOwnerId.isBlank() || currentOwnerId == incomingOwnerId) return true
        if (incomingExplicitPlay) return true
        if (currentOwnerIsStandalone && isCurrentPlaying && !incomingOwnerIsStandalone) {
            return false
        }
        return true
    }

    fun buildMissingPermissionSummary(
        notificationsGranted: Boolean,
        batteryUnrestricted: Boolean
    ): String? {
        return when {
            !notificationsGranted && !batteryUnrestricted ->
                "Allow Luma notifications and unrestricted battery so background playback keeps playing with lockscreen controls."
            !notificationsGranted ->
                "Allow Luma notifications to keep lockscreen media controls visible during background playback."
            !batteryUnrestricted ->
                "Allow unrestricted battery for Luma so Android does not stop music after the screen turns off."
            else -> null
        }
    }

    fun buildDetailedPermissionSummary(snapshot: BackgroundPermissionSnapshot): String? {
        val notifOk = snapshot.runtimeNotificationGranted && snapshot.appNotificationsEnabled && snapshot.channelEnabled
        val lockHidden = notifOk && !snapshot.channelLockscreenVisible
        return when {
            !notifOk && !snapshot.batteryUnrestricted ->
                "Allow Luma notifications and unrestricted battery so playback continues with lockscreen controls."
            !snapshot.runtimeNotificationGranted || !snapshot.appNotificationsEnabled ->
                "Allow Luma notifications so media controls stay visible on your lockscreen during background playback."
            !snapshot.channelEnabled ->
                "Luma's Media Playback notification channel is blocked. Re-enable it in Android notification settings."
            lockHidden ->
                "Luma's Media Playback notifications are hidden on the lockscreen. Set lockscreen visibility to Show in settings."
            !snapshot.batteryUnrestricted ->
                "Allow unrestricted battery for Luma so Android does not stop background audio when your screen is off."
            else -> null
        }
    }

    fun detectManufacturer(rawManufacturer: String, rawBrand: String = ""): ManufacturerFamily {
        val combined = "${rawManufacturer.trim()} ${rawBrand.trim()}".lowercase()
        return when {
            "samsung" in combined -> ManufacturerFamily.SAMSUNG
            "xiaomi" in combined || "redmi" in combined || "poco" in combined -> ManufacturerFamily.XIAOMI
            "oneplus" in combined -> ManufacturerFamily.ONEPLUS
            "realme" in combined -> ManufacturerFamily.REALME
            "oppo" in combined -> ManufacturerFamily.OPPO
            "vivo" in combined || "iqoo" in combined -> ManufacturerFamily.VIVO
            "huawei" in combined || "honor" in combined -> ManufacturerFamily.HUAWEI
            "google" in combined || "pixel" in combined -> ManufacturerFamily.GOOGLE
            else -> ManufacturerFamily.OTHER
        }
    }

    fun buildManufacturerGuidance(
        rawManufacturer: String,
        rawBrand: String = ""
    ): BatteryGuidance {
        val family = detectManufacturer(rawManufacturer, rawBrand)
        return when (family) {
            ManufacturerFamily.SAMSUNG -> BatteryGuidance(
                manufacturer = family,
                title = "Samsung battery settings",
                steps = listOf(
                    "Open App info -> Battery and select Unrestricted.",
                    "Open Settings -> Battery -> Background usage limits -> Never sleeping apps and add LumaBrowser.",
                    "Turn off Put unused apps to sleep for LumaBrowser so screen-off playback keeps running."
                ),
                settingsHint = "Some One UI versions pause apps left in Deep sleeping apps even with a media notification."
            )
            ManufacturerFamily.XIAOMI -> BatteryGuidance(
                manufacturer = family,
                title = "Xiaomi / Redmi / POCO battery settings",
                steps = listOf(
                    "Open App info -> Battery saver and choose No restrictions.",
                    "Enable Autostart in App info if shown on your MIUI or HyperOS version.",
                    "Lock LumaBrowser in Recents (press and hold -> Lock) if your device closes background media."
                ),
                settingsHint = "HyperOS and MIUI aggressively close background tabs when Battery saver is set to Smart."
            )
            ManufacturerFamily.OPPO -> BatteryGuidance(
                manufacturer = family,
                title = "OPPO battery settings",
                steps = listOf(
                    "Open App info -> Battery usage and enable Allow background activity.",
                    "Disable Auto-launch restrictions for LumaBrowser if listed.",
                    "Exclude LumaBrowser from Sleep standby optimization in Battery settings."
                ),
                settingsHint = "ColorOS may suspend background audio after the screen stays off for several minutes."
            )
            ManufacturerFamily.REALME -> BatteryGuidance(
                manufacturer = family,
                title = "Realme battery settings",
                steps = listOf(
                    "Open App info -> Battery usage and enable Allow background activity.",
                    "Turn off Optimize battery use or select Don't optimize for LumaBrowser.",
                    "Disable Sleep standby optimization if playback stops overnight."
                ),
                settingsHint = "Realme UI can stop background services unless Allow background activity is enabled."
            )
            ManufacturerFamily.VIVO -> BatteryGuidance(
                manufacturer = family,
                title = "Vivo / iQOO battery settings",
                steps = listOf(
                    "Open App info -> Battery and select Unrestricted.",
                    "Enable Allow high background power consumption in Settings -> Battery -> Background power consumption management.",
                    "Allow Autostart if available on your FuntouchOS version."
                ),
                settingsHint = "FuntouchOS restricts background playback by default unless Unrestricted is chosen."
            )
            ManufacturerFamily.ONEPLUS -> BatteryGuidance(
                manufacturer = family,
                title = "OnePlus battery settings",
                steps = listOf(
                    "Open App info -> Battery usage and enable Allow background activity.",
                    "Set Battery optimization to Don't optimize.",
                    "Turn off Adaptive sleep or Sleep standby optimization if playback stops when locked."
                ),
                settingsHint = "OxygenOS shares power management behavior with ColorOS on newer Android releases."
            )
            ManufacturerFamily.HUAWEI -> BatteryGuidance(
                manufacturer = family,
                title = "Huawei / Honor battery settings",
                steps = listOf(
                    "Open App info -> Battery -> App launch.",
                    "Turn off Manage automatically for LumaBrowser.",
                    "Enable Auto-launch, Secondary launch, and Run in background."
                ),
                settingsHint = "EMUI requires manual App launch permission to keep foreground media alive."
            )
            ManufacturerFamily.GOOGLE -> BatteryGuidance(
                manufacturer = family,
                title = "Google Pixel battery settings",
                steps = listOf(
                    "Open App info -> App battery usage and select Unrestricted.",
                    "Keep Background playback enabled in LumaBrowser Media settings."
                ),
                settingsHint = "Unrestricted prevents Doze from pausing audio during long screen-off sessions."
            )
            ManufacturerFamily.OTHER -> BatteryGuidance(
                manufacturer = family,
                title = "Android battery settings",
                steps = listOf(
                    "Open App info -> Battery and select Unrestricted or Don't optimize.",
                    "Keep LumaBrowser excluded from sleeping apps or aggressive task cleaners."
                ),
                settingsHint = "Exact menu names vary by device maker and Android version."
            )
        }
    }
}

/**
 * Pure Kotlin throttling and deduplication policy for MediaPlaybackService IPC updates
 * and checkpoint disk writes so high-frequency onPositionState ticks never stall playback.
 */
object MediaServiceUpdatePolicy {
    const val POSITION_SYNC_INTERVAL_MS = 5_000L
    const val SEEK_JUMP_THRESHOLD_MS = 2_000L
    const val CHECKPOINT_INTERVAL_MS = 15_000L

    data class MediaUpdateSnapshot(
        val tabId: String,
        val title: String,
        val artist: String,
        val isPlaying: Boolean,
        val isActive: Boolean,
        val hasArtwork: Boolean,
        val artworkHash: Int,
        val positionMs: Long,
        val durationMs: Long,
        val playbackRate: Float,
        val canSeek: Boolean,
        val isStandaloneOwner: Boolean,
        val ownerAppId: String,
        val ownerStartUrl: String
    )

    fun hasMeaningfulChange(prev: MediaUpdateSnapshot?, next: MediaUpdateSnapshot): Boolean {
        if (prev == null) return true
        return prev.tabId != next.tabId ||
            prev.title != next.title ||
            prev.artist != next.artist ||
            prev.isPlaying != next.isPlaying ||
            prev.isActive != next.isActive ||
            prev.hasArtwork != next.hasArtwork ||
            prev.artworkHash != next.artworkHash ||
            prev.durationMs != next.durationMs ||
            prev.playbackRate != next.playbackRate ||
            prev.canSeek != next.canSeek ||
            prev.isStandaloneOwner != next.isStandaloneOwner ||
            prev.ownerAppId != next.ownerAppId ||
            prev.ownerStartUrl != next.ownerStartUrl
    }

    fun shouldDispatchServiceUpdate(
        prev: MediaUpdateSnapshot?,
        next: MediaUpdateSnapshot,
        serviceRunning: Boolean,
        nowMs: Long,
        lastDispatchMs: Long
    ): Boolean {
        if (!serviceRunning) return true
        if (hasMeaningfulChange(prev, next)) return true
        if (prev != null && prev.positionMs >= 0L && next.positionMs >= 0L) {
            val delta = kotlin.math.abs(next.positionMs - prev.positionMs)
            if (delta >= SEEK_JUMP_THRESHOLD_MS) return true
        }
        return lastDispatchMs <= 0L || (nowMs - lastDispatchMs) >= POSITION_SYNC_INTERVAL_MS
    }

    fun shouldPersistCheckpoint(
        prev: MediaUpdateSnapshot?,
        next: MediaUpdateSnapshot,
        nowMs: Long,
        lastCheckpointMs: Long
    ): Boolean {
        if (!next.isActive) return true
        if (hasMeaningfulChange(prev, next)) return true
        if (prev != null && prev.positionMs >= 0L && next.positionMs >= 0L) {
            if (kotlin.math.abs(next.positionMs - prev.positionMs) >= SEEK_JUMP_THRESHOLD_MS * 2) return true
        }
        return lastCheckpointMs <= 0L || (nowMs - lastCheckpointMs) >= CHECKPOINT_INTERVAL_MS
    }
}

