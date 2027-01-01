package com.example.media

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.AmbientVfxMode
import com.example.core.AodVisualPolicy
import com.example.core.AudioFocusActionType
import com.example.core.AudioFocusSignal
import com.example.core.AudioSessionStateMachine
import com.example.core.BackgroundPlaybackPolicy
import com.example.core.LumaBrandPolicy
import com.example.core.MediaServiceUpdatePolicy
import com.example.core.SafeUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveMediaInfo(
    val tabId: String = "",
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val isActive: Boolean = false,
    val artwork: Bitmap? = null,
    val positionMs: Long = PlaybackState.PLAYBACK_POSITION_UNKNOWN,
    val durationMs: Long = -1L,
    val playbackRate: Float = 1.0f,
    val canSeek: Boolean = false,
    val isStandaloneOwner: Boolean = false,
    val ownerAppId: String = "",
    val ownerStartUrl: String = "",
    val pageUrl: String = "",
    val isPlayerPageExpanded: Boolean = false,
    val isAdPlaying: Boolean = false,
    val canGoPrevious: Boolean = true,
    val artworkUrl: String = "",
    val isOfflineLocalOwner: Boolean = false
)

/**
 * Coordinates GeckoView MediaSession events with the foreground MediaPlaybackService
 * and optional lock-screen / AOD-style ambient VFX presentations.
 */
object MediaPlaybackBridge {
    private val _mediaInfo = MutableStateFlow(ActiveMediaInfo())
    val mediaInfo: StateFlow<ActiveMediaInfo> = _mediaInfo.asStateFlow()

    @Volatile
    var backgroundPlayEnabled: Boolean = true
    @Volatile
    var aodVfxEnabled: Boolean = true
    @Volatile
    var lockScreenVfxEnabled: Boolean = true

    var onPlayCommand: (() -> Unit)? = null
    var onPauseCommand: (() -> Unit)? = null
    var onStopCommand: (() -> Unit)? = null
    var onNextCommand: (() -> Unit)? = null
    var onPreviousCommand: (() -> Unit)? = null
    var onOpenPlayerCommand: (() -> Unit)? = null
    var onSeekToCommand: ((Double) -> Unit)? = null
    var onDuckCommand: ((Float) -> Unit)? = null
    var onUnduckCommand: (() -> Unit)? = null
    var onRecoverAudioCommand: ((positionMs: Long, wasPlaying: Boolean) -> Unit)? = null

    fun triggerPlaybackRecovery() {
        val current = _mediaInfo.value
        val posMs = current.positionMs.coerceAtLeast(0L)
        val recover = onRecoverAudioCommand
        if (recover != null) {
            recover.invoke(posMs, true)
        } else {
            onPlayCommand?.invoke()
        }
    }

    @Volatile
    var isTransitioningTrack: Boolean = false
    @Volatile
    var isServiceRunning: Boolean = false
    @Volatile
    var pendingForegroundStart: Boolean = false
    @Volatile
    var userExplicitlyStopped: Boolean = false
    @Volatile
    var userExplicitlyPaused: Boolean = false
    @Volatile
    var bgAdvanceEpoch: Long = 0L

    private val bridgeMainHandler = Handler(Looper.getMainLooper())
    private val clearTransitionRunnable = Runnable { isTransitioningTrack = false }
    @Volatile
    private var lastDispatchedSnapshot: MediaServiceUpdatePolicy.MediaUpdateSnapshot? = null
    @Volatile
    private var lastDispatchAtMs: Long = 0L
    @Volatile
    private var lastCheckpointSnapshot: MediaServiceUpdatePolicy.MediaUpdateSnapshot? = null
    @Volatile
    private var lastCheckpointAtMs: Long = 0L

    fun beginTrackTransition(durationMs: Long = 2_000L) {
        isTransitioningTrack = true
        bridgeMainHandler.removeCallbacks(clearTransitionRunnable)
        bridgeMainHandler.postDelayed(clearTransitionRunnable, durationMs.coerceIn(400L, 8_000L))
    }

    fun clearTrackTransition() {
        bridgeMainHandler.removeCallbacks(clearTransitionRunnable)
        isTransitioningTrack = false
    }

    internal fun toSnapshot(info: ActiveMediaInfo): MediaServiceUpdatePolicy.MediaUpdateSnapshot {
        val art = info.artwork
        return MediaServiceUpdatePolicy.MediaUpdateSnapshot(
            tabId = info.tabId,
            title = info.title,
            artist = info.artist,
            isPlaying = info.isPlaying,
            isActive = info.isActive,
            hasArtwork = art != null,
            artworkHash = art?.let { System.identityHashCode(it) } ?: 0,
            positionMs = info.positionMs,
            durationMs = info.durationMs,
            playbackRate = info.playbackRate,
            canSeek = info.canSeek,
            isStandaloneOwner = info.isStandaloneOwner,
            ownerAppId = info.ownerAppId,
            ownerStartUrl = info.ownerStartUrl
        )
    }

    internal fun shouldWriteCheckpoint(info: ActiveMediaInfo): Boolean {
        val now = System.currentTimeMillis()
        val snap = toSnapshot(info)
        val shouldWrite = MediaServiceUpdatePolicy.shouldPersistCheckpoint(
            prev = lastCheckpointSnapshot,
            next = snap,
            nowMs = now,
            lastCheckpointMs = lastCheckpointAtMs
        )
        if (shouldWrite) {
            lastCheckpointSnapshot = snap
            lastCheckpointAtMs = now
        }
        return shouldWrite
    }

    fun resetDispatchCache() {
        lastDispatchedSnapshot = null
        lastDispatchAtMs = 0L
        lastCheckpointSnapshot = null
        lastCheckpointAtMs = 0L
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return SafeUtils.safeCall("MediaPlaybackBridge", false) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.canUseFullScreenIntent() == true
        }
    }

    private fun sanitize(info: ActiveMediaInfo): ActiveMediaInfo = info.copy(
        title = LumaBrandPolicy.sanitizeUserVisibleBrand(info.title),
        artist = LumaBrandPolicy.sanitizeUserVisibleBrand(info.artist),
        artwork = info.artwork?.takeIf { !it.isRecycled }
    )

    fun updateMedia(info: ActiveMediaInfo) {
        _mediaInfo.value = sanitize(info)
    }

    fun startOrUpdateService(context: Context, info: ActiveMediaInfo) {
        val prev = _mediaInfo.value
        val clean = sanitize(info)
        _mediaInfo.value = clean
        val startedNewTrack = (clean.title.isNotBlank() && clean.title != prev.title) ||
            (clean.artist.isNotBlank() && clean.artist != prev.artist) ||
            (clean.isPlaying && !prev.isPlaying)
        if (startedNewTrack) {
            bgAdvanceEpoch++
        }
        if (clean.isPlaying) {
            userExplicitlyStopped = false
            userExplicitlyPaused = false
        }
        if (clean.isActive) {
            val now = System.currentTimeMillis()
            val snap = toSnapshot(clean)
            if (!MediaServiceUpdatePolicy.shouldDispatchServiceUpdate(
                    prev = lastDispatchedSnapshot,
                    next = snap,
                    serviceRunning = isServiceRunning,
                    nowMs = now,
                    lastDispatchMs = lastDispatchAtMs
                )
            ) {
                return
            }
            lastDispatchedSnapshot = snap
            lastDispatchAtMs = now
        } else {
            if (isTransitioningTrack) return
            resetDispatchCache()
        }
        SafeUtils.safeRun("MediaPlaybackBridge") {
            val intent = Intent(context, MediaPlaybackService::class.java).apply {
                action = MediaPlaybackService.ACTION_UPDATE
            }
            if (clean.isActive) {
                if (isServiceRunning) {
                    val started = SafeUtils.safeCall("MediaPlaybackBridge", false) {
                        context.startService(intent) != null
                    }
                    if (!started) {
                        pendingForegroundStart = true
                        val fgsOk = SafeUtils.safeCall("MediaPlaybackBridge", false) {
                            ContextCompat.startForegroundService(context, intent)
                            true
                        }
                        if (!fgsOk) pendingForegroundStart = false
                    }
                } else {
                    pendingForegroundStart = true
                    val fgsOk = SafeUtils.safeCall("MediaPlaybackBridge", false) {
                        ContextCompat.startForegroundService(context, intent)
                        true
                    }
                    if (!fgsOk) pendingForegroundStart = false
                }
            } else {
                userExplicitlyStopped = true
                if (pendingForegroundStart) {
                    // Let the queued startForegroundService complete startForeground() first and self-stop cleanly.
                    return@safeRun
                }
                if (isServiceRunning) {
                    val stopIntent = Intent(context, MediaPlaybackService::class.java).apply {
                        action = MediaPlaybackService.ACTION_STOP
                    }
                    val delivered = SafeUtils.safeCall("MediaPlaybackBridge", false) {
                        context.startService(stopIntent) != null
                    }
                    if (!delivered) {
                        isServiceRunning = false
                        context.stopService(Intent(context, MediaPlaybackService::class.java))
                    }
                }
            }
        }
    }

    fun stopService(context: Context) {
        clearTrackTransition()
        resetDispatchCache()
        val wasPendingFgs = pendingForegroundStart
        val wasRunning = isServiceRunning
        userExplicitlyStopped = true
        userExplicitlyPaused = true
        bgAdvanceEpoch++
        _mediaInfo.value = ActiveMediaInfo()
        MediaPlaybackService.clearCheckpoint(context)
        if (wasPendingFgs) {
            // Do NOT call stopService() before the queued startForegroundService() calls startForeground().
            // onCreate/onStartCommand will promote synchronously, observe userExplicitlyStopped, and self-stop.
            return
        }
        if (!wasRunning) {
            return
        }
        SafeUtils.safeRun("MediaPlaybackBridge") {
            val stopIntent = Intent(context, MediaPlaybackService::class.java).apply {
                action = MediaPlaybackService.ACTION_STOP
            }
            val delivered = SafeUtils.safeCall("MediaPlaybackBridge", false) {
                context.startService(stopIntent) != null
            }
            if (!delivered) {
                isServiceRunning = false
                context.stopService(Intent(context, MediaPlaybackService::class.java))
            }
        }
    }
}

class MediaPlaybackService : Service() {

    companion object {
        const val CHANNEL_ID = "luma_media_playback"
        const val NOTIFICATION_ID = 4102
        const val ACTION_UPDATE = "com.example.media.UPDATE"
        const val ACTION_PLAY = "com.example.media.PLAY"
        const val ACTION_PAUSE = "com.example.media.PAUSE"
        const val ACTION_PREV = "com.example.media.PREV"
        const val ACTION_NEXT = "com.example.media.NEXT"
        const val ACTION_STOP = "com.example.media.STOP"
        private const val CHECKPOINT_PREFS = "luma_playback_checkpoint"
        private const val KEY_TAB_ID = "tab_id"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_POS_MS = "pos_ms"
        private const val KEY_DUR_MS = "dur_ms"
        private const val KEY_RATE = "rate"
        private const val KEY_CAN_SEEK = "can_seek"
        private const val KEY_STANDALONE = "standalone"
        private const val KEY_OWNER_APP_ID = "owner_app_id"
        private const val KEY_OWNER_START_URL = "owner_start_url"
        private const val KEY_WAS_PLAYING = "was_playing"
        private const val KEY_ACTIVE = "active"
        private const val KEY_SAVED_AT = "saved_at"

        fun saveCheckpoint(context: Context, info: ActiveMediaInfo) {
            if (!info.isActive) {
                clearCheckpoint(context)
                return
            }
            SafeUtils.safeRun("MediaService") {
                context.applicationContext
                    .getSharedPreferences(CHECKPOINT_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_TAB_ID, info.tabId)
                    .putString(KEY_TITLE, LumaBrandPolicy.sanitizeUserVisibleBrand(info.title))
                    .putString(KEY_ARTIST, LumaBrandPolicy.sanitizeUserVisibleBrand(info.artist))
                    .putLong(KEY_POS_MS, info.positionMs)
                    .putLong(KEY_DUR_MS, info.durationMs)
                    .putFloat(KEY_RATE, info.playbackRate)
                    .putBoolean(KEY_CAN_SEEK, info.canSeek)
                    .putBoolean(KEY_STANDALONE, info.isStandaloneOwner)
                    .putString(KEY_OWNER_APP_ID, info.ownerAppId)
                    .putString(KEY_OWNER_START_URL, info.ownerStartUrl)
                    .putBoolean(KEY_WAS_PLAYING, info.isPlaying)
                    .putBoolean(KEY_ACTIVE, info.isActive)
                    .putLong(KEY_SAVED_AT, System.currentTimeMillis())
                    .apply()
            }
        }

        fun loadCheckpoint(context: Context): ActiveMediaInfo? {
            return SafeUtils.safeCall("MediaService", null) {
                val prefs = context.applicationContext
                    .getSharedPreferences(CHECKPOINT_PREFS, Context.MODE_PRIVATE)
                if (!prefs.getBoolean(KEY_ACTIVE, false)) return@safeCall null
                val tabId = prefs.getString(KEY_TAB_ID, "").orEmpty()
                if (tabId.isBlank()) return@safeCall null
                ActiveMediaInfo(
                    tabId = tabId,
                    title = LumaBrandPolicy.sanitizeUserVisibleBrand(prefs.getString(KEY_TITLE, "")),
                    artist = LumaBrandPolicy.sanitizeUserVisibleBrand(prefs.getString(KEY_ARTIST, "")),
                    isPlaying = prefs.getBoolean(KEY_WAS_PLAYING, false),
                    isActive = true,
                    positionMs = prefs.getLong(KEY_POS_MS, PlaybackState.PLAYBACK_POSITION_UNKNOWN),
                    durationMs = prefs.getLong(KEY_DUR_MS, -1L),
                    playbackRate = prefs.getFloat(KEY_RATE, 1.0f),
                    canSeek = prefs.getBoolean(KEY_CAN_SEEK, false),
                    isStandaloneOwner = prefs.getBoolean(KEY_STANDALONE, false),
                    ownerAppId = prefs.getString(KEY_OWNER_APP_ID, "").orEmpty(),
                    ownerStartUrl = prefs.getString(KEY_OWNER_START_URL, "").orEmpty()
                )
            }
        }

        fun clearCheckpoint(context: Context) {
            SafeUtils.safeRun("MediaService") {
                context.applicationContext
                    .getSharedPreferences(CHECKPOINT_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply()
            }
        }
    }

    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private var connectivityManager: ConnectivityManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null
    private val focusStateMachine = AudioSessionStateMachine()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var hasAudioFocus = false
    private var isForeground = false
    private var isStopping = false
    private var userExplicitlyPaused = false
    private var needsResumeAfterNetwork = false
    private var savedNetworkPositionMs = 0L
    private var noisyReceiverRegistered = false
    private var screenReceiverRegistered = false
    private var networkCallbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            val info = MediaPlaybackBridge.mediaInfo.value
            if (MediaPlaybackBridge.backgroundPlayEnabled &&
                info.isActive &&
                info.isPlaying &&
                !userExplicitlyPaused &&
                !MediaPlaybackBridge.userExplicitlyStopped
            ) {
                needsResumeAfterNetwork = true
                savedNetworkPositionMs = info.positionMs.coerceAtLeast(0L)
            }
        }

        override fun onAvailable(network: Network) {
            if (!needsResumeAfterNetwork) return
            val info = MediaPlaybackBridge.mediaInfo.value
            val shouldResume = BackgroundPlaybackPolicy.shouldResumeAfterNetworkRestore(
                backgroundPlayEnabled = MediaPlaybackBridge.backgroundPlayEnabled,
                isMediaActive = info.isActive,
                lostDuringPlayback = needsResumeAfterNetwork,
                userExplicitlyPaused = userExplicitlyPaused,
                userExplicitlyStopped = MediaPlaybackBridge.userExplicitlyStopped
            )
            needsResumeAfterNetwork = false
            if (!shouldResume) return
            val posMs = savedNetworkPositionMs
            mainHandler.post {
                SafeUtils.safeRun("MediaService") {
                    requestAudioFocus()
                    val recover = MediaPlaybackBridge.onRecoverAudioCommand
                    if (recover != null) {
                        recover.invoke(posMs, true)
                    } else {
                        MediaPlaybackBridge.onPlayCommand?.invoke()
                    }
                }
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                userExplicitlyPaused = true
                releaseWakeLock()
                val cb = MediaPlaybackBridge.onPauseCommand
                if (cb != null) {
                    SafeUtils.safeRun("MediaService") { cb.invoke() }
                } else {
                    val cur = MediaPlaybackBridge.mediaInfo.value
                    if (cur.isActive && cur.isPlaying) {
                        MediaPlaybackBridge.updateMedia(cur.copy(isPlaying = false))
                        updateSessionAndNotification(MediaPlaybackBridge.mediaInfo.value)
                    }
                }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val media = MediaPlaybackBridge.mediaInfo.value
            if (action == Intent.ACTION_SCREEN_OFF) {
                if (BackgroundPlaybackPolicy.shouldRenewWakeLockOnScreenOff(
                        backgroundPlayEnabled = MediaPlaybackBridge.backgroundPlayEnabled,
                        isMediaActive = media.isActive,
                        isPlaying = media.isPlaying,
                        userExplicitlyStopped = MediaPlaybackBridge.userExplicitlyStopped,
                        isTransitioningTrack = MediaPlaybackBridge.isTransitioningTrack
                    )
                ) {
                    syncWakeLock(media.copy(isPlaying = true))
                    updateSessionAndNotification(media)
                }
                return
            }
            if (action == Intent.ACTION_SCREEN_ON) {
                SafeUtils.safeRun("MediaService") {
                    val km = getSystemService(KeyguardManager::class.java)
                    val pm = getSystemService(PowerManager::class.java)
                    val isLocked = km?.isKeyguardLocked == true
                    val powerSave = pm?.isPowerSaveMode == true
                    val shouldShow = AodVisualPolicy.shouldShowLockScreenVfx(
                        settingEnabled = MediaPlaybackBridge.lockScreenVfxEnabled,
                        backgroundPlayEnabled = MediaPlaybackBridge.backgroundPlayEnabled,
                        isPlaying = media.isPlaying,
                        isMediaActive = media.isActive,
                        isDeviceLocked = isLocked,
                        isPowerSaveActive = powerSave
                    )
                    if (shouldShow && MediaPlaybackBridge.canUseFullScreenIntent(this@MediaPlaybackService)) {
                        AodVisualActivity.launchIfAllowed(
                            context = this@MediaPlaybackService,
                            mode = AmbientVfxMode.LOCK_SCREEN,
                            settingEnabled = MediaPlaybackBridge.lockScreenVfxEnabled
                        )
                    }
                }
            }
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val signal = when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> AudioFocusSignal.LOSS
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> AudioFocusSignal.LOSS_TRANSIENT
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> AudioFocusSignal.LOSS_TRANSIENT_CAN_DUCK
            AudioManager.AUDIOFOCUS_GAIN -> AudioFocusSignal.GAIN
            else -> return@OnAudioFocusChangeListener
        }
        mainHandler.post {
            val wasPlaying = MediaPlaybackBridge.mediaInfo.value.isPlaying
            val decision = focusStateMachine.onFocusChange(signal, wasPlaying)
            hasAudioFocus = decision.hasFocus
            SafeUtils.safeRun("MediaService") {
                when (decision.action) {
                    AudioFocusActionType.PAUSE -> MediaPlaybackBridge.onPauseCommand?.invoke()
                    AudioFocusActionType.RESUME -> {
                        MediaPlaybackBridge.onUnduckCommand?.invoke()
                        MediaPlaybackBridge.onPlayCommand?.invoke()
                    }
                    AudioFocusActionType.DUCK -> MediaPlaybackBridge.onDuckCommand?.invoke(decision.volumeFactor)
                    AudioFocusActionType.UNDUCK -> MediaPlaybackBridge.onUnduckCommand?.invoke()
                    AudioFocusActionType.NONE -> Unit
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isStopping = false
        MediaPlaybackBridge.isServiceRunning = true
        createNotificationChannel()
        // Call startForeground immediately as the first work in onCreate before any MediaSession,
        // AudioManager, receiver, network callback, or player setup to avoid Android 12+ timeouts.
        promoteToForeground(MediaPlaybackBridge.mediaInfo.value, null)
        audioManager = getSystemService(AudioManager::class.java)
        connectivityManager = getSystemService(ConnectivityManager::class.java)
        AudioOutputController.ensureInitialized(this)
        SafeUtils.safeRun("MediaService") {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "luma:media_playback")?.apply {
                setReferenceCounted(false)
            }
        }
        if (!noisyReceiverRegistered) {
            SafeUtils.safeRun("MediaService") {
                ContextCompat.registerReceiver(
                    this,
                    becomingNoisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                noisyReceiverRegistered = true
            }
        }
        if (!screenReceiverRegistered) {
            SafeUtils.safeRun("MediaService") {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                }
                ContextCompat.registerReceiver(
                    this,
                    screenReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                screenReceiverRegistered = true
            }
        }
        if (!networkCallbackRegistered) {
            SafeUtils.safeRun("MediaService") {
                val cm = connectivityManager ?: return@safeRun
                val req = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(req, networkCallback)
                networkCallbackRegistered = true
            }
        }
        SafeUtils.safeRun("MediaService") {
            mediaSession = MediaSession(this, "LumaMediaSession").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        userExplicitlyPaused = false
                        MediaPlaybackBridge.userExplicitlyPaused = false
                        MediaPlaybackBridge.userExplicitlyStopped = false
                        requestAudioFocus()
                        syncWakeLock(MediaPlaybackBridge.mediaInfo.value.copy(isPlaying = true, isActive = true))
                        SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onPlayCommand?.invoke() }
                    }

                    override fun onPause() {
                        userExplicitlyPaused = true
                        MediaPlaybackBridge.userExplicitlyPaused = true
                        MediaPlaybackBridge.bgAdvanceEpoch++
                        releaseWakeLock()
                        SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onPauseCommand?.invoke() }
                    }

                    override fun onSkipToNext() {
                        userExplicitlyPaused = false
                        MediaPlaybackBridge.userExplicitlyPaused = false
                        MediaPlaybackBridge.userExplicitlyStopped = false
                        MediaPlaybackBridge.beginTrackTransition(7_000L)
                        SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onNextCommand?.invoke() }
                    }

                    override fun onSkipToPrevious() {
                        userExplicitlyPaused = false
                        MediaPlaybackBridge.userExplicitlyPaused = false
                        MediaPlaybackBridge.userExplicitlyStopped = false
                        MediaPlaybackBridge.beginTrackTransition(7_000L)
                        SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onPreviousCommand?.invoke() }
                    }

                    override fun onSeekTo(pos: Long) {
                        SafeUtils.safeRun("MediaService") {
                            MediaPlaybackBridge.onSeekToCommand?.invoke((pos.coerceAtLeast(0L)) / 1000.0)
                        }
                    }

                    override fun onStop() {
                        stopPlaybackAndService(invokeBridgeStop = true)
                    }

                    override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                        val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        }
                        if (event != null && event.action == KeyEvent.ACTION_DOWN) {
                            when (event.keyCode) {
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_HEADSETHOOK -> {
                                    if (MediaPlaybackBridge.mediaInfo.value.isPlaying) onPause() else onPlay()
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                    onPlay()
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                    onPause()
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                    onSkipToNext()
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                    onSkipToPrevious()
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_STOP -> {
                                    onStop()
                                    return true
                                }
                            }
                        }
                        return super.onMediaButtonEvent(mediaButtonIntent)
                    }
                })
                isActive = true
            }
        }
        // Upgrade the initial foreground notification with the MediaSession token when still active.
        if (!isStopping && !MediaPlaybackBridge.userExplicitlyStopped && mediaSession != null) {
            updateSessionAndNotification(MediaPlaybackBridge.mediaInfo.value)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Guarantee startForeground runs synchronously as the first work in onStartCommand
        // for every startForegroundService() delivery before any metadata, action, or stop work.
        var postedForegroundInThisStart = false
        val initialInfo = MediaPlaybackBridge.mediaInfo.value
        if (!isForeground || MediaPlaybackBridge.pendingForegroundStart) {
            promoteToForeground(initialInfo, mediaSession)
            postedForegroundInThisStart = true
        }
        // Restore lightweight playback metadata after an OS START_STICKY restart so we keep the
        // notification alive instead of self-stopping with blank in-memory state.
        if (intent == null &&
            !MediaPlaybackBridge.mediaInfo.value.isActive &&
            MediaPlaybackBridge.backgroundPlayEnabled &&
            !MediaPlaybackBridge.userExplicitlyStopped
        ) {
            loadCheckpoint(this)?.let { restored ->
                MediaPlaybackBridge.updateMedia(restored)
            }
        }
        if (postedForegroundInThisStart) {
            updateMediaSessionState(MediaPlaybackBridge.mediaInfo.value, mediaSession)
        }

        when (intent?.action) {
            ACTION_PLAY -> {
                userExplicitlyPaused = false
                MediaPlaybackBridge.userExplicitlyPaused = false
                MediaPlaybackBridge.userExplicitlyStopped = false
                requestAudioFocus()
                SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onPlayCommand?.invoke() }
            }
            ACTION_PAUSE -> {
                userExplicitlyPaused = true
                MediaPlaybackBridge.userExplicitlyPaused = true
                MediaPlaybackBridge.bgAdvanceEpoch++
                releaseWakeLock()
                SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onPauseCommand?.invoke() }
            }
            ACTION_PREV -> {
                userExplicitlyPaused = false
                MediaPlaybackBridge.userExplicitlyPaused = false
                MediaPlaybackBridge.userExplicitlyStopped = false
                MediaPlaybackBridge.beginTrackTransition(7_000L)
                SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onPreviousCommand?.invoke() }
            }
            ACTION_NEXT -> {
                userExplicitlyPaused = false
                MediaPlaybackBridge.userExplicitlyPaused = false
                MediaPlaybackBridge.userExplicitlyStopped = false
                MediaPlaybackBridge.beginTrackTransition(7_000L)
                SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onNextCommand?.invoke() }
            }
            ACTION_STOP -> {
                stopPlaybackAndService(invokeBridgeStop = true)
                return START_NOT_STICKY
            }
        }

        val info = MediaPlaybackBridge.mediaInfo.value
        if (!BackgroundPlaybackPolicy.shouldKeepServiceAlive(
                backgroundPlayEnabled = MediaPlaybackBridge.backgroundPlayEnabled,
                isMediaActive = info.isActive,
                isTransitioningTrack = MediaPlaybackBridge.isTransitioningTrack,
                userExplicitlyStopped = MediaPlaybackBridge.userExplicitlyStopped
            )
        ) {
            stopPlaybackAndService(invokeBridgeStop = false)
            return START_NOT_STICKY
        }

        if (MediaPlaybackBridge.shouldWriteCheckpoint(info)) {
            saveCheckpoint(this, info)
        }

        if (info.isPlaying) {
            userExplicitlyPaused = false
            AudioOutputController.resetRecoveryForPlayback()
            requestAudioFocus()
        }
        syncWakeLock(info)
        if (!postedForegroundInThisStart || info != initialInfo) {
            updateSessionAndNotification(info)
        }

        val sticky = BackgroundPlaybackPolicy.resolveStartStickyMode(
            backgroundPlayEnabled = MediaPlaybackBridge.backgroundPlayEnabled,
            isMediaActive = info.isActive,
            isTransitioningTrack = MediaPlaybackBridge.isTransitioningTrack,
            userExplicitlyStopped = MediaPlaybackBridge.userExplicitlyStopped
        )
        return if (sticky) START_STICKY else START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val info = MediaPlaybackBridge.mediaInfo.value
        val keepAlive = BackgroundPlaybackPolicy.shouldKeepNotificationOnTaskRemoved(
            backgroundPlayEnabled = MediaPlaybackBridge.backgroundPlayEnabled,
            isMediaActive = info.isActive,
            isPlaying = info.isPlaying,
            userExplicitlyStopped = MediaPlaybackBridge.userExplicitlyStopped,
            isTransitioningTrack = MediaPlaybackBridge.isTransitioningTrack
        )
        if (keepAlive) {
            saveCheckpoint(this, info)
            syncWakeLock(info.copy(isPlaying = info.isPlaying || MediaPlaybackBridge.isTransitioningTrack))
            updateSessionAndNotification(info)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun stopPlaybackAndService(invokeBridgeStop: Boolean) {
        if (isStopping) return
        isStopping = true
        if (!isForeground || MediaPlaybackBridge.pendingForegroundStart) {
            promoteToForeground(MediaPlaybackBridge.mediaInfo.value, mediaSession)
        }
        MediaPlaybackBridge.userExplicitlyStopped = true
        MediaPlaybackBridge.pendingForegroundStart = false
        MediaPlaybackBridge.isServiceRunning = false
        MediaPlaybackBridge.clearTrackTransition()
        MediaPlaybackBridge.resetDispatchCache()
        clearCheckpoint(this)
        userExplicitlyPaused = true
        needsResumeAfterNetwork = false
        releaseWakeLock()
        abandonAudioFocus()
        if (invokeBridgeStop) {
            SafeUtils.safeRun("MediaService") { MediaPlaybackBridge.onStopCommand?.invoke() }
        }
        isForeground = false
        SafeUtils.safeRun("MediaService") { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun syncWakeLock(info: ActiveMediaInfo) {
        val shouldHold = BackgroundPlaybackPolicy.shouldAcquireWakeLock(
            backgroundPlayEnabled = MediaPlaybackBridge.backgroundPlayEnabled,
            isMediaActive = info.isActive,
            isPlaying = info.isPlaying,
            userExplicitlyStopped = MediaPlaybackBridge.userExplicitlyStopped,
            isTransitioningTrack = MediaPlaybackBridge.isTransitioningTrack
        )
        if (shouldHold) {
            SafeUtils.safeRun("MediaService") {
                wakeLock?.acquire(BackgroundPlaybackPolicy.WAKE_LOCK_TIMEOUT_MS)
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        SafeUtils.safeRun("MediaService") {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun updateSessionAndNotification(info: ActiveMediaInfo) {
        val session = mediaSession
        updateMediaSessionState(info, session)
        promoteToForeground(info, session)
    }

    private fun updateMediaSessionState(info: ActiveMediaInfo, session: MediaSession?) {
        if (session == null) return
        SafeUtils.safeRun("MediaService") {
            val stateCode = if (info.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_STOP
            if (info.canSeek) {
                actions = actions or PlaybackState.ACTION_SEEK_TO
            }
            val speed = if (info.isPlaying) info.playbackRate.coerceIn(0.25f, 3.0f) else 0f
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, info.positionMs, speed)
                    .build()
            )
            val safeTitle = LumaBrandPolicy.resolveMediaNotificationTitle(info.title)
            val safeArtist = LumaBrandPolicy.resolveMediaNotificationSubtitle(info.artist, LumaBrandPolicy.APP_FULL_NAME)
            val safeArtwork = info.artwork?.takeIf { !it.isRecycled }
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, safeTitle)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, safeArtist)
                    .apply {
                        if (info.durationMs > 0L) {
                            putLong(MediaMetadata.METADATA_KEY_DURATION, info.durationMs)
                        }
                        if (safeArtwork != null) {
                            putBitmap(MediaMetadata.METADATA_KEY_ART, safeArtwork)
                        }
                    }
                    .build()
            )
        }
    }

    private fun promoteToForeground(info: ActiveMediaInfo, session: MediaSession?) {
        SafeUtils.safeRun("MediaService") {
            createNotificationChannel()
        }
        val notification = try {
            buildNotification(info, session)
        } catch (_: Throwable) {
            buildMinimalNotification(info)
        }
        val started = SafeUtils.safeCall("MediaService", false) {
            callStartForegroundCompat(notification)
            true
        }
        if (!started) {
            val fallbackNotification = buildMinimalNotification(info)
            val fallbackStarted = SafeUtils.safeCall("MediaService", false) {
                callStartForegroundCompat(fallbackNotification)
                true
            }
            if (fallbackStarted) {
                isForeground = true
                MediaPlaybackBridge.pendingForegroundStart = false
            } else {
                val untypedStarted = SafeUtils.safeCall("MediaService", false) {
                    startForeground(NOTIFICATION_ID, fallbackNotification)
                    true
                }
                if (untypedStarted) {
                    isForeground = true
                    MediaPlaybackBridge.pendingForegroundStart = false
                }
            }
        } else {
            isForeground = true
            MediaPlaybackBridge.pendingForegroundStart = false
        }
    }

    private fun callStartForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildMinimalNotification(info: ActiveMediaInfo): Notification {
        val safeTitle = LumaBrandPolicy.resolveMediaNotificationTitle(info.title)
        val safeArtist = LumaBrandPolicy.resolveMediaNotificationSubtitle(info.artist, LumaBrandPolicy.APP_FULL_NAME)
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(safeTitle)
            .setContentText(safeArtist)
            .setSmallIcon(R.drawable.ic_stat_luma)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(info.isPlaying)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun buildNotification(info: ActiveMediaInfo, session: MediaSession?): Notification {
        val launchIntent = if (info.isStandaloneOwner && info.ownerAppId.isNotBlank()) {
            Intent(this, com.example.webapp.WebAppActivity::class.java).apply {
                action = com.example.webapp.WebAppActivity.ACTION_LAUNCH_WEB_APP
                putExtra(com.example.webapp.WebAppActivity.EXTRA_WEB_APP_ID, info.ownerAppId)
                if (info.ownerStartUrl.isNotBlank()) {
                    putExtra(com.example.webapp.WebAppActivity.EXTRA_START_URL, info.ownerStartUrl)
                }
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val playPauseAction = if (info.isPlaying) {
            val pausePi = PendingIntent.getService(
                this,
                1,
                Intent(this, MediaPlaybackService::class.java).setAction(ACTION_PAUSE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            Notification.Action.Builder(android.R.drawable.ic_media_pause, "Pause", pausePi).build()
        } else {
            val playPi = PendingIntent.getService(
                this,
                2,
                Intent(this, MediaPlaybackService::class.java).setAction(ACTION_PLAY),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            Notification.Action.Builder(android.R.drawable.ic_media_play, "Play", playPi).build()
        }

        val nextPi = PendingIntent.getService(
            this,
            4,
            Intent(this, MediaPlaybackService::class.java).setAction(ACTION_NEXT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            "Next",
            nextPi
        ).build()

        val stopPi = PendingIntent.getService(
            this,
            3,
            Intent(this, MediaPlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            stopPi
        ).build()

        val safeTitle = LumaBrandPolicy.resolveMediaNotificationTitle(info.title)
        val safeArtist = LumaBrandPolicy.resolveMediaNotificationSubtitle(info.artist, LumaBrandPolicy.APP_FULL_NAME)
        val safeArtwork = info.artwork?.takeIf { !it.isRecycled }
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSubText(LumaBrandPolicy.APP_BRAND_NAME)
            .setContentTitle(safeTitle)
            .setContentText(safeArtist)
            .setSmallIcon(R.drawable.ic_stat_luma)
            .setLargeIcon(safeArtwork)
            .setContentIntent(openIntent)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(info.isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
        if (session != null) {
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        return builder.build()
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        SafeUtils.safeRun("MediaService") {
            val am = audioManager ?: return@safeRun
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            val res = am.requestAudioFocus(req)
            when (res) {
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                    hasAudioFocus = true
                    focusStateMachine.onFocusRequested(true)
                }
                AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                    hasAudioFocus = false
                    focusStateMachine.onFocusDelayed(shouldResumeWhenGranted = !userExplicitlyPaused)
                }
                else -> {
                    hasAudioFocus = false
                    focusStateMachine.onFocusRequested(false)
                }
            }
        }
    }

    private fun abandonAudioFocus() {
        SafeUtils.safeRun("MediaService") {
            val am = audioManager ?: return@safeRun
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
            hasAudioFocus = false
            focusStateMachine.onFocusAbandoned()
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Media Playback",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Controls for background audio and video playback"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        MediaPlaybackBridge.pendingForegroundStart = false
        MediaPlaybackBridge.isServiceRunning = false
        MediaPlaybackBridge.resetDispatchCache()
        isForeground = false
        isStopping = false
        releaseWakeLock()
        mainHandler.removeCallbacksAndMessages(null)
        if (networkCallbackRegistered) {
            SafeUtils.safeRun("MediaService") {
                connectivityManager?.unregisterNetworkCallback(networkCallback)
            }
            networkCallbackRegistered = false
        }
        if (noisyReceiverRegistered) {
            SafeUtils.safeRun("MediaService") {
                unregisterReceiver(becomingNoisyReceiver)
            }
            noisyReceiverRegistered = false
        }
        if (screenReceiverRegistered) {
            SafeUtils.safeRun("MediaService") {
                unregisterReceiver(screenReceiver)
            }
            screenReceiverRegistered = false
        }
        abandonAudioFocus()
        SafeUtils.safeRun("MediaService") {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
