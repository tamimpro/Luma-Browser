package com.example.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.core.OfflineMediaPolicy
import com.example.core.OfflineSaveStatus
import com.example.core.OfflineSaveTaskState
import com.example.core.OfflineTrackItem
import com.example.core.SafeUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Single owner for real in-app offline audio saving, persistent library index,
 * and local ExoPlayer playback connected to MediaPlaybackBridge.
 */
object OfflineMediaRepository {
    private const val DIR_NAME = "offline_music"
    private const val INDEX_FILE_NAME = "index.json"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 20_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _savedTracks = MutableStateFlow<List<OfflineTrackItem>>(emptyList())
    val savedTracks: StateFlow<List<OfflineTrackItem>> = _savedTracks.asStateFlow()

    private val _activeSaveState = MutableStateFlow(OfflineSaveTaskState())
    val activeSaveState: StateFlow<OfflineSaveTaskState> = _activeSaveState.asStateFlow()

    private val _totalStorageBytes = MutableStateFlow(0L)
    val totalStorageBytes: StateFlow<Long> = _totalStorageBytes.asStateFlow()

    private val _playingOfflineTrackId = MutableStateFlow<String?>(null)
    val playingOfflineTrackId: StateFlow<String?> = _playingOfflineTrackId.asStateFlow()

    @Volatile
    private var initialized = false
    @Volatile
    private var activeDownloadJob: Job? = null
    @Volatile
    private var activeConnection: HttpURLConnection? = null
    @Volatile
    private var lastRequestArgs: LastSaveRequest? = null
    private var exoPlayer: ExoPlayer? = null
    private var progressJob: Job? = null

    private data class LastSaveRequest(
        val title: String,
        val artist: String,
        val pageUrl: String,
        val artworkUrl: String,
        val durationMs: Long,
        val directAudioUrl: String,
        val isDrm: Boolean
    )

    private fun storageDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun indexFile(context: Context): File = File(storageDir(context), INDEX_FILE_NAME)

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
            val appCtx = context.applicationContext
            scope.launch {
                loadIndexLocked(appCtx)
            }
        }
    }

    private fun loadIndexLocked(context: Context) {
        SafeUtils.safeRun("OfflineMediaRepository") {
            val file = indexFile(context)
            if (!file.exists()) {
                _savedTracks.value = emptyList()
                _totalStorageBytes.value = 0L
                return@safeRun
            }
            val raw = file.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val loaded = mutableListOf<OfflineTrackItem>()
            var totalBytes = 0L
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val localPath = obj.optString("localFilePath", "")
                val localFile = File(localPath)
                if (!localFile.exists() || localFile.length() <= 0L) continue
                val size = localFile.length()
                totalBytes += size
                loaded.add(
                    OfflineTrackItem(
                        id = obj.optString("id", ""),
                        title = obj.optString("title", "Saved track"),
                        artist = obj.optString("artist", ""),
                        sourcePageUrl = obj.optString("sourcePageUrl", ""),
                        artworkUrl = obj.optString("artworkUrl", ""),
                        localFilePath = localPath,
                        fileSizeBytes = size,
                        durationMs = obj.optLong("durationMs", -1L),
                        mimeType = obj.optString("mimeType", "audio/mpeg"),
                        savedAtMs = obj.optLong("savedAtMs", 0L)
                    )
                )
            }
            _savedTracks.value = loaded.sortedByDescending { it.savedAtMs }
            _totalStorageBytes.value = totalBytes
        }
    }

    private fun persistIndex(context: Context, items: List<OfflineTrackItem>) {
        SafeUtils.safeRun("OfflineMediaRepository") {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("artist", item.artist)
                        .put("sourcePageUrl", item.sourcePageUrl)
                        .put("artworkUrl", item.artworkUrl)
                        .put("localFilePath", item.localFilePath)
                        .put("fileSizeBytes", item.fileSizeBytes)
                        .put("durationMs", item.durationMs)
                        .put("mimeType", item.mimeType)
                        .put("savedAtMs", item.savedAtMs)
                )
            }
            indexFile(context).writeText(arr.toString(), Charsets.UTF_8)
            _totalStorageBytes.value = items.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
        }
    }

    fun requestSave(
        context: Context,
        title: String,
        artist: String,
        pageUrl: String,
        artworkUrl: String,
        durationMs: Long,
        directAudioUrl: String,
        isDrm: Boolean
    ) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val req = LastSaveRequest(title, artist, pageUrl, artworkUrl, durationMs, directAudioUrl, isDrm)
        lastRequestArgs = req
        val trackId = OfflineMediaPolicy.buildTrackKey(title, artist, pageUrl)

        val existing = _savedTracks.value.firstOrNull { it.id == trackId }
        if (existing != null && File(existing.localFilePath).exists()) {
            _activeSaveState.value = OfflineSaveTaskState(
                trackId = trackId,
                title = existing.title,
                artist = existing.artist,
                status = OfflineSaveStatus.SAVED,
                progressPercent = 100,
                bytesDownloaded = existing.fileSizeBytes,
                totalBytes = existing.fileSizeBytes
            )
            return
        }

        val validation = OfflineMediaPolicy.validateOfflineRequest(directAudioUrl, isDrm, title)
        if (!validation.allowed) {
            _activeSaveState.value = OfflineSaveTaskState(
                trackId = trackId,
                title = title.ifBlank { "Current track" },
                artist = artist,
                status = OfflineSaveStatus.FAILED,
                errorMessage = validation.reason
            )
            return
        }

        cancelActiveSave()
        _activeSaveState.value = OfflineSaveTaskState(
            trackId = trackId,
            title = title,
            artist = artist,
            status = OfflineSaveStatus.CHECKING
        )

        activeDownloadJob = scope.launch {
            var tempFile: File? = null
            try {
                val url = URL(directAudioUrl.trim())
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    setRequestProperty("Accept", "*/*")
                }
                activeConnection = conn
                conn.connect()

                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Server returned HTTP $code for this audio stream.")
                }

                val mime = conn.contentType?.substringBefore(';')?.trim().orEmpty().ifBlank { "audio/mpeg" }
                val totalBytes = conn.contentLengthLong
                val ext = OfflineMediaPolicy.inferExtensionFromMime(mime, directAudioUrl)
                val destFile = File(storageDir(appCtx), "$trackId.$ext")
                tempFile = File(storageDir(appCtx), "$trackId.$ext.part")
                if (tempFile.exists()) tempFile.delete()

                _activeSaveState.value = _activeSaveState.value.copy(
                    status = OfflineSaveStatus.SAVING,
                    totalBytes = totalBytes,
                    bytesDownloaded = 0L,
                    progressPercent = 0
                )

                var downloaded = 0L
                val buf = ByteArray(16 * 1024)
                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (isActive) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val pct = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                            } else {
                                0
                            }
                            _activeSaveState.value = _activeSaveState.value.copy(
                                status = OfflineSaveStatus.SAVING,
                                bytesDownloaded = downloaded,
                                totalBytes = totalBytes,
                                progressPercent = pct
                            )
                        }
                        output.flush()
                    }
                }
                conn.disconnect()
                activeConnection = null

                if (!isActive || downloaded <= 0L) {
                    tempFile.delete()
                    if (!isActive) return@launch
                    throw IllegalStateException("Downloaded audio file was empty.")
                }

                if (destFile.exists()) destFile.delete()
                if (!tempFile.renameTo(destFile)) {
                    tempFile.copyTo(destFile, overwrite = true)
                    tempFile.delete()
                }

                val savedItem = OfflineTrackItem(
                    id = trackId,
                    title = title,
                    artist = artist,
                    sourcePageUrl = pageUrl,
                    artworkUrl = artworkUrl,
                    localFilePath = destFile.absolutePath,
                    fileSizeBytes = destFile.length(),
                    durationMs = durationMs,
                    mimeType = mime,
                    savedAtMs = System.currentTimeMillis()
                )
                val updated = listOf(savedItem) + _savedTracks.value.filterNot { it.id == trackId }
                _savedTracks.value = updated
                persistIndex(appCtx, updated)
                _activeSaveState.value = OfflineSaveTaskState(
                    trackId = trackId,
                    title = title,
                    artist = artist,
                    status = OfflineSaveStatus.SAVED,
                    progressPercent = 100,
                    bytesDownloaded = savedItem.fileSizeBytes,
                    totalBytes = savedItem.fileSizeBytes
                )
            } catch (e: Exception) {
                tempFile?.delete()
                val cur = _activeSaveState.value
                if (cur.status == OfflineSaveStatus.CANCELLED) return@launch
                _activeSaveState.value = cur.copy(
                    status = OfflineSaveStatus.FAILED,
                    errorMessage = e.message?.take(180)?.ifBlank { null }
                        ?: "Could not save this audio stream offline."
                )
            } finally {
                activeConnection = null
            }
        }
    }

    fun retryLastSave(context: Context) {
        val req = lastRequestArgs ?: return
        requestSave(
            context = context,
            title = req.title,
            artist = req.artist,
            pageUrl = req.pageUrl,
            artworkUrl = req.artworkUrl,
            durationMs = req.durationMs,
            directAudioUrl = req.directAudioUrl,
            isDrm = req.isDrm
        )
    }

    fun cancelActiveSave() {
        SafeUtils.safeRun("OfflineMediaRepository") {
            activeDownloadJob?.cancel()
            activeDownloadJob = null
            activeConnection?.disconnect()
            activeConnection = null
            val cur = _activeSaveState.value
            if (cur.status == OfflineSaveStatus.SAVING || cur.status == OfflineSaveStatus.CHECKING) {
                _activeSaveState.value = cur.copy(status = OfflineSaveStatus.CANCELLED, errorMessage = "")
            }
        }
    }

    fun clearSaveStatus() {
        _activeSaveState.value = OfflineSaveTaskState()
    }

    fun deleteTrack(context: Context, trackId: String) {
        val appCtx = context.applicationContext
        if (_playingOfflineTrackId.value == trackId) {
            stopOfflinePlayback(appCtx)
        }
        val current = _savedTracks.value
        val target = current.firstOrNull { it.id == trackId } ?: return
        SafeUtils.safeRun("OfflineMediaRepository") {
            File(target.localFilePath).delete()
        }
        val updated = current.filterNot { it.id == trackId }
        _savedTracks.value = updated
        scope.launch {
            persistIndex(appCtx, updated)
        }
    }

    fun playOfflineTrack(context: Context, item: OfflineTrackItem) {
        val appCtx = context.applicationContext
        val file = File(item.localFilePath)
        if (!file.exists()) {
            deleteTrack(appCtx, item.id)
            _activeSaveState.value = OfflineSaveTaskState(
                trackId = item.id,
                title = item.title,
                artist = item.artist,
                status = OfflineSaveStatus.FAILED,
                errorMessage = "Saved file is missing on device and was removed from your library."
            )
            return
        }
        mainHandler.post {
            SafeUtils.safeRun("OfflineMediaRepository") {
                val player = exoPlayer ?: ExoPlayer.Builder(appCtx).build().also { created ->
                    exoPlayer = created
                    created.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            syncBridgeState(appCtx)
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) {
                                playAdjacentTrack(appCtx, delta = 1)
                            } else {
                                syncBridgeState(appCtx)
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            _activeSaveState.value = OfflineSaveTaskState(
                                trackId = _playingOfflineTrackId.value.orEmpty(),
                                title = item.title,
                                artist = item.artist,
                                status = OfflineSaveStatus.FAILED,
                                errorMessage = "Offline playback error: ${error.errorCodeName}"
                            )
                            stopOfflinePlayback(appCtx)
                        }
                    })
                }
                _playingOfflineTrackId.value = item.id
                bindOfflineBridgeCommands(appCtx)
                player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                player.prepare()
                player.play()
                syncBridgeState(appCtx)
                startProgressLoop(appCtx)
            }
        }
    }

    private fun playAdjacentTrack(context: Context, delta: Int) {
        val list = _savedTracks.value
        if (list.isEmpty()) {
            stopOfflinePlayback(context)
            return
        }
        val curId = _playingOfflineTrackId.value
        val curIdx = list.indexOfFirst { it.id == curId }.coerceAtLeast(0)
        val nextIdx = (curIdx + delta + list.size) % list.size
        playOfflineTrack(context, list[nextIdx])
    }

    private fun bindOfflineBridgeCommands(appCtx: Context) {
        MediaPlaybackBridge.onPlayCommand = {
            mainHandler.post {
                exoPlayer?.play()
                syncBridgeState(appCtx)
            }
        }
        MediaPlaybackBridge.onPauseCommand = {
            mainHandler.post {
                exoPlayer?.pause()
                syncBridgeState(appCtx)
            }
        }
        MediaPlaybackBridge.onNextCommand = {
            mainHandler.post { playAdjacentTrack(appCtx, delta = 1) }
        }
        MediaPlaybackBridge.onPreviousCommand = {
            mainHandler.post { playAdjacentTrack(appCtx, delta = -1) }
        }
        MediaPlaybackBridge.onSeekToCommand = { sec ->
            mainHandler.post {
                exoPlayer?.seekTo((sec.coerceAtLeast(0.0) * 1000.0).toLong())
                syncBridgeState(appCtx)
            }
        }
        MediaPlaybackBridge.onStopCommand = {
            mainHandler.post { stopOfflinePlayback(appCtx) }
        }
    }

    private fun syncBridgeState(appCtx: Context) {
        val trackId = _playingOfflineTrackId.value ?: return
        val item = _savedTracks.value.firstOrNull { it.id == trackId } ?: return
        val player = exoPlayer ?: return
        val durMs = player.duration.takeIf { it > 0L } ?: item.durationMs
        MediaPlaybackBridge.startOrUpdateService(
            appCtx,
            com.example.media.ActiveMediaInfo(
                tabId = "offline:$trackId",
                title = item.title,
                artist = if (item.artist.isNotBlank()) "${item.artist} (Offline)" else "Offline Library",
                isPlaying = player.isPlaying,
                isActive = true,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = durMs,
                canSeek = durMs > 0L,
                isOfflineLocalOwner = true,
                artworkUrl = item.artworkUrl
            )
        )
    }

    private fun startProgressLoop(appCtx: Context) {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive && _playingOfflineTrackId.value != null) {
                delay(1000L)
                mainHandler.post { syncBridgeState(appCtx) }
            }
        }
    }

    fun stopOfflinePlayback(context: Context) {
        progressJob?.cancel()
        progressJob = null
        _playingOfflineTrackId.value = null
        mainHandler.post {
            SafeUtils.safeRun("OfflineMediaRepository") {
                exoPlayer?.stop()
                exoPlayer?.clearMediaItems()
                exoPlayer?.release()
                exoPlayer = null
                if (MediaPlaybackBridge.mediaInfo.value.isOfflineLocalOwner) {
                    MediaPlaybackBridge.stopService(context.applicationContext)
                }
            }
        }
    }
}
