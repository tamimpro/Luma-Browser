package com.example.watchmovie.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.StatFs
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.model.WatchSubtitleSource
import com.example.watchmovie.source.SafeUrlValidator
import com.example.watchmovie.source.StreamLinkResolver
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class WatchMovieOfflineManager(
    context: Context,
    private val dao: WatchMovieDao,
    private val preferences: WatchMoviePreferences
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val offlineRootDir: File = File(appContext.filesDir, WatchOfflinePolicy.OFFLINE_DIR_NAME).apply { mkdirs() }
    private val thumbsDir: File = File(offlineRootDir, WatchOfflinePolicy.THUMBS_DIR_NAME).apply { mkdirs() }
    private val subsDir: File = File(offlineRootDir, WatchOfflinePolicy.SUBS_DIR_NAME).apply { mkdirs() }

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val networkAvailable = AtomicBoolean(true)
    private var networkCallbackRegistered = false

    private val _liveProgress = MutableStateFlow<Map<String, WatchOfflineLiveProgress>>(emptyMap())
    val liveProgress: StateFlow<Map<String, WatchOfflineLiveProgress>> = _liveProgress.asStateFlow()

    private val masterVaultKey: ByteArray = LumaOfflineVault.ensureNoMediaAndKey(offlineRootDir)

    private val connectivityManager: ConnectivityManager? =
        runCatching { appContext.getSystemService(ConnectivityManager::class.java) }.getOrNull()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (isNetworkConnected()) {
                networkAvailable.set(true)
                resumeWaitingForNetworkDownloads()
            }
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val usable = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (usable) {
                val wasOffline = !networkAvailable.getAndSet(true)
                if (wasOffline) {
                    resumeWaitingForNetworkDownloads()
                }
            }
        }

        override fun onLost(network: Network) {
            if (!isNetworkConnected()) {
                networkAvailable.set(false)
            }
        }
    }

    init {
        networkAvailable.set(isNetworkConnected())
        registerNetworkCallback()
        scope.launch {
            reconcileStaleDownloads()
        }
    }

    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun isNetworkConnected(): Boolean {
        val cm = connectivityManager ?: return true
        return runCatching {
            val active = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(active) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    fun onServiceHeartbeat() {
        pumpQueue()
    }

    private fun resumeWaitingForNetworkDownloads() {
        scope.launch {
            val all = runCatching { dao.listAllOfflineVideos() }.getOrDefault(emptyList())
            val waiting = all.filter { it.status == WatchOfflineStatus.WAITING_FOR_NETWORK }
            if (waiting.isEmpty()) return@launch
            val now = System.currentTimeMillis()
            for (item in waiting) {
                if (pauseFlags[item.offlineKey]?.get() == true || cancelFlags[item.offlineKey]?.get() == true) {
                    continue
                }
                dao.upsertOfflineVideo(
                    item.copy(
                        status = WatchOfflineStatus.QUEUED,
                        errorMessage = "",
                        updatedAt = now
                    )
                )
            }
            pumpQueue()
        }
    }

    private suspend fun parkWaitingForNetwork(offlineKey: String, downloadedBytes: Long? = null, downloadedSegments: Int? = null, totalSegments: Int? = null) {
        val cur = dao.findOfflineVideo(offlineKey) ?: return
        if (pauseFlags[offlineKey]?.get() == true || cancelFlags[offlineKey]?.get() == true) return
        val updated = cur.copy(
            status = WatchOfflineStatus.WAITING_FOR_NETWORK,
            errorMessage = "",
            downloadedBytes = downloadedBytes ?: cur.downloadedBytes,
            downloadedSegments = downloadedSegments ?: cur.downloadedSegments,
            totalSegments = totalSegments ?: cur.totalSegments,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertOfflineVideo(updated)
        clearLiveStats(offlineKey)
        WatchOfflineNotificationHelper.showWaitingForNetwork(
            context = appContext,
            offlineKey = offlineKey,
            title = updated.title,
            downloadedBytes = updated.downloadedBytes,
            totalBytes = updated.totalBytes
        )
    }

    private suspend fun reconcileStaleDownloads() {
        val all = runCatching { dao.listAllOfflineVideos() }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        val online = isNetworkConnected()
        networkAvailable.set(online)
        for (entry in all) {
            if (entry.status == WatchOfflineStatus.DOWNLOADING || entry.status == WatchOfflineStatus.QUEUED) {
                val targetStatus = if (online) WatchOfflineStatus.QUEUED else WatchOfflineStatus.WAITING_FOR_NETWORK
                dao.upsertOfflineVideo(
                    entry.copy(
                        status = targetStatus,
                        errorMessage = "",
                        updatedAt = now
                    )
                )
            } else if (entry.status == WatchOfflineStatus.COMPLETED) {
                val resolvedVideo = WatchOfflinePolicy.resolveExistingOfflineFile(entry.localFilePath, offlineRootDir)
                val resolvedThumb = WatchOfflinePolicy.resolveExistingThumbFile(entry.localThumbPath, thumbsDir)
                if (resolvedVideo == null) {
                    dao.upsertOfflineVideo(
                        entry.copy(
                            status = WatchOfflineStatus.FAILED,
                            errorMessage = "Offline file missing. Tap retry to download again.",
                            updatedAt = now
                        )
                    )
                } else {
                    val newVideoPath = resolvedVideo.absolutePath
                    val newThumbPath = resolvedThumb?.absolutePath ?: entry.localThumbPath
                    if (newVideoPath != entry.localFilePath || newThumbPath != entry.localThumbPath) {
                        dao.upsertOfflineVideo(
                            entry.copy(
                                localFilePath = newVideoPath,
                                localThumbPath = newThumbPath,
                                updatedAt = now
                            )
                        )
                    }
                }
            }
        }
        pumpQueue()
    }

    fun isPlayableLocalFile(entity: MovieOfflineVideoEntity): Boolean =
        entity.status == WatchOfflineStatus.COMPLETED &&
            WatchOfflinePolicy.resolveExistingOfflineFile(entity.localFilePath, offlineRootDir) != null

    fun computeStorageSummary(videos: List<MovieOfflineVideoEntity>): WatchOfflineStorageSummary {
        val usedBytes = videos.sumOf { entry ->
            when {
                entry.status == WatchOfflineStatus.COMPLETED && entry.fileSizeBytes > 0L -> entry.fileSizeBytes
                entry.downloadedBytes > 0L -> entry.downloadedBytes
                else -> 0L
            }
        }
        val availableBytes = runCatching {
            val stat = StatFs(offlineRootDir.absolutePath)
            stat.availableBlocksLong * stat.blockSizeLong
        }.getOrDefault(0L)
        return WatchOfflineStorageSummary(
            usedBytes = usedBytes,
            availableBytes = availableBytes,
            completedMovies = videos.count { it.status == WatchOfflineStatus.COMPLETED && it.mediaType != WatchMediaType.SERIES.id && it.episodeNumber <= 0 },
            completedEpisodes = videos.count { it.status == WatchOfflineStatus.COMPLETED && (it.mediaType == WatchMediaType.SERIES.id || it.episodeNumber > 0) },
            activeCount = videos.count { it.status == WatchOfflineStatus.DOWNLOADING || it.status == WatchOfflineStatus.QUEUED },
            waitingCount = videos.count { it.status == WatchOfflineStatus.WAITING_FOR_NETWORK },
            pausedCount = videos.count { it.status == WatchOfflineStatus.PAUSED },
            failedCount = videos.count { it.status == WatchOfflineStatus.FAILED }
        )
    }

    suspend fun enqueueMovie(
        item: WatchMediaItem,
        stream: WatchStreamSource,
        durationMs: Long = 0L,
        subtitles: List<WatchSubtitleSource> = emptyList()
    ): Result<String> {
        if (!SafeUrlValidator.isSafeHttpsUrl(stream.url)) {
            return Result.failure(IllegalArgumentException("Only secure HTTPS streams can be saved offline."))
        }
        val key = WatchOfflinePolicy.buildOfflineKey(item.id)
        val existing = dao.findOfflineVideo(key)
        if (existing != null && isPlayableLocalFile(existing)) {
            return Result.success(key)
        }
        val now = System.currentTimeMillis()
        val targetFile = File(offlineRootDir, "${WatchOfflinePolicy.buildSafeFileStem(key)}.${LumaOfflineVault.VAULT_EXTENSION}")
        val mergedHeaders = WatchOfflinePolicy.serializeHeaders(
            buildMap {
                putAll(stream.headers)
                if (!containsKey("Referer") && !containsKey("referer") && SafeUrlValidator.isSafeHttpsUrl(item.detailUrl)) {
                    put("Referer", item.detailUrl)
                }
            }
        )
        val entity = MovieOfflineVideoEntity(
            offlineKey = key,
            itemId = item.id,
            title = item.title,
            mediaType = item.mediaType.id,
            posterUrl = item.posterUrl,
            thumbnailUrl = item.backdropUrl.ifBlank { item.posterUrl },
            localThumbPath = existing?.localThumbPath.orEmpty(),
            detailUrl = item.detailUrl,
            sourceHost = item.sourceHost,
            language = item.language,
            year = item.year,
            quality = stream.qualityLabel.ifBlank { item.quality },
            rating = item.rating,
            ottPlatform = item.ottPlatform,
            remoteUrl = stream.url,
            formatHint = stream.formatHint,
            headersJson = mergedHeaders,
            localFilePath = targetFile.absolutePath,
            status = WatchOfflineStatus.QUEUED,
            errorMessage = "",
            durationMs = durationMs.coerceAtLeast(0L),
            addedAt = existing?.addedAt ?: now,
            updatedAt = now
        )
        dao.upsertOfflineVideo(entity)
        pauseFlags[key]?.set(false)
        cancelFlags[key]?.set(false)
        if (subtitles.isNotEmpty()) {
            scope.launch { saveOfflineSubtitles(key, targetFile.absolutePath, subtitles, stream.headers) }
        }
        pumpQueue()
        return Result.success(key)
    }

    suspend fun enqueueEpisode(
        item: WatchMediaItem,
        season: WatchSeason,
        episode: WatchEpisode,
        stream: WatchStreamSource,
        subtitles: List<WatchSubtitleSource> = episode.subtitles
    ): Result<String> {
        if (!SafeUrlValidator.isSafeHttpsUrl(stream.url)) {
            return Result.failure(IllegalArgumentException("Only secure HTTPS streams can be saved offline."))
        }
        val key = WatchOfflinePolicy.buildOfflineKey(item.id, episode.seasonNumber, episode.episodeNumber)
        val existing = dao.findOfflineVideo(key)
        if (existing != null && isPlayableLocalFile(existing)) {
            return Result.success(key)
        }
        val now = System.currentTimeMillis()
        val targetFile = File(offlineRootDir, "${WatchOfflinePolicy.buildSafeFileStem(key)}.${LumaOfflineVault.VAULT_EXTENSION}")
        val mergedHeaders = WatchOfflinePolicy.serializeHeaders(
            buildMap {
                putAll(stream.headers)
                val ref = episode.episodeUrl.ifBlank { item.detailUrl }
                if (!containsKey("Referer") && !containsKey("referer") && SafeUrlValidator.isSafeHttpsUrl(ref)) {
                    put("Referer", ref)
                }
            }
        )
        val entity = MovieOfflineVideoEntity(
            offlineKey = key,
            itemId = item.id,
            title = item.title,
            episodeTitle = episode.title.ifBlank { "${season.title} Episode ${episode.episodeNumber}" },
            seasonNumber = episode.seasonNumber,
            episodeNumber = episode.episodeNumber,
            mediaType = WatchMediaType.SERIES.id,
            posterUrl = item.posterUrl,
            thumbnailUrl = episode.thumbnailUrl.ifBlank { item.backdropUrl.ifBlank { item.posterUrl } },
            localThumbPath = existing?.localThumbPath.orEmpty(),
            detailUrl = item.detailUrl,
            sourceHost = item.sourceHost,
            language = item.language,
            year = item.year,
            quality = stream.qualityLabel.ifBlank { item.quality },
            rating = item.rating,
            ottPlatform = item.ottPlatform,
            remoteUrl = stream.url,
            formatHint = stream.formatHint,
            headersJson = mergedHeaders,
            localFilePath = targetFile.absolutePath,
            status = WatchOfflineStatus.QUEUED,
            errorMessage = "",
            durationMs = episode.durationMs.coerceAtLeast(0L),
            addedAt = existing?.addedAt ?: now,
            updatedAt = now
        )
        dao.upsertOfflineVideo(entity)
        pauseFlags[key]?.set(false)
        cancelFlags[key]?.set(false)
        if (subtitles.isNotEmpty()) {
            scope.launch { saveOfflineSubtitles(key, targetFile.absolutePath, subtitles, stream.headers) }
        }
        pumpQueue()
        return Result.success(key)
    }

    fun pause(offlineKey: String) {
        pauseFlags.computeIfAbsent(offlineKey) { AtomicBoolean(false) }.set(true)
        scope.launch {
            val cur = dao.findOfflineVideo(offlineKey) ?: return@launch
            if (cur.status == WatchOfflineStatus.DOWNLOADING ||
                cur.status == WatchOfflineStatus.QUEUED ||
                cur.status == WatchOfflineStatus.WAITING_FOR_NETWORK
            ) {
                dao.upsertOfflineVideo(
                    cur.copy(status = WatchOfflineStatus.PAUSED, errorMessage = "", updatedAt = System.currentTimeMillis())
                )
                clearLiveStats(offlineKey)
                WatchOfflineNotificationHelper.showPaused(appContext, offlineKey, cur.title, cur.downloadedBytes, cur.totalBytes)
            }
            activeJobs[offlineKey]?.cancel()
            activeJobs.remove(offlineKey)
            pumpQueue()
        }
    }

    fun pauseAll() {
        scope.launch {
            val all = dao.listAllOfflineVideos()
            val now = System.currentTimeMillis()
            for (item in all) {
                if (WatchOfflinePolicy.isActiveOrQueuedStatus(item.status)) {
                    pauseFlags.computeIfAbsent(item.offlineKey) { AtomicBoolean(false) }.set(true)
                    dao.upsertOfflineVideo(item.copy(status = WatchOfflineStatus.PAUSED, errorMessage = "", updatedAt = now))
                    activeJobs[item.offlineKey]?.cancel()
                    activeJobs.remove(item.offlineKey)
                    clearLiveStats(item.offlineKey)
                    WatchOfflineNotificationHelper.showPaused(appContext, item.offlineKey, item.title, item.downloadedBytes, item.totalBytes)
                }
            }
            WatchOfflineDownloadService.requestStop(appContext)
        }
    }

    fun resume(offlineKey: String) {
        pauseFlags.computeIfAbsent(offlineKey) { AtomicBoolean(false) }.set(false)
        cancelFlags.computeIfAbsent(offlineKey) { AtomicBoolean(false) }.set(false)
        scope.launch {
            val cur = dao.findOfflineVideo(offlineKey) ?: return@launch
            if (cur.status == WatchOfflineStatus.PAUSED ||
                cur.status == WatchOfflineStatus.FAILED ||
                cur.status == WatchOfflineStatus.WAITING_FOR_NETWORK
            ) {
                dao.upsertOfflineVideo(
                    cur.copy(
                        status = WatchOfflineStatus.QUEUED,
                        errorMessage = "",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                pumpQueue()
            }
        }
    }

    fun resumeAll() {
        scope.launch {
            val all = dao.listAllOfflineVideos()
            val now = System.currentTimeMillis()
            for (item in all) {
                if (item.status == WatchOfflineStatus.PAUSED ||
                    item.status == WatchOfflineStatus.FAILED ||
                    item.status == WatchOfflineStatus.WAITING_FOR_NETWORK
                ) {
                    pauseFlags.computeIfAbsent(item.offlineKey) { AtomicBoolean(false) }.set(false)
                    cancelFlags.computeIfAbsent(item.offlineKey) { AtomicBoolean(false) }.set(false)
                    dao.upsertOfflineVideo(
                        item.copy(status = WatchOfflineStatus.QUEUED, errorMessage = "", updatedAt = now)
                    )
                }
            }
            pumpQueue()
        }
    }

    fun retry(offlineKey: String) {
        scope.launch {
            val cur = dao.findOfflineVideo(offlineKey) ?: return@launch
            if (cur.status == WatchOfflineStatus.FAILED && cur.localFilePath.isNotBlank()) {
                val finalFile = File(cur.localFilePath)
                if (!finalFile.exists()) {
                    // Preserve .part file when possible for seamless Range resume; reset if corrupted.
                    if (cur.downloadedBytes < 0L) {
                        File("${cur.localFilePath}.part").delete()
                    }
                }
            }
            pauseFlags.computeIfAbsent(offlineKey) { AtomicBoolean(false) }.set(false)
            cancelFlags.computeIfAbsent(offlineKey) { AtomicBoolean(false) }.set(false)
            dao.upsertOfflineVideo(
                cur.copy(
                    status = WatchOfflineStatus.QUEUED,
                    errorMessage = "",
                    updatedAt = System.currentTimeMillis()
                )
            )
            pumpQueue()
        }
    }

    fun cancelAndDelete(offlineKey: String) {
        cancelFlags.computeIfAbsent(offlineKey) { AtomicBoolean(false) }.set(true)
        pauseFlags.computeIfAbsent(offlineKey) { AtomicBoolean(false) }.set(false)
        activeJobs.remove(offlineKey)?.cancel()
        clearLiveStats(offlineKey)
        WatchOfflineNotificationHelper.cancel(appContext, offlineKey)
        scope.launch {
            val cur = dao.findOfflineVideo(offlineKey)
            if (cur != null) {
                deleteFilesForEntity(cur)
                dao.deleteOfflineVideo(offlineKey)
            }
            pumpQueue()
        }
    }

    fun deleteSeries(itemId: String) {
        scope.launch {
            val all = dao.listAllOfflineVideos().filter { it.itemId == itemId }
            for (entry in all) {
                cancelFlags.computeIfAbsent(entry.offlineKey) { AtomicBoolean(false) }.set(true)
                activeJobs.remove(entry.offlineKey)?.cancel()
                clearLiveStats(entry.offlineKey)
                WatchOfflineNotificationHelper.cancel(appContext, entry.offlineKey)
                deleteFilesForEntity(entry)
            }
            dao.deleteOfflineVideosForItem(itemId)
            pumpQueue()
        }
    }

    fun clearAll() {
        scope.launch {
            val all = dao.listAllOfflineVideos()
            for (entry in all) {
                cancelFlags.computeIfAbsent(entry.offlineKey) { AtomicBoolean(false) }.set(true)
                activeJobs.remove(entry.offlineKey)?.cancel()
                clearLiveStats(entry.offlineKey)
                WatchOfflineNotificationHelper.cancel(appContext, entry.offlineKey)
                deleteFilesForEntity(entry)
            }
            dao.clearAllOfflineVideos()
        }
    }

    fun loadOfflineSubtitles(entity: MovieOfflineVideoEntity): List<WatchSubtitleSource> {
        if (entity.localFilePath.isBlank()) return emptyList()
        val sidecar = File("${entity.localFilePath}.subs.json")
        if (!sidecar.exists() || !sidecar.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(sidecar.readText(Charsets.UTF_8))
            val subsRootCanonical = subsDir.canonicalFile.path + File.separator
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val path = obj.optString("path", "")
                    if (path.isBlank()) continue
                    val subFile = File(path).canonicalFile
                    if (!subFile.path.startsWith(subsRootCanonical) || !subFile.exists() || subFile.length() <= 0L) continue
                    val mime = obj.optString("mimeType", "text/vtt").ifBlank { "text/vtt" }
                    add(
                        WatchSubtitleSource(
                            label = obj.optString("label", "Subtitle").ifBlank { "Subtitle" },
                            language = obj.optString("language", "en").ifBlank { "en" },
                            url = subFile.toURI().toString(),
                            mimeType = mime
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveOfflineSubtitles(
        offlineKey: String,
        localVideoPath: String,
        subtitles: List<WatchSubtitleSource>,
        headers: Map<String, String>
    ) {
        val safeSubs = subtitles.filter { SafeUrlValidator.isSafeHttpsUrl(it.url) }.take(8)
        if (safeSubs.isEmpty()) return
        runCatching {
            subsDir.mkdirs()
            val stem = WatchOfflinePolicy.buildSafeFileStem(offlineKey)
            val savedArr = JSONArray()
            safeSubs.forEachIndexed { idx, sub ->
                val isSrt = sub.mimeType.contains("subrip", ignoreCase = true) || sub.url.lowercase().contains(".srt")
                val ext = if (isSrt) "srt" else "vtt"
                val outFile = File(subsDir, "${stem}_$idx.$ext")
                val conn = openHttpConnection(sub.url, headers, 0L)
                val ok = try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { input ->
                            FileOutputStream(outFile).use { out ->
                                input.copyTo(out)
                            }
                        }
                        outFile.exists() && outFile.length() > 0L
                    } else {
                        false
                    }
                } catch (_: Exception) {
                    false
                } finally {
                    conn.disconnect()
                }
                if (ok) {
                    savedArr.put(
                        JSONObject().apply {
                            put("label", sub.label)
                            put("language", sub.language)
                            put("mimeType", if (isSrt) "application/x-subrip" else "text/vtt")
                            put("path", outFile.absolutePath)
                        }
                    )
                }
            }
            if (savedArr.length() > 0) {
                File("$localVideoPath.subs.json").writeText(savedArr.toString(), Charsets.UTF_8)
            }
        }
    }

    private fun deleteFilesForEntity(entity: MovieOfflineVideoEntity) {
        runCatching {
            if (entity.localFilePath.isNotBlank()) {
                val sidecar = File("${entity.localFilePath}.subs.json")
                if (sidecar.exists()) {
                    runCatching {
                        val arr = JSONArray(sidecar.readText(Charsets.UTF_8))
                        for (i in 0 until arr.length()) {
                            val path = arr.optJSONObject(i)?.optString("path", "").orEmpty()
                            if (path.isNotBlank()) File(path).delete()
                        }
                    }
                    sidecar.delete()
                }
                File(entity.localFilePath).delete()
                File("${entity.localFilePath}.part").delete()
                OfflineSeekIndexBuilder.playlistFileFor(File(entity.localFilePath)).delete()
                OfflineSeekIndexBuilder.segmentMetaFileFor(File(entity.localFilePath)).delete()
            }
            if (entity.localThumbPath.isNotBlank()) {
                File(entity.localThumbPath).delete()
            }
        }
    }

    private fun syncServiceState(allItems: List<MovieOfflineVideoEntity>) {
        val active = allItems.filter {
            it.status == WatchOfflineStatus.DOWNLOADING || it.status == WatchOfflineStatus.QUEUED
        }
        val waiting = allItems.filter { it.status == WatchOfflineStatus.WAITING_FOR_NETWORK }
        when {
            active.isNotEmpty() -> {
                val lead = active.firstOrNull { it.status == WatchOfflineStatus.DOWNLOADING } ?: active.first()
                val avgPct = (active.sumOf { WatchOfflinePolicy.progressFraction(it).toDouble() } / active.size * 100.0)
                    .toInt()
                    .coerceIn(0, 100)
                val title = if (active.size > 1) {
                    "Downloading ${active.size} videos"
                } else {
                    lead.title.ifBlank { "Offline Download" }
                }
                val text = if (active.size > 1) {
                    "$avgPct% overall"
                } else if (lead.totalBytes > 0L) {
                    "$avgPct% (${WatchOfflinePolicy.formatBytes(lead.downloadedBytes)} / ${WatchOfflinePolicy.formatBytes(lead.totalBytes)})"
                } else if (lead.totalSegments > 0) {
                    "${lead.downloadedSegments}/${lead.totalSegments} parts"
                } else {
                    "Downloading in background..."
                }
                WatchOfflineDownloadService.ensureStarted(
                    context = appContext,
                    title = title,
                    text = text,
                    percent = avgPct,
                    indeterminate = avgPct <= 0,
                    activeCount = active.size,
                    waitingForNetwork = false
                )
            }
            waiting.isNotEmpty() -> {
                // Park service cleanly while ConnectivityManager callback waits to auto-resume.
                WatchOfflineDownloadService.requestStop(appContext)
            }
            else -> {
                WatchOfflineDownloadService.requestStop(appContext)
            }
        }
    }

    private fun pumpQueue() {
        scope.launch {
            val all = dao.listAllOfflineVideos()
            val runningCount = activeJobs.entries.count { it.value.isActive }
            val slots = (WatchOfflinePolicy.MAX_CONCURRENT_DOWNLOADS - runningCount).coerceAtLeast(0)
            val queued = if (slots > 0) {
                all.filter { it.status == WatchOfflineStatus.QUEUED && !activeJobs.containsKey(it.offlineKey) }
                    .sortedBy { it.addedAt }
                    .take(slots)
            } else {
                emptyList()
            }
            for (item in queued) {
                startDownloadJob(item)
            }
            syncServiceState(dao.listAllOfflineVideos())
        }
    }

    private fun startDownloadJob(initial: MovieOfflineVideoEntity) {
        val key = initial.offlineKey
        if (activeJobs[key]?.isActive == true) return
        val pauseFlag = pauseFlags.computeIfAbsent(key) { AtomicBoolean(false) }
        val cancelFlag = cancelFlags.computeIfAbsent(key) { AtomicBoolean(false) }
        val job = scope.launch {
            try {
                if (!isNetworkConnected()) {
                    networkAvailable.set(false)
                    parkWaitingForNetwork(key)
                    return@launch
                }
                val thumbPath = if (initial.localThumbPath.isBlank()) {
                    downloadThumbnailIfAvailable(initial)
                } else {
                    initial.localThumbPath
                }
                var working = initial.copy(
                    status = WatchOfflineStatus.DOWNLOADING,
                    localThumbPath = thumbPath,
                    errorMessage = "",
                    updatedAt = System.currentTimeMillis()
                )
                dao.upsertOfflineVideo(working)
                val pctInit = WatchOfflinePolicy.progressPercent(working)
                WatchOfflineDownloadService.ensureStarted(
                    context = appContext,
                    title = working.title.ifBlank { "Offline Download" },
                    text = if (pctInit > 0) "Resuming at $pctInit%..." else "Starting background download...",
                    percent = pctInit,
                    indeterminate = pctInit <= 0,
                    activeCount = activeJobs.size.coerceAtLeast(1),
                    waitingForNetwork = false
                )
                WatchOfflineNotificationHelper.showProgress(
                    context = appContext,
                    offlineKey = key,
                    title = working.title,
                    percent = pctInit,
                    downloadedBytes = working.downloadedBytes,
                    totalBytes = working.totalBytes,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L
                )

                val headers = WatchOfflinePolicy.deserializeHeaders(working.headersJson)
                var attempt = 0
                while (true) {
                    try {
                        val latest = dao.findOfflineVideo(key) ?: working
                        if (WatchOfflinePolicy.isHlsUrl(latest.remoteUrl, latest.formatHint)) {
                            runHlsDownload(latest, headers, pauseFlag, cancelFlag)
                        } else {
                            runProgressiveDownload(latest, headers, pauseFlag, cancelFlag)
                        }
                        break
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (err: Exception) {
                        if (cancelFlag.get() || pauseFlag.get()) throw err
                        val transient = WatchOfflinePolicy.isTransientNetworkError(err) || !isNetworkConnected()
                        if (!transient) throw err
                        if (!isNetworkConnected()) {
                            networkAvailable.set(false)
                            parkWaitingForNetwork(key)
                            break
                        }
                        if (attempt >= WatchOfflinePolicy.MAX_TRANSIENT_RETRIES) {
                            parkWaitingForNetwork(key)
                            break
                        }
                        delay(WatchOfflinePolicy.retryBackoffMs(attempt))
                        attempt++
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                if (cancelFlag.get()) {
                    WatchOfflineNotificationHelper.cancel(appContext, key)
                    return@launch
                }
                if (pauseFlag.get()) {
                    dao.findOfflineVideo(key)?.let { cur ->
                        dao.upsertOfflineVideo(cur.copy(status = WatchOfflineStatus.PAUSED, updatedAt = System.currentTimeMillis()))
                        WatchOfflineNotificationHelper.showPaused(appContext, key, cur.title, cur.downloadedBytes, cur.totalBytes)
                    }
                    return@launch
                }
                if (WatchOfflinePolicy.isTransientNetworkError(err) || !isNetworkConnected()) {
                    networkAvailable.set(false)
                    parkWaitingForNetwork(key)
                    return@launch
                }
                dao.findOfflineVideo(key)?.let { cur ->
                    val errText = err.message?.take(140) ?: "Download failed. Tap retry."
                    dao.upsertOfflineVideo(
                        cur.copy(
                            status = WatchOfflineStatus.FAILED,
                            errorMessage = errText,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    WatchOfflineNotificationHelper.showFailed(appContext, key, cur.title, errText)
                }
            } finally {
                clearLiveStats(key)
                activeJobs.remove(key)
                pumpQueue()
            }
        }
        activeJobs[key] = job
    }

    private suspend fun runProgressiveDownload(
        initial: MovieOfflineVideoEntity,
        headers: Map<String, String>,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean
    ) {
        val key = initial.offlineKey
        val finalFile = File(offlineRootDir, "${WatchOfflinePolicy.buildSafeFileStem(key)}.${LumaOfflineVault.VAULT_EXTENSION}")
        val partFile = File("${finalFile.absolutePath}.part")

        var existingSalt = LumaOfflineVault.readSaltIfVaultFile(partFile)
        var downloaded = if (existingSalt != null) {
            (partFile.length() - LumaOfflineVault.HEADER_SIZE).coerceAtLeast(0L)
        } else {
            if (partFile.exists()) partFile.delete()
            0L
        }

        val conn = openHttpConnection(initial.remoteUrl, headers, rangeStartBytes = downloaded)
        try {
            val code = conn.responseCode
            val resolvedUrl = conn.url?.toString().orEmpty()
            val mime = conn.contentType.orEmpty().lowercase()
            if (mime.contains("mpegurl") || mime.contains("m3u8") || resolvedUrl.lowercase().contains(".m3u8")) {
                conn.disconnect()
                runHlsDownload(
                    initial.copy(remoteUrl = resolvedUrl.ifBlank { initial.remoteUrl }, formatHint = "HLS"),
                    headers,
                    pauseFlag,
                    cancelFlag
                )
                return
            }
            if (code == 416 && downloaded > 0L && existingSalt != null) {
                if (finalFile.exists()) finalFile.delete()
                partFile.renameTo(finalFile)
                val plainSize = (finalFile.length() - LumaOfflineVault.HEADER_SIZE).coerceAtLeast(0L)
                dao.upsertOfflineVideo(
                    initial.copy(
                        localFilePath = finalFile.absolutePath,
                        fileSizeBytes = plainSize,
                        downloadedBytes = plainSize,
                        totalBytes = plainSize,
                        status = WatchOfflineStatus.COMPLETED,
                        errorMessage = "",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                return
            }
            if (code !in 200..299) {
                if (WatchOfflinePolicy.isTransientHttpStatus(code)) {
                    throw TransientHttpException(code, "Temporary server error (HTTP $code)")
                }
                throw IllegalStateException("Server returned HTTP $code")
            }
            val append = code == HttpURLConnection.HTTP_PARTIAL && downloaded > 0L && existingSalt != null
            if (!append) {
                downloaded = 0L
                existingSalt = LumaOfflineVault.randomSalt()
            }
            val salt = existingSalt!!
            val fileKey = LumaOfflineVault.deriveFileKey(masterVaultKey, salt)

            val contentLength = conn.contentLengthLong
            val totalBytes = when {
                append && contentLength > 0L -> downloaded + contentLength
                !append && contentLength > 0L -> contentLength
                else -> initial.totalBytes
            }
            if (mime.contains("text/html")) {
                throw IllegalStateException("Stream link expired. Open the title and try saving again.")
            }

            val startTs = System.currentTimeMillis()
            val startBytes = downloaded
            var lastPublishTs = 0L
            var lastNotifTs = 0L
            val buffer = ByteArray(32 * 1024)

            FileOutputStream(partFile, append).use { out ->
                if (!append) {
                    out.write(LumaOfflineVault.buildVaultHeader(salt))
                }
                conn.inputStream.use { input ->
                    while (true) {
                        if (cancelFlag.get()) {
                            partFile.delete()
                            return
                        }
                        if (pauseFlag.get() || !kotlin.coroutines.coroutineContext.isActive) {
                            dao.upsertOfflineVideo(
                                initial.copy(
                                    localFilePath = finalFile.absolutePath,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                    status = WatchOfflineStatus.PAUSED,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            return
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        LumaOfflineVault.xorCtr(fileKey, salt, downloaded, buffer, 0, read)
                        out.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastPublishTs >= 250L && !pauseFlag.get() && !cancelFlag.get()) {
                            lastPublishTs = now
                            val elapsedSec = ((now - startTs).coerceAtLeast(1L)) / 1000.0
                            val speed = ((downloaded - startBytes) / elapsedSec).toLong().coerceAtLeast(0L)
                            val eta = if (totalBytes > downloaded && speed > 0L) (totalBytes - downloaded) / speed else -1L
                            updateLiveStats(key, speed, eta)
                            if (!pauseFlag.get() && !cancelFlag.get()) {
                                dao.upsertOfflineVideo(
                                    initial.copy(
                                        localFilePath = finalFile.absolutePath,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        status = WatchOfflineStatus.DOWNLOADING,
                                        updatedAt = now
                                    )
                                )
                                if (now - lastNotifTs >= 900L) {
                                    lastNotifTs = now
                                    val pct = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                                    WatchOfflineNotificationHelper.showProgress(
                                        context = appContext,
                                        offlineKey = key,
                                        title = initial.title,
                                        percent = pct,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        speedBytesPerSec = speed,
                                        etaSeconds = eta
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            val finalSize = (finalFile.length() - LumaOfflineVault.HEADER_SIZE).coerceAtLeast(0L)
            dao.upsertOfflineVideo(
                initial.copy(
                    localFilePath = finalFile.absolutePath,
                    fileSizeBytes = finalSize,
                    downloadedBytes = finalSize,
                    totalBytes = finalSize,
                    status = WatchOfflineStatus.COMPLETED,
                    errorMessage = "",
                    updatedAt = System.currentTimeMillis()
                )
            )
            WatchOfflineNotificationHelper.showCompleted(appContext, key, initial.title, finalSize)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun runHlsDownload(
        initial: MovieOfflineVideoEntity,
        headers: Map<String, String>,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean
    ) {
        val key = initial.offlineKey
        val preferredHeight = preferences.state.value.preferredQualityHeight
        var playlistUrl = initial.remoteUrl
        var qualityLabel = initial.quality

        var parseResult: HlsPlaylistParseResult
        var hops = 0
        while (true) {
            if (hops++ > 4) throw IllegalStateException("Too many playlist redirects.")
            val body = fetchText(playlistUrl, headers)
            parseResult = WatchOfflinePolicy.parseHlsPlaylist(playlistUrl, body, preferredHeight)
            if (parseResult is HlsPlaylistParseResult.MasterPlaylist) {
                playlistUrl = parseResult.bestVariantUrl
                if (parseResult.qualityLabel.isNotBlank()) qualityLabel = parseResult.qualityLabel
            } else {
                break
            }
        }
        when (parseResult) {
            is HlsPlaylistParseResult.Unsupported -> throw IllegalStateException(parseResult.reason)
            is HlsPlaylistParseResult.MasterPlaylist -> throw IllegalStateException("Could not resolve media playlist.")
            is HlsPlaylistParseResult.MediaPlaylist -> {
                val segments = parseResult.segments
                val finalFile = File(offlineRootDir, "${WatchOfflinePolicy.buildSafeFileStem(key)}.${LumaOfflineVault.VAULT_EXTENSION}")
                val partFile = File("${finalFile.absolutePath}.part")

                val existingSalt = LumaOfflineVault.readSaltIfVaultFile(partFile)
                val canResume = existingSalt != null &&
                    initial.downloadedSegments in 1 until segments.size &&
                    initial.totalSegments == segments.size
                val resumeIdx = if (canResume) initial.downloadedSegments else 0
                val salt = if (canResume) existingSalt!! else {
                    if (partFile.exists()) partFile.delete()
                    LumaOfflineVault.randomSalt()
                }
                val fileKey = LumaOfflineVault.deriveFileKey(masterVaultKey, salt)

                var downloadedBytes = if (canResume) {
                    (partFile.length() - LumaOfflineVault.HEADER_SIZE).coerceAtLeast(0L)
                } else {
                    0L
                }
                val startTs = System.currentTimeMillis()
                val startBytes = downloadedBytes
                val keyCache = HashMap<String, ByteArray>()
                val partEntries = if (canResume) {
                    OfflineSeekIndexBuilder.readSegmentMeta(partFile).toMutableList()
                } else {
                    mutableListOf()
                }

                FileOutputStream(partFile, canResume).use { out ->
                    if (!canResume) {
                        out.write(LumaOfflineVault.buildVaultHeader(salt))
                    }
                    for (idx in resumeIdx until segments.size) {
                        if (cancelFlag.get()) {
                            partFile.delete()
                            OfflineSeekIndexBuilder.segmentMetaFileFor(partFile).delete()
                            return
                        }
                        if (pauseFlag.get() || !kotlin.coroutines.coroutineContext.isActive) {
                            OfflineSeekIndexBuilder.writeSegmentMeta(partFile, partEntries)
                            dao.upsertOfflineVideo(
                                initial.copy(
                                    localFilePath = finalFile.absolutePath,
                                    quality = qualityLabel,
                                    downloadedBytes = downloadedBytes,
                                    downloadedSegments = idx,
                                    totalSegments = segments.size,
                                    status = WatchOfflineStatus.PAUSED,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            return
                        }
                        val seg = segments[idx]
                        val segBytes = try {
                            downloadHlsSegmentBytes(seg, headers, keyCache)
                        } catch (segErr: Exception) {
                            // Flush partial segment index so auto-resume continues from this exact segment.
                            OfflineSeekIndexBuilder.writeSegmentMeta(partFile, partEntries)
                            dao.upsertOfflineVideo(
                                initial.copy(
                                    localFilePath = finalFile.absolutePath,
                                    quality = qualityLabel,
                                    formatHint = if (parseResult.isFmp4) "FMP4" else "TS",
                                    downloadedBytes = downloadedBytes,
                                    downloadedSegments = idx,
                                    totalSegments = segments.size,
                                    status = WatchOfflineStatus.DOWNLOADING,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            throw segErr
                        }
                        if (segBytes.isNotEmpty()) {
                            val segOffset = downloadedBytes
                            LumaOfflineVault.xorCtr(fileKey, salt, downloadedBytes, segBytes, 0, segBytes.size)
                            out.write(segBytes)
                            downloadedBytes += segBytes.size
                            partEntries.add(
                                OfflineSegmentEntry(
                                    offset = segOffset,
                                    length = segBytes.size.toLong(),
                                    durationSec = seg.durationSec,
                                    isInitSegment = seg.isInitSegment,
                                    isDiscontinuity = seg.isDiscontinuity
                                )
                            )
                            OfflineSeekIndexBuilder.writeSegmentMeta(partFile, partEntries)
                        }

                        if (!pauseFlag.get() && !cancelFlag.get()) {
                            val completedSegs = idx + 1
                            val now = System.currentTimeMillis()
                            val elapsedSec = ((now - startTs).coerceAtLeast(1L)) / 1000.0
                            val speed = ((downloadedBytes - startBytes) / elapsedSec).toLong().coerceAtLeast(0L)
                            val avgSegBytes = if (completedSegs > 0) downloadedBytes / completedSegs else 0L
                            val estTotal = avgSegBytes * segments.size
                            val eta = if (estTotal > downloadedBytes && speed > 0L) (estTotal - downloadedBytes) / speed else -1L
                            updateLiveStats(key, speed, eta)
                            if (!pauseFlag.get() && !cancelFlag.get()) {
                                dao.upsertOfflineVideo(
                                    initial.copy(
                                        localFilePath = finalFile.absolutePath,
                                        quality = qualityLabel,
                                        formatHint = if (parseResult.isFmp4) "FMP4" else "TS",
                                        downloadedBytes = downloadedBytes,
                                        totalBytes = estTotal,
                                        downloadedSegments = completedSegs,
                                        totalSegments = segments.size,
                                        status = WatchOfflineStatus.DOWNLOADING,
                                        updatedAt = now
                                    )
                                )
                                val pct = if (segments.isNotEmpty()) ((completedSegs * 100L) / segments.size).toInt().coerceIn(0, 100) else 0
                                if (completedSegs == segments.size || completedSegs % 2 == 0) {
                                    WatchOfflineNotificationHelper.showProgress(
                                        context = appContext,
                                        offlineKey = key,
                                        title = initial.title,
                                        percent = pct,
                                        downloadedBytes = downloadedBytes,
                                        totalBytes = estTotal,
                                        speedBytesPerSec = speed,
                                        etaSeconds = eta
                                    )
                                }
                            }
                        }
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                OfflineSeekIndexBuilder.segmentMetaFileFor(partFile).delete()
                OfflineSeekIndexBuilder.writeSegmentMeta(finalFile, partEntries)
                OfflineSeekIndexBuilder.writeLocalHlsPlaylist(finalFile, partEntries, isFmp4 = parseResult.isFmp4)
                val finalSize = (finalFile.length() - LumaOfflineVault.HEADER_SIZE).coerceAtLeast(0L)
                val finalDurationMs = if (parseResult.totalDurationMs > 0L) parseResult.totalDurationMs else initial.durationMs
                dao.upsertOfflineVideo(
                    initial.copy(
                        localFilePath = finalFile.absolutePath,
                        quality = qualityLabel,
                        formatHint = if (parseResult.isFmp4) "FMP4" else "TS",
                        durationMs = finalDurationMs,
                        fileSizeBytes = finalSize,
                        downloadedBytes = finalSize,
                        totalBytes = finalSize,
                        downloadedSegments = segments.size,
                        totalSegments = segments.size,
                        status = WatchOfflineStatus.COMPLETED,
                        errorMessage = "",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                WatchOfflineNotificationHelper.showCompleted(appContext, key, initial.title, finalSize)
            }
        }
    }

    private fun downloadHlsSegmentBytes(
        seg: HlsSegmentSpec,
        headers: Map<String, String>,
        keyCache: MutableMap<String, ByteArray>
    ): ByteArray {
        val conn = openHttpConnection(
            rawUrl = seg.url,
            headers = headers,
            rangeStartBytes = if (seg.byteRangeStart >= 0L) seg.byteRangeStart else 0L,
            rangeEndBytes = seg.byteRangeEnd
        )
        val rawBytes = try {
            val code = conn.responseCode
            if (code !in 200..299) {
                if (WatchOfflinePolicy.isTransientHttpStatus(code)) {
                    throw TransientHttpException(code, "Temporary segment error (HTTP $code)")
                }
                throw IllegalStateException("Segment failed (HTTP $code)")
            }
            conn.inputStream.use { input ->
                val baos = ByteArrayOutputStream(64 * 1024)
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    baos.write(buf, 0, r)
                }
                baos.toByteArray()
            }
        } finally {
            conn.disconnect()
        }

        if (seg.keyMethod.equals("AES-128", ignoreCase = true) && seg.keyUri.isNotBlank()) {
            val aesKey = keyCache.getOrPut(seg.keyUri) {
                val keyConn = openHttpConnection(seg.keyUri, headers, 0L)
                try {
                    if (keyConn.responseCode !in 200..299) {
                        throw IllegalStateException("Failed to fetch stream key (HTTP ${keyConn.responseCode})")
                    }
                    val bytes = keyConn.inputStream.use { it.readBytes() }
                    if (bytes.size != 16) {
                        throw IllegalStateException("Invalid AES-128 key size (${bytes.size} bytes)")
                    }
                    bytes
                } finally {
                    keyConn.disconnect()
                }
            }
            val iv = buildHlsAesIv(seg.keyIvHex, seg.mediaSequence)
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
            return cipher.doFinal(rawBytes)
        }
        return rawBytes
    }

    private fun buildHlsAesIv(ivHex: String, mediaSequence: Long): ByteArray {
        val iv = ByteArray(16)
        val cleanHex = ivHex.trim().removePrefix("0x").removePrefix("0X")
        if (cleanHex.isNotEmpty()) {
            val parsed = runCatching { BigInteger(cleanHex, 16).toByteArray() }.getOrNull()
            if (parsed != null) {
                val srcStart = (parsed.size - 16).coerceAtLeast(0)
                val copyLen = parsed.size - srcStart
                System.arraycopy(parsed, srcStart, iv, 16 - copyLen, copyLen)
                return iv
            }
        }
        var seq = mediaSequence
        for (i in 15 downTo 8) {
            iv[i] = (seq and 0xFFL).toByte()
            seq = seq ushr 8
        }
        return iv
    }

    private fun downloadThumbnailIfAvailable(entity: MovieOfflineVideoEntity): String {
        val url = entity.thumbnailUrl.ifBlank { entity.posterUrl }
        if (!SafeUrlValidator.isSafeHttpsUrl(url)) return ""
        return runCatching {
            val file = File(thumbsDir, "${WatchOfflinePolicy.buildSafeFileStem(entity.offlineKey)}.jpg")
            if (file.exists() && file.length() > 0L) return@runCatching file.absolutePath
            val conn = openHttpConnection(url, emptyMap(), 0L)
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { input ->
                        FileOutputStream(file).use { out ->
                            input.copyTo(out)
                        }
                    }
                    if (file.length() > 0L) file.absolutePath else ""
                } else {
                    ""
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault("")
    }

    private fun openHttpConnection(
        rawUrl: String,
        headers: Map<String, String>,
        rangeStartBytes: Long,
        rangeEndBytes: Long = -1L
    ): HttpURLConnection {
        val conn = URL(rawUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 25_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", StreamLinkResolver.USER_AGENT)
        headers.forEach { (k, v) ->
            if (!k.equals("user-agent", ignoreCase = true)) {
                conn.setRequestProperty(k, v)
            }
        }
        when {
            rangeStartBytes >= 0L && rangeEndBytes >= rangeStartBytes -> {
                conn.setRequestProperty("Range", "bytes=$rangeStartBytes-$rangeEndBytes")
            }
            rangeStartBytes > 0L -> {
                conn.setRequestProperty("Range", "bytes=$rangeStartBytes-")
            }
        }
        return conn
    }

    private fun fetchText(rawUrl: String, headers: Map<String, String>): String {
        val conn = openHttpConnection(rawUrl, headers, 0L)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                if (WatchOfflinePolicy.isTransientHttpStatus(code)) {
                    throw TransientHttpException(code, "Temporary playlist error (HTTP $code)")
                }
                throw IllegalStateException("Playlist HTTP $code")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun updateLiveStats(key: String, speedBytesPerSec: Long, etaSeconds: Long) {
        _liveProgress.update { current ->
            current + (key to WatchOfflineLiveProgress(speedBytesPerSec = speedBytesPerSec, etaSeconds = etaSeconds))
        }
    }

    private fun clearLiveStats(key: String) {
        _liveProgress.update { current -> current - key }
    }
}
