package com.example.watchmovie.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import java.io.File
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.TsExtractor
import com.example.watchmovie.data.LumaOfflineDataSource
import com.example.watchmovie.data.OfflineSeekIndexBuilder
import com.example.watchmovie.data.WatchMoviePrefsState
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchPlaybackRequest
import com.example.watchmovie.model.WatchPlayerTrackOption
import com.example.watchmovie.model.WatchSkipSegment
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.model.WatchSubtitleSource
import com.example.watchmovie.source.SafeUrlValidator
import com.example.watchmovie.source.StreamLinkResolver
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WatchPlayerUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val selectedQualityHeight: Int = 0,
    val selectedQualityKey: String = "",
    val isHdrActive: Boolean = false,
    val activeVideoLabel: String = "",
    val videoQualities: List<WatchPlayerTrackOption> = emptyList(),
    val audioTracks: List<WatchPlayerTrackOption> = emptyList(),
    val subtitleTracks: List<WatchPlayerTrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = false,
    val activeAudioLanguage: String = "",
    val activeSubtitleLanguage: String = "",
    val activeSkipSegment: WatchSkipSegment? = null,
    val recoveryAttempt: Int = 0,
    val isRecovering: Boolean = false,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
class WatchPlayerController(
    context: Context,
    private val prefsProvider: () -> WatchMoviePrefsState,
    private val onProgressTick: (request: WatchPlaybackRequest, positionMs: Long, durationMs: Long, audioLang: String, subLang: String) -> Unit,
    private val onPlaybackCompleted: (request: WatchPlaybackRequest) -> Unit
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val trackSelector = DefaultTrackSelector(appContext)
    private val httpFactory: DefaultHttpDataSource.Factory
    val exoPlayer: ExoPlayer

    private val _uiState = MutableStateFlow(WatchPlayerUiState())
    val uiState: StateFlow<WatchPlayerUiState> = _uiState.asStateFlow()

    private var currentRequest: WatchPlaybackRequest? = null
    private var candidateStreams: List<WatchStreamSource> = emptyList()
    private var activeCandidateIndex: Int = 0
    private var progressJob: Job? = null
    private var recoveryJob: Job? = null
    private var localIndexJob: Job? = null
    private val offlineRootDir = File(appContext.filesDir, WatchOfflinePolicy.OFFLINE_DIR_NAME)
    private var lastSavedAtMs: Long = 0L

    init {
        val prefs = prefsProvider()
        val params = trackSelector.buildUponParameters()
            .setPreferredAudioLanguages(prefs.preferredAudioLanguage, "bn", "en")
            .setPreferredTextLanguages(prefs.preferredSubtitleLanguage, "bn", "en")
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setExceedAudioConstraintsIfNecessary(true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !prefs.subtitlesEnabledByDefault)
            .apply {
                if (prefs.preferredQualityHeight > 0) {
                    setMaxVideoSize(Int.MAX_VALUE, prefs.preferredQualityHeight)
                    setViewportSize(Int.MAX_VALUE, Int.MAX_VALUE, false)
                    setMaxVideoBitrate(Int.MAX_VALUE)
                    setExceedVideoConstraintsIfNecessary(true)
                } else {
                    applyOriginalQualityConstraints(this)
                }
            }
            .build()
        trackSelector.parameters = params

        httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setUserAgent(StreamLinkResolver.USER_AGENT)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 2_500, 5_000)
            .build()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val offlineFactory = LumaOfflineDataSource.Factory(offlineRootDir)
        val httpDefaultFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val dataSourceFactory = androidx.media3.datasource.DataSource.Factory {
            object : androidx.media3.datasource.DataSource {
                private var active: androidx.media3.datasource.DataSource? = null
                override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {}
                override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                    val chosen = if (dataSpec.uri.scheme == "file" || dataSpec.uri.scheme == "lumaoff") {
                        offlineFactory.createDataSource()
                    } else {
                        httpDefaultFactory.createDataSource()
                    }
                    active = chosen
                    return chosen.open(dataSpec)
                }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
                override fun getUri(): Uri? = active?.uri
                override fun close() {
                    active?.close()
                    active = null
                }
            }
        }

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setTsExtractorTimestampSearchBytes(TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES * 3)
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)

        val renderersFactory = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(true)

        exoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val ended = playbackState == Player.STATE_ENDED
                if (playbackState == Player.STATE_READY) {
                    recoveryJob?.cancel()
                    _uiState.value = _uiState.value.copy(
                        isBuffering = false,
                        isEnded = false,
                        isRecovering = false,
                        recoveryAttempt = 0,
                        errorMessage = null,
                        durationMs = effectiveDurationMs()
                    )
                    refreshTrackLists(exoPlayer.currentTracks)
                } else {
                    _uiState.value = _uiState.value.copy(
                        isBuffering = buffering,
                        isEnded = ended,
                        durationMs = effectiveDurationMs()
                    )
                }
                if (ended) {
                    saveProgressNow()
                    currentRequest?.let(onPlaybackCompleted)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
                if (!isPlaying) saveProgressNow()
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshTrackLists(tracks)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _uiState.value = _uiState.value.copy(
                    videoWidth = videoSize.width,
                    videoHeight = videoSize.height
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                handlePlaybackError(error)
            }
        })

        startTicker()
    }

    fun load(request: WatchPlaybackRequest, autoPlay: Boolean = true) {
        val isLocal = request.stream.kind == StreamKind.LOCAL_FILE || request.isOfflineLocal
        val localFile: File? = if (isLocal) {
            val rawPath = Uri.parse(request.stream.url).path ?: request.stream.url.removePrefix("file://").removePrefix("lumaoff://")
            val candidate = WatchOfflinePolicy.resolveExistingOfflineFile(rawPath, offlineRootDir)
                ?: File(rawPath).takeIf { it.exists() && it.isFile && com.example.watchmovie.data.LumaOfflineVault.isPlayableVaultFile(it) }
            if (candidate == null) {
                _uiState.value = _uiState.value.copy(
                    isBuffering = false,
                    errorMessage = "Offline video file is missing. Re-download it from My List."
                )
                return
            }
            candidate
        } else {
            if (!SafeUrlValidator.isSafeHttpsUrl(request.stream.url)) {
                _uiState.value = _uiState.value.copy(
                    isBuffering = false,
                    errorMessage = "Stream URL must use HTTPS."
                )
                return
            }
            null
        }
        saveProgressNow()
        recoveryJob?.cancel()
        localIndexJob?.cancel()
        currentRequest = request

        val prefs = prefsProvider()
        val updatedParams = trackSelector.buildUponParameters()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setExceedAudioConstraintsIfNecessary(true)
            .setPreferredAudioLanguages(prefs.preferredAudioLanguage, "bn", "en")
            .setPreferredTextLanguages(prefs.preferredSubtitleLanguage, "bn", "en")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !prefs.subtitlesEnabledByDefault)
            .apply {
                if (prefs.preferredQualityHeight > 0) {
                    setMaxVideoSize(Int.MAX_VALUE, prefs.preferredQualityHeight)
                    setViewportSize(Int.MAX_VALUE, Int.MAX_VALUE, false)
                    setMaxVideoBitrate(Int.MAX_VALUE)
                    setExceedVideoConstraintsIfNecessary(true)
                } else {
                    applyOriginalQualityConstraints(this)
                }
            }
            .build()
        trackSelector.parameters = updatedParams

        val candidates = if (isLocal) {
            listOf(request.stream)
        } else {
            (listOf(request.stream) + request.fallbackStreams + request.episode?.streams.orEmpty())
                .filter { it.kind == StreamKind.DIRECT_PLAYABLE && SafeUrlValidator.isSafeHttpsUrl(it.url) }
                .distinctBy { it.url }
                .ifEmpty { listOf(request.stream) }
        }
        candidateStreams = candidates
        activeCandidateIndex = 0
        val activeStream = candidateStreams[activeCandidateIndex]

        val startPos = request.startPositionMs.coerceAtLeast(0L)
        exoPlayer.setPlaybackSpeed(prefs.rememberedPlaybackSpeed)
        _uiState.value = WatchPlayerUiState(
            isBuffering = true,
            positionMs = startPos,
            durationMs = effectiveDurationMs(),
            playbackSpeed = prefs.rememberedPlaybackSpeed,
            selectedQualityHeight = prefs.preferredQualityHeight,
            subtitlesDisabled = !prefs.subtitlesEnabledByDefault
        )

        if (isLocal && localFile != null) {
            httpFactory.setDefaultRequestProperties(emptyMap())
            val existingPlaylist = OfflineSeekIndexBuilder.playlistFileFor(localFile)
            if (existingPlaylist.exists() && existingPlaylist.length() > 32L) {
                val indexedStream = activeStream.copy(
                    url = existingPlaylist.toURI().toString(),
                    formatHint = "HLS"
                )
                candidateStreams = listOf(indexedStream)
                prepareMediaItem(indexedStream, request.subtitles, isOfflineLocal = true, startPos = startPos, autoPlay = autoPlay)
            } else {
                localIndexJob = scope.launch {
                    val generatedPlaylist = withContext(Dispatchers.IO) {
                        OfflineSeekIndexBuilder.ensureSeekIndexForExistingFile(
                            videoFile = localFile,
                            formatHint = activeStream.formatHint,
                            offlineRootDir = offlineRootDir,
                            fallbackDurationMs = request.fallbackDurationMs
                        )
                    }
                    if (currentRequest !== request) return@launch
                    val finalStream = if (generatedPlaylist != null && generatedPlaylist.exists() && generatedPlaylist.length() > 32L) {
                        activeStream.copy(
                            url = generatedPlaylist.toURI().toString(),
                            formatHint = "HLS"
                        )
                    } else {
                        activeStream
                    }
                    candidateStreams = listOf(finalStream)
                    prepareMediaItem(finalStream, request.subtitles, isOfflineLocal = true, startPos = startPos, autoPlay = autoPlay)
                }
            }
            return
        }

        applyStreamHeaders(activeStream.headers)
        prepareMediaItem(activeStream, request.subtitles, isOfflineLocal = false, startPos = startPos, autoPlay = autoPlay)
    }

    private fun prepareMediaItem(
        stream: WatchStreamSource,
        subtitles: List<WatchSubtitleSource>,
        isOfflineLocal: Boolean,
        startPos: Long,
        autoPlay: Boolean
    ) {
        val mediaItem = buildMediaItem(stream, subtitles, isOfflineLocal = isOfflineLocal)
        exoPlayer.setMediaItem(mediaItem, startPos)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = autoPlay
    }

    fun togglePlayPause() {
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
            exoPlayer.playWhenReady = true
            return
        }
        exoPlayer.playWhenReady = !exoPlayer.playWhenReady
    }

    fun seekTo(positionMs: Long) {
        val dur = effectiveDurationMs()
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(clamped)
        _uiState.value = _uiState.value.copy(
            positionMs = clamped,
            activeSkipSegment = findActiveSkipSegment(clamped)
        )
    }

    fun seekBy(deltaMs: Long) {
        seekTo(exoPlayer.currentPosition + deltaMs)
    }

    fun skipActiveSegment() {
        val seg = _uiState.value.activeSkipSegment ?: return
        seekTo(seg.endMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        exoPlayer.setPlaybackSpeed(clamped)
        _uiState.value = _uiState.value.copy(playbackSpeed = clamped)
    }

    fun selectVideoQuality(heightPx: Int) {
        val builder = trackSelector.buildUponParameters()
        if (heightPx <= 0) {
            applyOriginalQualityConstraints(builder)
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            builder.setMaxVideoSize(Int.MAX_VALUE, heightPx)
            builder.setViewportSize(Int.MAX_VALUE, Int.MAX_VALUE, false)
            builder.setMaxVideoBitrate(Int.MAX_VALUE)
            builder.setExceedVideoConstraintsIfNecessary(true)
        }
        trackSelector.parameters = builder.build()
        _uiState.value = _uiState.value.copy(
            selectedQualityHeight = heightPx,
            selectedQualityKey = ""
        )
    }

    fun selectVideoQualityOption(option: WatchPlayerTrackOption?) {
        val builder = trackSelector.buildUponParameters()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (option == null) {
            applyOriginalQualityConstraints(builder)
            trackSelector.parameters = builder.build()
            _uiState.value = _uiState.value.copy(
                selectedQualityHeight = 0,
                selectedQualityKey = ""
            )
            return
        }
        val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex)
        if (group != null) {
            applyOriginalQualityConstraints(builder)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            trackSelector.parameters = builder.build()
        } else {
            selectVideoQuality(option.heightPx)
            return
        }
        _uiState.value = _uiState.value.copy(
            selectedQualityHeight = option.heightPx,
            selectedQualityKey = option.optionKey.ifBlank { "${option.heightPx}_${option.dynamicRangeLabel}" },
            isHdrActive = option.isHdr,
            activeVideoLabel = option.label,
            videoQualities = _uiState.value.videoQualities.map { track ->
                track.copy(isSelected = track.optionKey == option.optionKey && track.groupIndex == option.groupIndex && track.trackIndex == option.trackIndex)
            }
        )
    }

    private fun applyOriginalQualityConstraints(builder: DefaultTrackSelector.Parameters.Builder) {
        builder.clearVideoSizeConstraints()
            .clearViewportSizeConstraints()
            .setViewportSize(Int.MAX_VALUE, Int.MAX_VALUE, false)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .setExceedVideoConstraintsIfNecessary(true)
            .setExceedRendererCapabilitiesIfNecessary(false)
    }

    fun selectAudioTrack(option: WatchPlayerTrackOption) {
        val groups = exoPlayer.currentTracks.groups
        val group = groups.getOrNull(option.groupIndex) ?: return
        val override = TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex)
        val builder = trackSelector.buildUponParameters()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setExceedAudioConstraintsIfNecessary(true)
            .setOverrideForType(override)
        if (option.languageCode.isNotBlank()) {
            builder.setPreferredAudioLanguage(option.languageCode)
        }
        trackSelector.parameters = builder.build()
        val updatedAudio = _uiState.value.audioTracks.map { track ->
            track.copy(isSelected = track.groupIndex == option.groupIndex && track.trackIndex == option.trackIndex)
        }
        _uiState.value = _uiState.value.copy(
            audioTracks = updatedAudio,
            activeAudioLanguage = option.languageCode
        )
    }

    fun selectSubtitleTrack(option: WatchPlayerTrackOption?) {
        val builder = trackSelector.buildUponParameters()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            _uiState.value = _uiState.value.copy(
                subtitlesDisabled = true,
                activeSubtitleLanguage = "",
                subtitleTracks = _uiState.value.subtitleTracks.map { it.copy(isSelected = false) }
            )
        } else {
            val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex) ?: return
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            if (option.languageCode.isNotBlank()) {
                builder.setPreferredTextLanguage(option.languageCode)
            }
            val updatedSubs = _uiState.value.subtitleTracks.map { sub ->
                sub.copy(isSelected = sub.groupIndex == option.groupIndex && sub.trackIndex == option.trackIndex)
            }
            _uiState.value = _uiState.value.copy(
                subtitlesDisabled = false,
                activeSubtitleLanguage = option.languageCode,
                subtitleTracks = updatedSubs
            )
        }
        trackSelector.parameters = builder.build()
    }

    fun retryFromCurrentPosition() {
        val req = currentRequest ?: return
        val isLocal = req.stream.kind == StreamKind.LOCAL_FILE || req.isOfflineLocal
        val activeStream = candidateStreams.getOrNull(activeCandidateIndex) ?: req.stream
        if (!isLocal) {
            applyStreamHeaders(activeStream.headers)
        } else {
            httpFactory.setDefaultRequestProperties(emptyMap())
        }
        val resumePos = exoPlayer.currentPosition.coerceAtLeast(req.startPositionMs)
        _uiState.value = _uiState.value.copy(
            errorMessage = null,
            isRecovering = true,
            isBuffering = true,
            recoveryAttempt = 0
        )
        prepareMediaItem(activeStream, req.subtitles, isOfflineLocal = isLocal, startPos = resumePos, autoPlay = true)
    }

    private fun applyStreamHeaders(rawHeaders: Map<String, String>) {
        val safeHeaders = rawHeaders.filter { (key, value) ->
            val k = key.trim().lowercase()
            (k == "referer" || k == "origin") && SafeUrlValidator.isSafeHttpsUrl(value)
        }
        httpFactory.setDefaultRequestProperties(safeHeaders)
    }

    private fun effectiveDurationMs(): Long {
        val raw = exoPlayer.duration
        if (raw > 0L && raw != C.TIME_UNSET) return raw
        val req = currentRequest ?: return 0L
        return (req.fallbackDurationMs.takeIf { it > 0L } ?: req.episode?.durationMs ?: 0L).coerceAtLeast(0L)
    }

    fun saveProgressNow() {
        val req = currentRequest ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = effectiveDurationMs()
        if (pos <= 0L && dur <= 0L) return
        val state = _uiState.value
        onProgressTick(req, pos, dur, state.activeAudioLanguage, state.activeSubtitleLanguage)
        lastSavedAtMs = System.currentTimeMillis()
    }

    fun release() {
        saveProgressNow()
        progressJob?.cancel()
        recoveryJob?.cancel()
        localIndexJob?.cancel()
        exoPlayer.release()
        scope.cancel()
    }

    private fun startTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val buffered = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                val dur = effectiveDurationMs()
                val activeSkip = findActiveSkipSegment(pos)
                _uiState.value = _uiState.value.copy(
                    positionMs = pos,
                    bufferedPositionMs = buffered,
                    durationMs = dur,
                    activeSkipSegment = activeSkip
                )
                if (exoPlayer.isPlaying && System.currentTimeMillis() - lastSavedAtMs >= SAVE_INTERVAL_MS) {
                    saveProgressNow()
                }
                delay(500L)
            }
        }
    }

    private fun handlePlaybackError(error: PlaybackException) {
        if (currentRequest?.isOfflineLocal == true) {
            _uiState.value = _uiState.value.copy(
                isBuffering = false,
                isRecovering = false,
                errorMessage = "Could not play this offline video. It may be incomplete or corrupted. Try downloading it again."
            )
            return
        }
        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val hasNextFallback = activeCandidateIndex + 1 < candidateStreams.size
        val maxRetries = if (hasNextFallback) 1 else MAX_RECOVERY_ATTEMPTS
        val attempt = _uiState.value.recoveryAttempt + 1

        if (attempt <= maxRetries) {
            val backoffMs = attempt * 1_500L
            _uiState.value = _uiState.value.copy(
                isRecovering = true,
                isBuffering = true,
                recoveryAttempt = attempt,
                errorMessage = null
            )
            recoveryJob?.cancel()
            recoveryJob = scope.launch {
                delay(backoffMs)
                val req = currentRequest ?: return@launch
                val activeStream = candidateStreams.getOrNull(activeCandidateIndex) ?: req.stream
                applyStreamHeaders(activeStream.headers)
                exoPlayer.setMediaItem(buildMediaItem(activeStream, req.subtitles), resumePos)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }
        } else if (hasNextFallback) {
            // Switch automatically to the next direct stream candidate (for example MP4 fallback after HLS failure).
            activeCandidateIndex++
            val req = currentRequest ?: return
            val fallbackStream = candidateStreams[activeCandidateIndex]
            _uiState.value = _uiState.value.copy(
                isRecovering = true,
                isBuffering = true,
                recoveryAttempt = 0,
                errorMessage = null
            )
            recoveryJob?.cancel()
            recoveryJob = scope.launch {
                delay(300L)
                applyStreamHeaders(fallbackStream.headers)
                exoPlayer.setMediaItem(buildMediaItem(fallbackStream, req.subtitles), resumePos)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }
        } else {
            _uiState.value = _uiState.value.copy(
                isBuffering = false,
                isRecovering = false,
                errorMessage = error.localizedMessage ?: "Playback failed. Check stream availability or network."
            )
        }
    }

    private fun refreshTrackLists(tracks: Tracks) {
        val videoOpts = linkedMapOf<String, WatchPlayerTrackOption>()
        val audioOpts = mutableListOf<WatchPlayerTrackOption>()
        val subOpts = mutableListOf<WatchPlayerTrackOption>()
        var activeAudioLang = _uiState.value.activeAudioLanguage
        var activeSubLang = _uiState.value.activeSubtitleLanguage
        var activeHdr = false
        var activeVideoLabel = ""

        tracks.groups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                val supported = group.isTrackSupported(tIdx)
                if (!supported && group.type != C.TRACK_TYPE_AUDIO) continue
                val format = group.getTrackFormat(tIdx)
                val selected = group.isTrackSelected(tIdx)
                when (group.type) {
                    C.TRACK_TYPE_VIDEO -> {
                        if (format.height > 0) {
                            val drLabel = detectDynamicRangeLabel(format)
                            val isHdr = isHdrDynamicRange(drLabel)
                            val optionKey = "${format.height}_$drLabel"
                            val displayLabel = buildVideoTrackLabel(format.height, drLabel)
                            if (selected) {
                                activeHdr = isHdr
                                activeVideoLabel = displayLabel
                            }
                            val detailParts = buildList {
                                if (drLabel.isNotBlank()) add(drLabel)
                                if (format.frameRate > 45f) add("${format.frameRate.toInt()}fps")
                                if (format.bitrate > 0) {
                                    val mbps = format.bitrate / 1_000_000f
                                    if (mbps >= 1f) {
                                        add(String.format(Locale.US, "%.1f Mbps", mbps))
                                    } else {
                                        add("${format.bitrate / 1000} kbps")
                                    }
                                }
                            }
                            val existing = videoOpts[optionKey]
                            if (existing == null || selected || format.bitrate > existing.bitrateBps) {
                                videoOpts[optionKey] = WatchPlayerTrackOption(
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    label = displayLabel,
                                    detail = detailParts.joinToString(" \u00B7 "),
                                    heightPx = format.height,
                                    bitrateBps = format.bitrate.coerceAtLeast(0),
                                    isSelected = selected || (existing?.isSelected == true),
                                    isSupported = supported,
                                    isHdr = isHdr,
                                    dynamicRangeLabel = drLabel,
                                    optionKey = optionKey
                                )
                            }
                        }
                    }
                    C.TRACK_TYPE_AUDIO -> {
                        val code = WatchLanguageUtils.normalizeCode(format.language)
                        val langDisplay = WatchLanguageUtils.displayName(format.language).takeIf { it != "Unknown" }
                        val rawLabel = format.label?.takeIf { it.isNotBlank() }
                        val name = rawLabel ?: langDisplay ?: "Audio ${audioOpts.size + 1}"
                        val channelLabel = when (format.channelCount) {
                            1 -> "Mono"
                            2 -> "Stereo"
                            6 -> "5.1"
                            8 -> "7.1"
                            in 3..Int.MAX_VALUE -> "${format.channelCount}ch"
                            else -> ""
                        }
                        val bitrateLabel = if (format.bitrate > 0) "${format.bitrate / 1000} kbps" else ""
                        val detailParts = buildList {
                            if (rawLabel != null && langDisplay != null && !rawLabel.contains(langDisplay, ignoreCase = true)) {
                                add(langDisplay)
                            }
                            if (channelLabel.isNotBlank()) add(channelLabel)
                            if (bitrateLabel.isNotBlank()) add(bitrateLabel)
                            if (!supported) add("Limited support")
                        }
                        if (selected && code.isNotBlank()) activeAudioLang = code
                        audioOpts.add(
                            WatchPlayerTrackOption(
                                groupIndex = gIdx,
                                trackIndex = tIdx,
                                label = name,
                                languageCode = code,
                                detail = detailParts.joinToString(" \u00B7 "),
                                bitrateBps = format.bitrate.coerceAtLeast(0),
                                isSelected = selected,
                                isSupported = supported
                            )
                        )
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val code = WatchLanguageUtils.normalizeCode(format.language)
                        val name = format.label?.takeIf { it.isNotBlank() }
                            ?: WatchLanguageUtils.displayName(format.language).takeIf { it != "Unknown" }
                            ?: "Subtitle ${subOpts.size + 1}"
                        if (selected && code.isNotBlank()) activeSubLang = code
                        subOpts.add(
                            WatchPlayerTrackOption(
                                groupIndex = gIdx,
                                trackIndex = tIdx,
                                label = name,
                                languageCode = code,
                                isSelected = selected
                            )
                        )
                    }
                }
            }
        }

        val sortedVideo = videoOpts.values.sortedWith(
            compareByDescending<WatchPlayerTrackOption> { it.heightPx }
                .thenByDescending { it.isHdr }
                .thenByDescending { it.bitrateBps }
        )
        _uiState.value = _uiState.value.copy(
            videoQualities = sortedVideo,
            isHdrActive = activeHdr,
            activeVideoLabel = activeVideoLabel,
            audioTracks = audioOpts,
            subtitleTracks = subOpts,
            activeAudioLanguage = activeAudioLang,
            activeSubtitleLanguage = activeSubLang
        )
    }

    private fun findActiveSkipSegment(positionMs: Long): WatchSkipSegment? {
        val req = currentRequest ?: return null
        val segments = req.episode?.skipSegments?.ifEmpty { req.skipSegments } ?: req.skipSegments
        return segments.firstOrNull { it.isActiveAt(positionMs) }
    }

    private fun buildMediaItem(
        stream: WatchStreamSource,
        subtitles: List<WatchSubtitleSource>,
        isOfflineLocal: Boolean = false
    ): MediaItem {
        val offlineRoot = runCatching {
            File(appContext.filesDir, WatchOfflinePolicy.OFFLINE_DIR_NAME).canonicalFile.path + File.separator
        }.getOrDefault("")
        val subConfigs = subtitles.filter { sub ->
            if (isOfflineLocal && sub.url.startsWith("file:", ignoreCase = true)) {
                val path = Uri.parse(sub.url).path.orEmpty()
                val canonical = runCatching { File(path).canonicalFile.path }.getOrDefault("")
                offlineRoot.isNotEmpty() && canonical.startsWith(offlineRoot) && File(canonical).exists()
            } else {
                SafeUrlValidator.isSafeHttpsUrl(sub.url)
            }
        }.map { sub ->
            val mime = when {
                sub.mimeType.contains("subrip", true) || sub.url.endsWith(".srt", true) -> MimeTypes.APPLICATION_SUBRIP
                else -> MimeTypes.TEXT_VTT
            }
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(mime)
                .setLanguage(WatchLanguageUtils.normalizeCode(sub.language).ifBlank { "en" })
                .setLabel(sub.label)
                .build()
        }
        val builder = MediaItem.Builder()
            .setUri(Uri.parse(stream.url))
            .setSubtitleConfigurations(subConfigs)
        resolveMimeType(stream.url, stream.formatHint)?.let { mime ->
            builder.setMimeType(mime)
        }
        return builder.build()
    }

    companion object {
        const val SEEK_STEP_MS = 10_000L
        private const val SAVE_INTERVAL_MS = 3_000L
        private const val MAX_RECOVERY_ATTEMPTS = 3

        fun detectDynamicRangeLabel(format: Format): String {
            val codec = format.codecs.orEmpty().lowercase(Locale.US)
            val mime = format.sampleMimeType.orEmpty().lowercase(Locale.US)
            val transfer = format.colorInfo?.colorTransfer ?: Format.NO_VALUE
            return detectDynamicRangeLabelFromValues(
                colorTransfer = transfer,
                codecs = codec,
                mimeType = mime
            )
        }

        fun detectDynamicRangeLabelFromValues(
            colorTransfer: Int,
            codecs: String,
            mimeType: String = ""
        ): String {
            val c = codecs.lowercase(Locale.US)
            val m = mimeType.lowercase(Locale.US)
            if (c.startsWith("dvhe") || c.startsWith("dvh1") || c.startsWith("dav1") ||
                m.contains("dolby-vision")
            ) {
                return "Dolby Vision"
            }
            if (colorTransfer == C.COLOR_TRANSFER_ST2084) {
                return "HDR10"
            }
            if (colorTransfer == C.COLOR_TRANSFER_HLG) {
                return "HLG"
            }
            if (c.contains("hvc1.2.") || c.contains("hev1.2.") ||
                Regex("""av01\.\d+\.\d+m\.10""").containsMatchIn(c) ||
                c.contains("vp09.02.")
            ) {
                return "10-bit"
            }
            return ""
        }

        fun isHdrDynamicRange(label: String): Boolean =
            label == "Dolby Vision" || label == "HDR10+" || label == "HDR10" || label == "HLG"

        fun buildVideoTrackLabel(heightPx: Int, dynamicRangeLabel: String): String {
            val resLabel = when {
                heightPx >= 2160 -> "4K"
                heightPx >= 1440 -> "1440p"
                else -> "${heightPx}p"
            }
            return if (dynamicRangeLabel.isNotBlank()) "$resLabel $dynamicRangeLabel" else resLabel
        }

        fun resolveMimeType(streamUrl: String, formatHint: String = ""): String? {
            when (formatHint.trim().uppercase(Locale.US)) {
                "HLS", "M3U8" -> return MimeTypes.APPLICATION_M3U8
                "DASH", "MPD" -> return MimeTypes.APPLICATION_MPD
                "MP4", "FMP4", "M4S" -> return MimeTypes.APPLICATION_MP4
                "TS", "MPEGTS" -> return MimeTypes.VIDEO_MP2T
                "MKV" -> return MimeTypes.VIDEO_MATROSKA
                "WEBM" -> return MimeTypes.VIDEO_WEBM
            }
            val lower = streamUrl.lowercase(Locale.US)
            return when {
                lower.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
                lower.contains(".mpd") -> MimeTypes.APPLICATION_MPD
                lower.contains(".mp4") || lower.contains(".m4s") -> MimeTypes.APPLICATION_MP4
                lower.contains(".ts") -> MimeTypes.VIDEO_MP2T
                lower.contains(".mkv") -> MimeTypes.VIDEO_MATROSKA
                lower.contains(".webm") -> MimeTypes.VIDEO_WEBM
                else -> null
            }
        }
    }
}
