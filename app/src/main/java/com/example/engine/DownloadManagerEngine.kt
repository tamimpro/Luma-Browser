package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.core.DownloadDedupeTracker
import com.example.core.LocalNetworkPolicy
import com.example.core.NoticeTimingPolicy
import com.example.core.ParsedFtpUrl
import com.example.core.SafeUtils
import com.example.core.UrlUtils
import com.example.data.BrowserRepository
import com.example.data.DownloadEntity
import com.example.data.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class DownloadSegment(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    @Volatile var writtenBytes: Long = 0L
) {
    val totalLength: Long get() = (endByte - startByte + 1L).coerceAtLeast(0L)
    val nextOffset: Long get() = startByte + writtenBytes
    val isComplete: Boolean get() = writtenBytes >= totalLength
}

data class DownloadLiveMetrics(
    val downloadId: Long,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val activeThreads: Int,
    val connectionModeNote: String = ""
)

data class DownloadRequestMeta(
    val url: String,
    val fileNameHint: String? = null,
    val mimeTypeHint: String = "application/octet-stream",
    val referer: String = "",
    val userAgent: String = "",
    val cookieHeader: String = "",
    val expectedSha256: String? = null,
    val minParallelBytes: Long = DownloadManagerEngine.DEFAULT_MIN_PARALLEL_BYTES
)

/**
 * Multi-thread HTTP Range segmented download engine with exact-offset FileChannel writes,
 * byte-exact size/ETag/SHA-256 verification, single-connection fallback, pause/resume
 * persisted across app restarts, low-storage protection, scoped storage publishing,
 * and live speed/ETA notifications.
 */
object DownloadManagerEngine {

    private const val TAG = "DownloadManagerEngine"
    const val DEFAULT_MIN_PARALLEL_BYTES = 1L * 1024L * 1024L
    private const val STORAGE_HEADROOM_BYTES = 32L * 1024L * 1024L
    private const val SEGMENT_BUFFER_BYTES = 64 * 1024
    private const val SINGLE_STREAM_BUFFER_BYTES = 128 * 1024
    private const val MAX_REDIRECTS = 10
    private const val MAX_SEGMENT_RETRIES = 3
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class ActiveDownloadHandle(
        val job: Job,
        val pauseRequested: AtomicBoolean = AtomicBoolean(false),
        val cancelRequested: AtomicBoolean = AtomicBoolean(false)
    )

    private class RestartRequiredException(message: String) : IOException(message)

    private data class ProbeInfo(
        val finalUrl: String,
        val totalBytes: Long,
        val supportsRange: Boolean,
        val etag: String,
        val lastModified: String,
        val contentDisposition: String?,
        val mimeType: String
    )

    private data class PersistedDownloadState(
        val url: String,
        val finalUrl: String,
        val fileName: String,
        val mimeType: String,
        val totalBytes: Long,
        val etag: String,
        val lastModified: String,
        val referer: String,
        val userAgent: String,
        val cookieHeader: String,
        val supportsRange: Boolean,
        val expectedSha256: String?,
        val segments: List<DownloadSegment>
    )

    private val activeHandles = ConcurrentHashMap<Long, ActiveDownloadHandle>()
    private val dedupeTracker = DownloadDedupeTracker()
    private val _liveMetrics = MutableStateFlow<Map<Long, DownloadLiveMetrics>>(emptyMap())
    val liveMetrics: StateFlow<Map<Long, DownloadLiveMetrics>> = _liveMetrics.asStateFlow()

    // =========================================================================
    // PURE TESTABLE PLANNERS & VERIFIERS
    // =========================================================================

    fun chooseThreadCount(
        totalBytes: Long,
        supportsRange: Boolean,
        minParallelBytes: Long = DEFAULT_MIN_PARALLEL_BYTES
    ): Int {
        if (!supportsRange || totalBytes < minParallelBytes) return 1
        return when {
            totalBytes >= 64L * 1024L * 1024L -> 8
            totalBytes >= 16L * 1024L * 1024L -> 6
            else -> 4
        }
    }

    fun buildSegments(totalBytes: Long, threadCount: Int): List<DownloadSegment> {
        if (totalBytes <= 0L) return emptyList()
        val count = threadCount.coerceIn(1, 8).coerceAtMost(totalBytes.toInt().coerceAtLeast(1))
        val chunkSize = totalBytes / count
        val out = ArrayList<DownloadSegment>(count)
        var cursor = 0L
        for (i in 0 until count) {
            val end = if (i == count - 1) totalBytes - 1L else (cursor + chunkSize - 1L)
            out.add(DownloadSegment(index = i, startByte = cursor, endByte = end, writtenBytes = 0L))
            cursor = end + 1L
        }
        return out
    }

    fun extractContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val rfc5987 = Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)''([^;\r\n]+)""").find(header)
        if (rfc5987 != null) {
            val raw = rfc5987.groupValues[1].trim().trim('"', '\'')
            val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
            if (decoded.isNotBlank()) return decoded
        }
        val quoted = Regex("""filename\s*=\s*"([^"\r\n]+)"""", RegexOption.IGNORE_CASE).find(header)
        if (quoted != null && quoted.groupValues[1].isNotBlank()) {
            return quoted.groupValues[1].trim()
        }
        val bare = Regex("""filename\s*=\s*([^;\r\n]+)""", RegexOption.IGNORE_CASE).find(header)
        return bare?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')?.takeIf { it.isNotBlank() }
    }

    fun deduplicateFileName(desiredName: String, existingNames: Set<String>): String {
        val clean = desiredName.trim().ifBlank { "luma_download.bin" }
        val lowerExisting = existingNames.map { it.lowercase(Locale.US) }.toSet()
        if (clean.lowercase(Locale.US) !in lowerExisting) return clean

        val dotIdx = clean.lastIndexOf('.')
        val hasExt = dotIdx in 1 until clean.lastIndex
        val base = if (hasExt) clean.substring(0, dotIdx) else clean
        val ext = if (hasExt) clean.substring(dotIdx) else ""

        for (n in 1..999) {
            val candidate = "$base ($n)$ext"
            if (candidate.lowercase(Locale.US) !in lowerExisting) {
                return candidate
            }
        }
        return "${base}_${System.currentTimeMillis()}$ext"
    }

    fun hasSufficientStorage(
        availableBytes: Long,
        totalBytes: Long,
        headroomBytes: Long = STORAGE_HEADROOM_BYTES
    ): Boolean {
        if (totalBytes <= 0L) return availableBytes >= headroomBytes
        return availableBytes >= totalBytes + headroomBytes
    }

    fun verifyFileIntegrity(
        file: File,
        expectedTotalBytes: Long,
        expectedSha256: String? = null
    ): Boolean {
        if (!file.exists() || !file.isFile) return false
        val actualSize = file.length()
        if (expectedTotalBytes > 0L && actualSize != expectedTotalBytes) {
            return false
        }
        if (actualSize <= 0L && expectedTotalBytes != 0L) {
            return false
        }
        if (!expectedSha256.isNullOrBlank()) {
            val actualHash = computeSha256(file) ?: return false
            if (!actualHash.equals(expectedSha256.trim(), ignoreCase = true)) {
                return false
            }
        }
        return true
    }

    fun computeSha256(file: File): String? {
        return SafeUtils.safeCall(TAG, null) {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        val kb = bytesPerSec / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB/s", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.1f MB/s", mb)
    }

    fun formatEta(etaSeconds: Long): String {
        if (etaSeconds <= 0L) return ""
        return when {
            etaSeconds < 60L -> "${etaSeconds}s left"
            etaSeconds < 3600L -> "${etaSeconds / 60L}m ${etaSeconds % 60L}s left"
            else -> "${etaSeconds / 3600L}h ${(etaSeconds % 3600L) / 60L}m left"
        }
    }

    // =========================================================================
    // PUBLIC LIFECYCLE & CONTROL API
    // =========================================================================

    fun recoverInterruptedDownloads(repository: BrowserRepository) {
        engineScope.launch {
            repository.recoverInterruptedDownloads()
        }
    }

    fun startUrlDownload(
        context: Context,
        repository: BrowserRepository,
        request: DownloadRequestMeta,
        onDownloadStarted: ((downloadId: Long, fileName: String) -> Unit)? = null,
        onStatusMessage: (String) -> Unit
    ): Job {
        val appContext = context.applicationContext
        return engineScope.launch {
            val duplicateId = dedupeTracker.findDuplicate(request.url)
            if (duplicateId != null) {
                val existing = repository.findDownloadById(duplicateId)
                if (existing != null) {
                    onDownloadStarted?.invoke(existing.id, existing.fileName)
                }
                onStatusMessage("Download already in progress.")
                return@launch
            }
            val captured = GeckoEngineManager.lookupRequestHeadersForDownload(request.url)
            val enrichedRequest = request.copy(
                referer = request.referer.ifBlank { captured?.referer.orEmpty() },
                userAgent = request.userAgent.ifBlank { captured?.userAgent.orEmpty() },
                cookieHeader = request.cookieHeader.ifBlank { captured?.cookie.orEmpty() }
            )
            val existingNames = repository.getExistingDownloadFileNames()
            val urlName = SafeUtils.safeCall(TAG, null) { Uri.parse(enrichedRequest.url).lastPathSegment }
            val initialName = deduplicateFileName(
                UrlUtils.sanitizeFileName(enrichedRequest.fileNameHint ?: urlName, enrichedRequest.mimeTypeHint),
                existingNames
            )
            val rowId = repository.insertDownload(
                DownloadEntity(
                    fileName = initialName,
                    url = enrichedRequest.url,
                    mimeType = enrichedRequest.mimeTypeHint,
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    status = DownloadStatus.DOWNLOADING.name,
                    referer = enrichedRequest.referer,
                    connectionModeNote = "Starting download..."
                )
            )
            if (rowId <= 0L) {
                onStatusMessage("Could not start download.")
                return@launch
            }
            dedupeTracker.register(enrichedRequest.url, rowId)
            publishLiveMetrics(
                DownloadLiveMetrics(
                    downloadId = rowId,
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    activeThreads = 1,
                    connectionModeNote = "Starting download..."
                )
            )
            DownloadNotificationHelper.showProgress(
                context = appContext,
                downloadId = rowId,
                fileName = initialName,
                downloadedBytes = 0L,
                totalBytes = -1L,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                activeThreads = 1
            )
            onDownloadStarted?.invoke(rowId, initialName)
            if (onDownloadStarted == null) {
                onStatusMessage("Downloading $initialName")
            }
            launchManagedDownload(
                context = appContext,
                repository = repository,
                downloadId = rowId,
                request = enrichedRequest.copy(fileNameHint = initialName),
                resumeFromDisk = false,
                onStatusMessage = onStatusMessage
            )
        }
    }

    /**
     * Handles GeckoView WebResponse downloads.
     * Always probes HTTP/HTTPS downloads (even if the initial 200 response omitted Accept-Ranges or
     * Content-Length) using captured session cookies/Referer/UA so large files (>= 1 MB) genuinely
     * engage 4-8 parallel HTTP Range workers. Falls back cleanly to streaming the live Gecko response
     * body with an honest fallback reason when Range or direct access is unavailable.
     */
    fun startResponseDownload(
        context: Context,
        repository: BrowserRepository,
        response: WebResponse,
        referer: String = "",
        userAgent: String = "",
        onDownloadStarted: ((downloadId: Long, fileName: String) -> Unit)? = null,
        onStatusMessage: (String) -> Unit
    ) {
        val appContext = context.applicationContext
        val bodyStream: InputStream? = SafeUtils.safeCall(TAG, null) { response.body }
        if (bodyStream == null) {
            onStatusMessage("Download unavailable for this response.")
            return
        }
        val contentDisposition = SafeUtils.safeCall(TAG, null) {
            response.headers["Content-Disposition"] ?: response.headers["content-disposition"]
        }
        val contentType = SafeUtils.safeCall(TAG, "application/octet-stream") {
            response.headers["Content-Type"] ?: response.headers["content-type"] ?: "application/octet-stream"
        }
        val contentLength = SafeUtils.safeCall(TAG, -1L) {
            response.headers["Content-Length"]?.toLongOrNull()
                ?: response.headers["content-length"]?.toLongOrNull()
                ?: -1L
        }
        val etag = SafeUtils.safeCall(TAG, "") {
            response.headers["ETag"] ?: response.headers["etag"] ?: ""
        }
        val lastModified = SafeUtils.safeCall(TAG, "") {
            response.headers["Last-Modified"] ?: response.headers["last-modified"] ?: ""
        }
        val acceptRanges = SafeUtils.safeCall(TAG, "") {
            response.headers["Accept-Ranges"] ?: response.headers["accept-ranges"] ?: ""
        }
        val responseSupportsRange = acceptRanges.contains("bytes", ignoreCase = true)

        val dispositionName = extractContentDispositionFileName(contentDisposition)
        val urlName = SafeUtils.safeCall(TAG, null) { Uri.parse(response.uri).lastPathSegment }
        val baseSanitized = UrlUtils.sanitizeFileName(dispositionName ?: urlName, contentType)

        engineScope.launch {
            val duplicateId = dedupeTracker.findDuplicate(response.uri)
            if (duplicateId != null) {
                SafeUtils.safeRun(TAG) { bodyStream.close() }
                val existing = repository.findDownloadById(duplicateId)
                if (existing != null) {
                    onDownloadStarted?.invoke(existing.id, existing.fileName)
                }
                onStatusMessage("Download already in progress.")
                return@launch
            }
            val captured = GeckoEngineManager.lookupRequestHeadersForDownload(response.uri)
            val effectiveReferer = referer.ifBlank { captured?.referer.orEmpty() }

            val existingNames = repository.getExistingDownloadFileNames()
            val fileName = deduplicateFileName(baseSanitized, existingNames)

            if (contentLength > 0L && !hasSufficientStorage(availableStorageBytes(appContext), contentLength)) {
                SafeUtils.safeRun(TAG) { bodyStream.close() }
                val rowId = repository.insertDownload(
                    DownloadEntity(
                        fileName = fileName,
                        url = response.uri,
                        mimeType = contentType,
                        totalBytes = contentLength,
                        status = DownloadStatus.FAILED.name,
                        referer = effectiveReferer,
                        errorMessage = "Not enough storage space to download $fileName."
                    )
                )
                DownloadNotificationHelper.showFailed(
                    appContext,
                    rowId,
                    fileName,
                    "Not enough storage space"
                )
                onStatusMessage("Not enough storage space for $fileName.")
                return@launch
            }

            // Stream the already-open live Gecko response body immediately on a single connection
            // so downloads start right away without blocking on slow HEAD/Range pre-probes or
            // invalidating single-use/tokened download URLs.
            val singleStreamReason = when {
                !UrlUtils.isHttpOrHttps(response.uri) -> "Single connection (non-HTTP stream)"
                contentLength in 1L until DEFAULT_MIN_PARALLEL_BYTES -> "Single connection (file under 1 MB)"
                else -> "Direct stream (instant start)"
            }

            val rowId = repository.insertDownload(
                DownloadEntity(
                    fileName = fileName,
                    url = response.uri,
                    mimeType = contentType,
                    bytesDownloaded = 0L,
                    totalBytes = contentLength,
                    status = DownloadStatus.DOWNLOADING.name,
                    etag = etag,
                    lastModified = lastModified,
                    referer = effectiveReferer,
                    supportsRange = responseSupportsRange,
                    connectionModeNote = singleStreamReason
                )
            )
            if (rowId <= 0L) {
                SafeUtils.safeRun(TAG) { bodyStream.close() }
                onStatusMessage("Could not start download.")
                return@launch
            }
            dedupeTracker.register(response.uri, rowId)
            publishLiveMetrics(
                DownloadLiveMetrics(
                    downloadId = rowId,
                    bytesDownloaded = 0L,
                    totalBytes = contentLength,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    activeThreads = 1,
                    connectionModeNote = singleStreamReason
                )
            )
            DownloadNotificationHelper.showProgress(
                context = appContext,
                downloadId = rowId,
                fileName = fileName,
                downloadedBytes = 0L,
                totalBytes = contentLength,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                activeThreads = 1
            )
            onDownloadStarted?.invoke(rowId, fileName)
            if (onDownloadStarted == null) {
                onStatusMessage("Downloading $fileName")
            }

            // Stream the authenticated GeckoView response body cleanly through our staging/verification pipeline.
            val pauseFlag = AtomicBoolean(false)
            val cancelFlag = AtomicBoolean(false)
            val job = engineScope.launch {
                val partFile = partFileFor(appContext, rowId)
                try {
                    streamInputToPartFile(
                        context = appContext,
                        repository = repository,
                        downloadId = rowId,
                        fileName = fileName,
                        totalBytes = contentLength,
                        input = bodyStream,
                        partFile = partFile,
                        connectionModeNote = singleStreamReason,
                        pauseFlag = pauseFlag,
                        cancelFlag = cancelFlag
                    )
                    if (cancelFlag.get()) {
                        cleanupPartialFiles(appContext, rowId)
                        repository.updateDownloadProgress(rowId, 0L, contentLength, DownloadStatus.CANCELLED, "", "Cancelled")
                        DownloadNotificationHelper.cancel(appContext, rowId)
                        return@launch
                    }
                    if (pauseFlag.get()) {
                        val written = partFile.length()
                        repository.updateDownloadProgress(rowId, written, contentLength, DownloadStatus.PAUSED, "", "Paused")
                        DownloadNotificationHelper.showPaused(appContext, rowId, fileName, written, contentLength)
                        return@launch
                    }
                    if (!verifyFileIntegrity(partFile, contentLength)) {
                        cleanupPartialFiles(appContext, rowId)
                        repository.updateDownloadProgress(
                            rowId,
                            0L,
                            contentLength,
                            DownloadStatus.FAILED,
                            "",
                            "Download verification failed: file size mismatch."
                        )
                        DownloadNotificationHelper.showFailed(appContext, rowId, fileName, "File integrity check failed")
                        onStatusMessage("Download verification failed for $fileName")
                        return@launch
                    }
                    val finalSize = partFile.length()
                    val savedUri = publishPartFileToDownloads(appContext, partFile, fileName, contentType)
                    cleanupPartialFiles(appContext, rowId)
                    if (savedUri.isNotBlank()) {
                        repository.updateDownloadProgress(
                            id = rowId,
                            bytes = finalSize,
                            total = if (contentLength > 0L) contentLength else finalSize,
                            status = DownloadStatus.COMPLETED,
                            localUri = savedUri,
                            errorMessage = ""
                        )
                        DownloadNotificationHelper.showCompleted(appContext, rowId, fileName, savedUri, contentType, finalSize)
                        onStatusMessage("Downloaded $fileName")
                    } else {
                        repository.updateDownloadProgress(rowId, 0L, contentLength, DownloadStatus.FAILED, "", "Could not save file to Downloads.")
                        DownloadNotificationHelper.showFailed(appContext, rowId, fileName, "Could not save file")
                        onStatusMessage("Could not save $fileName")
                    }
                } catch (e: CancellationException) {
                    if (cancelFlag.get()) {
                        cleanupPartialFiles(appContext, rowId)
                        DownloadNotificationHelper.cancel(appContext, rowId)
                    }
                } catch (t: Throwable) {
                    val msg = t.message?.takeIf { it.isNotBlank() } ?: "Connection interrupted."
                    val partial = if (partFile.exists()) partFile.length() else 0L
                    repository.updateDownloadProgress(rowId, partial, contentLength, DownloadStatus.FAILED, "", msg)
                    DownloadNotificationHelper.showFailed(appContext, rowId, fileName, msg)
                    onStatusMessage("Download failed for $fileName")
                } finally {
                    dedupeTracker.markFinished(response.uri, rowId)
                    activeHandles.remove(rowId)
                    clearMetrics(rowId)
                }
            }
            activeHandles[rowId] = ActiveDownloadHandle(job, pauseFlag, cancelFlag)
        }
    }

    fun pause(context: Context, repository: BrowserRepository, downloadId: Long) {
        val handle = activeHandles[downloadId]
        if (handle != null) {
            handle.pauseRequested.set(true)
            handle.job.cancel()
        } else {
            engineScope.launch {
                val entity = repository.findDownloadById(downloadId) ?: return@launch
                if (entity.status == DownloadStatus.DOWNLOADING.name) {
                    repository.updateDownloadProgress(
                        downloadId,
                        entity.bytesDownloaded,
                        entity.totalBytes,
                        DownloadStatus.PAUSED,
                        entity.localUri,
                        "Paused"
                    )
                    DownloadNotificationHelper.showPaused(
                        context.applicationContext,
                        downloadId,
                        entity.fileName,
                        entity.bytesDownloaded,
                        entity.totalBytes
                    )
                }
            }
        }
    }

    private val ftpAuthByDownloadId = ConcurrentHashMap<Long, Pair<FtpCredentials?, Boolean>>()

    fun startFtpDownload(
        context: Context,
        repository: BrowserRepository,
        parsedUrl: ParsedFtpUrl,
        fileNameHint: String,
        knownSizeBytes: Long = -1L,
        credentials: FtpCredentials? = null,
        preferExplicitTls: Boolean = parsedUrl.isFtps,
        onDownloadStarted: ((downloadId: Long, fileName: String) -> Unit)? = null,
        onStatusMessage: (String) -> Unit
    ) {
        val appContext = context.applicationContext
        val redactedUrl = parsedUrl.toRedactedUrl()
        val rawName = fileNameHint.ifBlank { parsedUrl.path.substringAfterLast('/') }
        val baseSanitized = UrlUtils.sanitizeFileName(rawName, null)
        val guessedMime = guessMimeFromFileName(baseSanitized)

        engineScope.launch {
            val existingNames = repository.getExistingDownloadFileNames()
            val fileName = deduplicateFileName(baseSanitized, existingNames)

            if (knownSizeBytes > 0L && !hasSufficientStorage(availableStorageBytes(appContext), knownSizeBytes)) {
                val rowId = repository.insertDownload(
                    DownloadEntity(
                        fileName = fileName,
                        url = redactedUrl,
                        mimeType = guessedMime,
                        totalBytes = knownSizeBytes,
                        status = DownloadStatus.FAILED.name,
                        errorMessage = "Not enough storage space to download $fileName."
                    )
                )
                DownloadNotificationHelper.showFailed(appContext, rowId, fileName, "Not enough storage space")
                onStatusMessage("Not enough storage space for $fileName.")
                return@launch
            }

            val rowId = repository.insertDownload(
                DownloadEntity(
                    fileName = fileName,
                    url = redactedUrl,
                    mimeType = guessedMime,
                    bytesDownloaded = 0L,
                    totalBytes = knownSizeBytes,
                    status = DownloadStatus.DOWNLOADING.name,
                    connectionModeNote = if (preferExplicitTls) {
                        "FTPS encrypted (single connection)"
                    } else {
                        "FTP (single connection)"
                    }
                )
            )
            ftpAuthByDownloadId[rowId] = credentials to preferExplicitTls
            onDownloadStarted?.invoke(rowId, fileName)
            if (onDownloadStarted == null) {
                onStatusMessage("Downloading $fileName")
            }

            launchFtpManagedDownload(
                context = appContext,
                repository = repository,
                downloadId = rowId,
                parsedUrl = parsedUrl.copy(username = null, password = null),
                fileName = fileName,
                mimeType = guessedMime,
                knownTotalBytes = knownSizeBytes,
                credentials = credentials,
                preferExplicitTls = preferExplicitTls,
                resumeFromDisk = false,
                onStatusMessage = onStatusMessage
            )
        }
    }

    private fun launchFtpManagedDownload(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        parsedUrl: ParsedFtpUrl,
        fileName: String,
        mimeType: String,
        knownTotalBytes: Long,
        credentials: FtpCredentials?,
        preferExplicitTls: Boolean,
        resumeFromDisk: Boolean,
        onStatusMessage: (String) -> Unit
    ) {
        val pauseFlag = AtomicBoolean(false)
        val cancelFlag = AtomicBoolean(false)
        val job = engineScope.launch {
            val partFile = partFileFor(context, downloadId)
            try {
                var totalBytes = knownTotalBytes
                var supportsRest = false
                var usedTls = preferExplicitTls

                val probe = SafeUtils.safeCall(TAG, null) {
                    FtpClientEngine.probeFile(parsedUrl, credentials, preferExplicitTls)
                }
                if (probe != null) {
                    if (probe.sizeBytes > 0L) totalBytes = probe.sizeBytes
                    supportsRest = probe.supportsRest
                    usedTls = probe.usedTls
                }

                val existingBytes = if (resumeFromDisk && partFile.exists() && partFile.length() > 0L && supportsRest) {
                    partFile.length()
                } else {
                    0L
                }

                val modeNote = buildString {
                    append(if (usedTls) "FTPS encrypted" else "FTP")
                    append(" • Single connection")
                    if (supportsRest) append(" (REST resume)")
                }
                repository.updateDownloadConnectionModeNote(downloadId, modeNote)

                var lastReportMs = System.currentTimeMillis()
                var lastReportBytes = existingBytes
                var smoothedSpeed = 0L

                publishLiveMetrics(
                    DownloadLiveMetrics(
                        downloadId = downloadId,
                        bytesDownloaded = existingBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        activeThreads = 1,
                        connectionModeNote = modeNote
                    )
                )

                val writtenTotal = FtpClientEngine.downloadFileToDisk(
                    parsed = parsedUrl,
                    targetFile = partFile,
                    startOffset = existingBytes,
                    credentials = credentials,
                    preferExplicitTls = preferExplicitTls,
                    pauseFlag = pauseFlag,
                    cancelFlag = cancelFlag,
                    onProgress = { totalWritten, tlsNow, restNow ->
                        val now = System.currentTimeMillis()
                        val elapsed = now - lastReportMs
                        if (elapsed >= 320L) {
                            val delta = (totalWritten - lastReportBytes).coerceAtLeast(0L)
                            val instant = (delta * 1000L) / elapsed.coerceAtLeast(1L)
                            smoothedSpeed = if (smoothedSpeed == 0L) instant else ((smoothedSpeed * 6L) + (instant * 4L)) / 10L
                            lastReportMs = now
                            lastReportBytes = totalWritten
                            val eta = if (totalBytes > 0L && smoothedSpeed > 0L) {
                                ((totalBytes - totalWritten).coerceAtLeast(0L)) / smoothedSpeed
                            } else {
                                -1L
                            }
                            val liveNote = buildString {
                                append(if (tlsNow) "FTPS encrypted" else "FTP")
                                append(" • Single connection")
                                if (restNow) append(" (REST resume)")
                            }
                            publishLiveMetrics(
                                DownloadLiveMetrics(
                                    downloadId = downloadId,
                                    bytesDownloaded = totalWritten,
                                    totalBytes = totalBytes,
                                    speedBytesPerSec = smoothedSpeed,
                                    etaSeconds = eta,
                                    activeThreads = 1,
                                    connectionModeNote = liveNote
                                )
                            )
                            engineScope.launch {
                                repository.updateDownloadProgress(
                                    downloadId,
                                    totalWritten,
                                    totalBytes,
                                    DownloadStatus.DOWNLOADING,
                                    "",
                                    ""
                                )
                            }
                            DownloadNotificationHelper.showProgress(
                                context = context,
                                downloadId = downloadId,
                                fileName = fileName,
                                downloadedBytes = totalWritten,
                                totalBytes = totalBytes,
                                speedBytesPerSec = smoothedSpeed,
                                etaSeconds = eta,
                                activeThreads = 1
                            )
                        }
                    }
                )

                if (cancelFlag.get()) {
                    cleanupPartialFiles(context, downloadId)
                    ftpAuthByDownloadId.remove(downloadId)
                    repository.updateDownloadProgress(downloadId, 0L, totalBytes, DownloadStatus.CANCELLED, "", "Cancelled")
                    DownloadNotificationHelper.cancel(context, downloadId)
                    return@launch
                }
                if (pauseFlag.get()) {
                    val savedBytes = if (partFile.exists()) partFile.length() else writtenTotal
                    repository.updateDownloadProgress(downloadId, savedBytes, totalBytes, DownloadStatus.PAUSED, "", "Paused")
                    DownloadNotificationHelper.showPaused(context, downloadId, fileName, savedBytes, totalBytes)
                    return@launch
                }
                if (!verifyFileIntegrity(partFile, totalBytes)) {
                    cleanupPartialFiles(context, downloadId)
                    repository.updateDownloadProgress(
                        downloadId,
                        0L,
                        totalBytes,
                        DownloadStatus.FAILED,
                        "",
                        "FTP download verification failed: file size mismatch."
                    )
                    DownloadNotificationHelper.showFailed(context, downloadId, fileName, "File integrity check failed")
                    onStatusMessage("Download verification failed for $fileName")
                    return@launch
                }

                val finalSize = partFile.length()
                val savedUri = publishPartFileToDownloads(context, partFile, fileName, mimeType)
                cleanupPartialFiles(context, downloadId)
                ftpAuthByDownloadId.remove(downloadId)
                if (savedUri.isNotBlank()) {
                    repository.updateDownloadProgress(
                        id = downloadId,
                        bytes = finalSize,
                        total = if (totalBytes > 0L) totalBytes else finalSize,
                        status = DownloadStatus.COMPLETED,
                        localUri = savedUri,
                        errorMessage = ""
                    )
                    DownloadNotificationHelper.showCompleted(context, downloadId, fileName, savedUri, mimeType, finalSize)
                    onStatusMessage("Downloaded $fileName")
                } else {
                    repository.updateDownloadProgress(downloadId, 0L, totalBytes, DownloadStatus.FAILED, "", "Could not save file to Downloads.")
                    DownloadNotificationHelper.showFailed(context, downloadId, fileName, "Could not save file")
                    onStatusMessage("Could not save $fileName")
                }
            } catch (e: CancellationException) {
                if (cancelFlag.get()) {
                    cleanupPartialFiles(context, downloadId)
                    ftpAuthByDownloadId.remove(downloadId)
                    DownloadNotificationHelper.cancel(context, downloadId)
                }
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "FTP transfer interrupted."
                val partial = if (partFile.exists()) partFile.length() else 0L
                repository.updateDownloadProgress(downloadId, partial, knownTotalBytes, DownloadStatus.FAILED, "", msg)
                DownloadNotificationHelper.showFailed(context, downloadId, fileName, msg)
                onStatusMessage("FTP download failed for $fileName")
            } finally {
                activeHandles.remove(downloadId)
                clearMetrics(downloadId)
            }
        }
        activeHandles[downloadId] = ActiveDownloadHandle(job, pauseFlag, cancelFlag)
    }

    private fun guessMimeFromFileName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            "txt", "log", "md" -> "text/plain"
            "json" -> "application/json"
            else -> "application/octet-stream"
        }
    }

    fun resume(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        onStatusMessage: (String) -> Unit
    ) {
        if (activeHandles.containsKey(downloadId)) return
        val appContext = context.applicationContext
        engineScope.launch {
            val entity = repository.findDownloadById(downloadId) ?: return@launch
            if (entity.status == DownloadStatus.COMPLETED.name) return@launch
            if (LocalNetworkPolicy.isFtpUrl(entity.url)) {
                val parsed = LocalNetworkPolicy.parseFtpUrl(entity.url)
                if (parsed == null) {
                    onStatusMessage("Could not parse FTP link to resume.")
                    return@launch
                }
                val (creds, preferTls) = ftpAuthByDownloadId[downloadId] ?: (null to parsed.isFtps)
                repository.updateDownloadProgress(
                    downloadId,
                    entity.bytesDownloaded,
                    entity.totalBytes,
                    DownloadStatus.DOWNLOADING,
                    "",
                    ""
                )
                launchFtpManagedDownload(
                    context = appContext,
                    repository = repository,
                    downloadId = downloadId,
                    parsedUrl = parsed,
                    fileName = entity.fileName,
                    mimeType = entity.mimeType.ifBlank { guessMimeFromFileName(entity.fileName) },
                    knownTotalBytes = entity.totalBytes,
                    credentials = creds,
                    preferExplicitTls = preferTls,
                    resumeFromDisk = true,
                    onStatusMessage = onStatusMessage
                )
                return@launch
            }
            val savedState = loadStateFile(appContext, downloadId)
            val request = DownloadRequestMeta(
                url = savedState?.url ?: entity.url,
                fileNameHint = savedState?.fileName ?: entity.fileName,
                mimeTypeHint = savedState?.mimeType ?: entity.mimeType,
                referer = savedState?.referer ?: entity.referer,
                userAgent = savedState?.userAgent.orEmpty().ifBlank { GeckoEngineManager.getDefaultMobileUserAgent() },
                cookieHeader = savedState?.cookieHeader.orEmpty(),
                expectedSha256 = savedState?.expectedSha256
            )
            repository.updateDownloadProgress(
                downloadId,
                entity.bytesDownloaded,
                entity.totalBytes,
                DownloadStatus.DOWNLOADING,
                "",
                ""
            )
            launchManagedDownload(
                context = appContext,
                repository = repository,
                downloadId = downloadId,
                request = request,
                resumeFromDisk = true,
                onStatusMessage = onStatusMessage
            )
        }
    }

    fun retry(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        onStatusMessage: (String) -> Unit
    ) {
        resume(context, repository, downloadId, onStatusMessage)
    }

    fun cancel(context: Context, repository: BrowserRepository, downloadId: Long) {
        val appContext = context.applicationContext
        val handle = activeHandles.remove(downloadId)
        if (handle != null) {
            handle.cancelRequested.set(true)
            handle.job.cancel()
        }
        clearMetrics(downloadId)
        ftpAuthByDownloadId.remove(downloadId)
        DownloadNotificationHelper.cancel(appContext, downloadId)
        engineScope.launch {
            cleanupPartialFiles(appContext, downloadId)
            val entity = repository.findDownloadById(downloadId)
            if (entity != null) {
                repository.updateDownloadProgress(
                    downloadId,
                    0L,
                    entity.totalBytes,
                    DownloadStatus.CANCELLED,
                    "",
                    "Cancelled"
                )
            }
        }
    }

    fun deleteAndCleanup(context: Context, repository: BrowserRepository, downloadId: Long) {
        val appContext = context.applicationContext
        val handle = activeHandles.remove(downloadId)
        if (handle != null) {
            handle.cancelRequested.set(true)
            handle.job.cancel()
        }
        clearMetrics(downloadId)
        ftpAuthByDownloadId.remove(downloadId)
        DownloadNotificationHelper.cancel(appContext, downloadId)
        engineScope.launch {
            cleanupPartialFiles(appContext, downloadId)
            repository.deleteDownload(downloadId)
        }
    }

    fun clearAllAndCleanup(context: Context, repository: BrowserRepository) {
        val appContext = context.applicationContext
        activeHandles.keys.toList().forEach { id ->
            activeHandles.remove(id)?.let {
                it.cancelRequested.set(true)
                it.job.cancel()
            }
            DownloadNotificationHelper.cancel(appContext, id)
        }
        ftpAuthByDownloadId.clear()
        _liveMetrics.value = emptyMap()
        engineScope.launch {
            partsDir(appContext).listFiles()?.forEach { it.delete() }
            repository.clearDownloads()
        }
    }

    // =========================================================================
    // CORE MULTI-THREAD & FALLBACK EXECUTION
    // =========================================================================

    private fun launchManagedDownload(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        request: DownloadRequestMeta,
        resumeFromDisk: Boolean,
        onStatusMessage: (String) -> Unit
    ) {
        val pauseFlag = AtomicBoolean(false)
        val cancelFlag = AtomicBoolean(false)
        val job = engineScope.launch {
            try {
                executeManagedDownload(
                    context = context,
                    repository = repository,
                    downloadId = downloadId,
                    request = request,
                    resumeFromDisk = resumeFromDisk,
                    pauseFlag = pauseFlag,
                    cancelFlag = cancelFlag,
                    onStatusMessage = onStatusMessage
                )
            } finally {
                dedupeTracker.markFinished(request.url, downloadId)
            }
        }
        activeHandles[downloadId] = ActiveDownloadHandle(job, pauseFlag, cancelFlag)
    }

    /**
     * Suspend entry point used by managed jobs and directly testable with a local HTTP server.
     */
    internal suspend fun executeManagedDownload(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        request: DownloadRequestMeta,
        resumeFromDisk: Boolean,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean,
        onStatusMessage: (String) -> Unit
    ) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val partFile = partFileFor(context, downloadId)
        val userAgent = request.userAgent.ifBlank { GeckoEngineManager.getDefaultMobileUserAgent() }
        try {
            val savedState = if (resumeFromDisk) loadStateFile(context, downloadId) else null
            val probe = probeUrl(
                url = request.url,
                referer = request.referer,
                userAgent = userAgent,
                cookieHeader = request.cookieHeader
            )
            val existingNames = repository.getExistingDownloadFileNames()
                .filterNot { it.equals(request.fileNameHint, ignoreCase = true) }
                .toSet()
            val dispName = extractContentDispositionFileName(probe.contentDisposition)
            val urlName = SafeUtils.safeCall(TAG, null) { Uri.parse(probe.finalUrl).lastPathSegment }
            val resolvedFileName = if (savedState != null && savedState.fileName.isNotBlank()) {
                savedState.fileName
            } else {
                deduplicateFileName(
                    UrlUtils.sanitizeFileName(dispName ?: request.fileNameHint ?: urlName, probe.mimeType),
                    existingNames
                )
            }

            // Low-storage check before allocating disk space
            val alreadyOnDisk = if (savedState != null && partFile.exists()) partFile.length() else 0L
            val neededBytes = (probe.totalBytes - alreadyOnDisk).coerceAtLeast(0L)
            if (probe.totalBytes > 0L && !hasSufficientStorage(availableStorageBytes(context), neededBytes)) {
                val msg = "Not enough storage space to download $resolvedFileName."
                repository.updateDownloadProgress(downloadId, 0L, probe.totalBytes, DownloadStatus.FAILED, "", msg)
                DownloadNotificationHelper.showFailed(context, downloadId, resolvedFileName, msg)
                onStatusMessage(msg)
                return@withContext
            }

            repository.updateDownloadMetadata(
                id = downloadId,
                fileName = resolvedFileName,
                mimeType = probe.mimeType,
                totalBytes = probe.totalBytes,
                etag = probe.etag,
                lastModified = probe.lastModified,
                supportsRange = probe.supportsRange
            )

            // Determine whether we can reuse saved partial segments safely (no ETag/size change).
            val canReuseSaved = savedState != null &&
                probe.supportsRange &&
                probe.totalBytes > 0L &&
                savedState.totalBytes == probe.totalBytes &&
                partFile.exists() &&
                partFile.length() == probe.totalBytes &&
                !entityValidatorChanged(savedState.etag, savedState.lastModified, probe.etag, probe.lastModified)

            val threadCount = chooseThreadCount(
                totalBytes = probe.totalBytes,
                supportsRange = probe.supportsRange,
                minParallelBytes = request.minParallelBytes
            )

            val segments: List<DownloadSegment> = if (canReuseSaved && savedState != null && savedState.segments.isNotEmpty()) {
                savedState.segments
            } else {
                if (partFile.exists()) partFile.delete()
                deleteStateFile(context, downloadId)
                if (probe.totalBytes > 0L && probe.supportsRange) {
                    buildSegments(probe.totalBytes, threadCount)
                } else {
                    emptyList()
                }
            }

            var completed = false
            if (segments.isNotEmpty() && probe.supportsRange && probe.totalBytes > 0L) {
                val plannedThreads = segments.count { !it.isComplete }.coerceAtLeast(1)
                val parallelNote = if (plannedThreads > 1) {
                    "$plannedThreads threads active"
                } else {
                    "Single connection (file under ${request.minParallelBytes / (1024L * 1024L).coerceAtLeast(1L)} MB)"
                }
                repository.updateDownloadConnectionModeNote(downloadId, parallelNote)
                try {
                    runParallelSegmentedDownload(
                        context = context,
                        repository = repository,
                        downloadId = downloadId,
                        request = request,
                        probe = probe,
                        fileName = resolvedFileName,
                        userAgent = userAgent,
                        partFile = partFile,
                        segments = segments,
                        pauseFlag = pauseFlag,
                        cancelFlag = cancelFlag
                    )
                    completed = !pauseFlag.get() && !cancelFlag.get()
                } catch (restart: RestartRequiredException) {
                    SafeUtils.safeLog(TAG, "Server changed file or ignored Range, restarting cleanly: ${restart.message}")
                    val fallbackNote = "Single connection (server ignored Range)"
                    repository.updateDownloadConnectionModeNote(downloadId, fallbackNote)
                    if (partFile.exists()) partFile.delete()
                    deleteStateFile(context, downloadId)
                    runSingleConnectionDownload(
                        context = context,
                        repository = repository,
                        downloadId = downloadId,
                        url = probe.finalUrl,
                        referer = request.referer,
                        userAgent = userAgent,
                        cookieHeader = request.cookieHeader,
                        fileName = resolvedFileName,
                        totalBytes = probe.totalBytes,
                        partFile = partFile,
                        connectionModeNote = fallbackNote,
                        pauseFlag = pauseFlag,
                        cancelFlag = cancelFlag
                    )
                    completed = !pauseFlag.get() && !cancelFlag.get()
                } catch (segErr: Throwable) {
                    if (segErr is CancellationException || pauseFlag.get() || cancelFlag.get()) {
                        throw segErr
                    }
                    // Safe fallback to single connection when parallel range fails repeatedly
                    SafeUtils.safeLog(TAG, "Parallel download failed, falling back to single stream", segErr)
                    val fallbackNote = "Single connection (fallback after segment error)"
                    repository.updateDownloadConnectionModeNote(downloadId, fallbackNote)
                    if (partFile.exists()) partFile.delete()
                    deleteStateFile(context, downloadId)
                    runSingleConnectionDownload(
                        context = context,
                        repository = repository,
                        downloadId = downloadId,
                        url = probe.finalUrl,
                        referer = request.referer,
                        userAgent = userAgent,
                        cookieHeader = request.cookieHeader,
                        fileName = resolvedFileName,
                        totalBytes = probe.totalBytes,
                        partFile = partFile,
                        connectionModeNote = fallbackNote,
                        pauseFlag = pauseFlag,
                        cancelFlag = cancelFlag
                    )
                    completed = !pauseFlag.get() && !cancelFlag.get()
                }
            } else {
                // Single connection download (small file or server does not support Range)
                val singleReason = when {
                    !probe.supportsRange -> "Single connection (server does not support Range)"
                    probe.totalBytes <= 0L -> "Single connection (unknown file length)"
                    else -> "Single connection (small file)"
                }
                repository.updateDownloadConnectionModeNote(downloadId, singleReason)
                runSingleConnectionDownload(
                    context = context,
                    repository = repository,
                    downloadId = downloadId,
                    url = probe.finalUrl,
                    referer = request.referer,
                    userAgent = userAgent,
                    cookieHeader = request.cookieHeader,
                    fileName = resolvedFileName,
                    totalBytes = probe.totalBytes,
                    partFile = partFile,
                    connectionModeNote = singleReason,
                    pauseFlag = pauseFlag,
                    cancelFlag = cancelFlag
                )
                completed = !pauseFlag.get() && !cancelFlag.get()
            }

            if (cancelFlag.get()) {
                cleanupPartialFiles(context, downloadId)
                repository.updateDownloadProgress(downloadId, 0L, probe.totalBytes, DownloadStatus.CANCELLED, "", "Cancelled")
                DownloadNotificationHelper.cancel(context, downloadId)
                return@withContext
            }

            if (pauseFlag.get()) {
                val downloaded = if (segments.isNotEmpty()) segments.sumOf { it.writtenBytes } else partFile.length()
                repository.updateDownloadProgress(downloadId, downloaded, probe.totalBytes, DownloadStatus.PAUSED, "", "Paused")
                DownloadNotificationHelper.showPaused(context, downloadId, resolvedFileName, downloaded, probe.totalBytes)
                return@withContext
            }

            if (!completed) return@withContext

            // Exact integrity verification before publishing to Downloads
            if (!verifyFileIntegrity(partFile, probe.totalBytes, request.expectedSha256)) {
                cleanupPartialFiles(context, downloadId)
                val err = "Download verification failed: file size or checksum mismatch."
                repository.updateDownloadProgress(downloadId, 0L, probe.totalBytes, DownloadStatus.FAILED, "", err)
                DownloadNotificationHelper.showFailed(context, downloadId, resolvedFileName, err)
                onStatusMessage(err)
                return@withContext
            }

            val finalSize = partFile.length()
            val savedUri = publishPartFileToDownloads(context, partFile, resolvedFileName, probe.mimeType)
            cleanupPartialFiles(context, downloadId)
            if (savedUri.isNotBlank()) {
                repository.updateDownloadProgress(
                    id = downloadId,
                    bytes = finalSize,
                    total = if (probe.totalBytes > 0L) probe.totalBytes else finalSize,
                    status = DownloadStatus.COMPLETED,
                    localUri = savedUri,
                    errorMessage = ""
                )
                DownloadNotificationHelper.showCompleted(context, downloadId, resolvedFileName, savedUri, probe.mimeType, finalSize)
                onStatusMessage("Downloaded $resolvedFileName")
            } else {
                val err = "Could not save file to Downloads folder."
                repository.updateDownloadProgress(downloadId, 0L, probe.totalBytes, DownloadStatus.FAILED, "", err)
                DownloadNotificationHelper.showFailed(context, downloadId, resolvedFileName, err)
                onStatusMessage(err)
            }
        } catch (ce: CancellationException) {
            if (cancelFlag.get()) {
                cleanupPartialFiles(context, downloadId)
                repository.updateDownloadProgress(downloadId, 0L, -1L, DownloadStatus.CANCELLED, "", "Cancelled")
                DownloadNotificationHelper.cancel(context, downloadId)
            } else if (pauseFlag.get()) {
                val saved = loadStateFile(context, downloadId)
                val bytes = saved?.segments?.sumOf { it.writtenBytes } ?: (if (partFile.exists()) partFile.length() else 0L)
                val total = saved?.totalBytes ?: -1L
                val name = saved?.fileName ?: request.fileNameHint.orEmpty().ifBlank { "Download" }
                repository.updateDownloadProgress(downloadId, bytes, total, DownloadStatus.PAUSED, "", "Paused")
                DownloadNotificationHelper.showPaused(context, downloadId, name, bytes, total)
            }
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Network error while downloading."
            val saved = loadStateFile(context, downloadId)
            val partial = saved?.segments?.sumOf { it.writtenBytes } ?: (if (partFile.exists()) partFile.length() else 0L)
            val total = saved?.totalBytes ?: -1L
            val name = saved?.fileName ?: request.fileNameHint.orEmpty().ifBlank { "Download" }
            repository.updateDownloadProgress(downloadId, partial, total, DownloadStatus.FAILED, "", msg)
            DownloadNotificationHelper.showFailed(context, downloadId, name, msg)
            onStatusMessage("Download failed: $msg")
        } finally {
            activeHandles.remove(downloadId)
            clearMetrics(downloadId)
        }
    }

    private suspend fun runParallelSegmentedDownload(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        request: DownloadRequestMeta,
        probe: ProbeInfo,
        fileName: String,
        userAgent: String,
        partFile: File,
        segments: List<DownloadSegment>,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean
    ) {
        partFile.parentFile?.mkdirs()
        val persistedState = PersistedDownloadState(
            url = request.url,
            finalUrl = probe.finalUrl,
            fileName = fileName,
            mimeType = probe.mimeType,
            totalBytes = probe.totalBytes,
            etag = probe.etag,
            lastModified = probe.lastModified,
            referer = request.referer,
            userAgent = userAgent,
            cookieHeader = request.cookieHeader,
            supportsRange = true,
            expectedSha256 = request.expectedSha256,
            segments = segments
        )

        val totalWritten = AtomicLong(segments.sumOf { it.writtenBytes })
        val lastReportAt = AtomicLong(System.currentTimeMillis())
        val lastReportBytes = AtomicLong(totalWritten.get())
        val lastSpeed = AtomicLong(0L)
        val activeThreads = segments.count { !it.isComplete }.coerceAtLeast(1)

        RandomAccessFile(partFile, "rw").use { raf ->
            if (raf.length() != probe.totalBytes) {
                raf.setLength(probe.totalBytes)
            }
            val channel = raf.channel
            saveStateFile(context, downloadId, persistedState)

            val ifRangeToken = probe.etag.ifBlank { probe.lastModified }

            try {
                coroutineScope {
                    segments.filterNot { it.isComplete }.map { segment ->
                        async(Dispatchers.IO) {
                            downloadSingleSegment(
                                url = probe.finalUrl,
                                segment = segment,
                                channel = channel,
                                ifRangeToken = ifRangeToken,
                                expectedEtag = probe.etag,
                                expectedLastModified = probe.lastModified,
                                referer = request.referer,
                                userAgent = userAgent,
                                cookieHeader = request.cookieHeader,
                                pauseFlag = pauseFlag,
                                cancelFlag = cancelFlag,
                                onBytesRead = { delta ->
                                    val nowBytes = totalWritten.addAndGet(delta)
                                    val now = System.currentTimeMillis()
                                    val prev = lastReportAt.get()
                                    if (now - prev >= 350L && lastReportAt.compareAndSet(prev, now)) {
                                        val elapsedMs = (now - prev).coerceAtLeast(1L)
                                        val deltaBytes = (nowBytes - lastReportBytes.getAndSet(nowBytes)).coerceAtLeast(0L)
                                        val instantSpeed = (deltaBytes * 1000L) / elapsedMs
                                        val smoothed = if (lastSpeed.get() == 0L) {
                                            instantSpeed
                                        } else {
                                            ((lastSpeed.get() * 6L) + (instantSpeed * 4L)) / 10L
                                        }
                                        lastSpeed.set(smoothed)
                                        val remaining = (probe.totalBytes - nowBytes).coerceAtLeast(0L)
                                        val eta = if (smoothed > 0L) remaining / smoothed else -1L
                                        val liveModeNote = if (activeThreads > 1) "$activeThreads threads active" else "Single connection"
                                        publishLiveMetrics(
                                            DownloadLiveMetrics(
                                                downloadId = downloadId,
                                                bytesDownloaded = nowBytes,
                                                totalBytes = probe.totalBytes,
                                                speedBytesPerSec = smoothed,
                                                etaSeconds = eta,
                                                activeThreads = activeThreads,
                                                connectionModeNote = liveModeNote
                                            )
                                        )
                                        saveStateFile(context, downloadId, persistedState)
                                        engineScope.launch {
                                            repository.updateDownloadProgress(
                                                downloadId,
                                                nowBytes,
                                                probe.totalBytes,
                                                DownloadStatus.DOWNLOADING,
                                                "",
                                                ""
                                            )
                                        }
                                        DownloadNotificationHelper.showProgress(
                                            context = context,
                                            downloadId = downloadId,
                                            fileName = fileName,
                                            downloadedBytes = nowBytes,
                                            totalBytes = probe.totalBytes,
                                            speedBytesPerSec = smoothed,
                                            etaSeconds = eta,
                                            activeThreads = activeThreads
                                        )
                                    }
                                }
                            )
                        }
                    }.awaitAll()
                }
            } finally {
                SafeUtils.safeRun(TAG) { channel.force(false) }
                if (!cancelFlag.get()) {
                    saveStateFile(context, downloadId, persistedState)
                }
            }
        }
    }

    private suspend fun downloadSingleSegment(
        url: String,
        segment: DownloadSegment,
        channel: java.nio.channels.FileChannel,
        ifRangeToken: String,
        expectedEtag: String,
        expectedLastModified: String,
        referer: String,
        userAgent: String,
        cookieHeader: String,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean,
        onBytesRead: (Long) -> Unit
    ) {
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < MAX_SEGMENT_RETRIES && !segment.isComplete) {
            if (pauseFlag.get() || cancelFlag.get()) return
            attempt++
            var conn: HttpURLConnection? = null
            try {
                val rangeStart = segment.nextOffset
                val rangeEnd = segment.endByte
                if (rangeStart > rangeEnd) return

                conn = openFollowingRedirects(
                    initialUrl = url,
                    method = "GET",
                    referer = referer,
                    userAgent = userAgent,
                    cookieHeader = cookieHeader,
                    extraHeaders = buildMap {
                        put("Range", "bytes=$rangeStart-$rangeEnd")
                        if (ifRangeToken.isNotBlank()) {
                            put("If-Range", ifRangeToken)
                        }
                    }
                )
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_OK) {
                    throw RestartRequiredException("Server returned 200 instead of 206 Partial Content")
                }
                if (code == 412 || code == 416) {
                    throw RestartRequiredException("Server rejected Range request (HTTP $code)")
                }
                if (code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("Unexpected HTTP $code on segment ${segment.index}")
                }

                val respEtag = conn.getHeaderField("ETag").orEmpty()
                val respLm = conn.getHeaderField("Last-Modified").orEmpty()
                if (entityValidatorChanged(expectedEtag, expectedLastModified, respEtag, respLm)) {
                    throw RestartRequiredException("Remote file changed while downloading")
                }

                val buf = ByteArray(SEGMENT_BUFFER_BYTES)
                conn.inputStream.use { stream ->
                    while (!segment.isComplete) {
                        if (pauseFlag.get() || cancelFlag.get()) return
                        val remaining = (segment.endByte - segment.nextOffset + 1L).toInt()
                        val toRead = minOf(buf.size, remaining)
                        if (toRead <= 0) break
                        val read = stream.read(buf, 0, toRead)
                        if (read <= 0) break
                        var writePos = segment.nextOffset
                        val byteBuf = ByteBuffer.wrap(buf, 0, read)
                        while (byteBuf.hasRemaining()) {
                            val written = channel.write(byteBuf, writePos)
                            writePos += written
                        }
                        segment.writtenBytes += read
                        onBytesRead(read.toLong())
                    }
                }
                if (!segment.isComplete) {
                    throw IOException("Segment ${segment.index} ended early (${segment.writtenBytes}/${segment.totalLength})")
                }
                return
            } catch (restart: RestartRequiredException) {
                throw restart
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
                if (attempt < MAX_SEGMENT_RETRIES && !pauseFlag.get() && !cancelFlag.get()) {
                    delay(450L * attempt)
                }
            } finally {
                SafeUtils.safeRun(TAG) { conn?.disconnect() }
            }
        }
        if (!segment.isComplete && !pauseFlag.get() && !cancelFlag.get()) {
            throw (lastError ?: IOException("Segment ${segment.index} failed after retries"))
        }
    }

    private suspend fun runSingleConnectionDownload(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        url: String,
        referer: String,
        userAgent: String,
        cookieHeader: String,
        fileName: String,
        totalBytes: Long,
        partFile: File,
        connectionModeNote: String = "Single connection",
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean
    ) {
        var conn: HttpURLConnection? = null
        try {
            conn = openFollowingRedirects(
                initialUrl = url,
                method = "GET",
                referer = referer,
                userAgent = userAgent,
                cookieHeader = cookieHeader,
                extraHeaders = emptyMap()
            )
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("Server returned HTTP $code")
            }
            val effectiveTotal = conn.contentLengthLong.takeIf { it > 0L } ?: totalBytes
            streamInputToPartFile(
                context = context,
                repository = repository,
                downloadId = downloadId,
                fileName = fileName,
                totalBytes = effectiveTotal,
                input = conn.inputStream,
                partFile = partFile,
                connectionModeNote = connectionModeNote,
                pauseFlag = pauseFlag,
                cancelFlag = cancelFlag
            )
        } finally {
            SafeUtils.safeRun(TAG) { conn?.disconnect() }
        }
    }

    private suspend fun streamInputToPartFile(
        context: Context,
        repository: BrowserRepository,
        downloadId: Long,
        fileName: String,
        totalBytes: Long,
        input: InputStream,
        partFile: File,
        connectionModeNote: String = "Single connection",
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean
    ) {
        partFile.parentFile?.mkdirs()
        var copied = 0L
        var lastReportAt = System.currentTimeMillis()
        var lastReportBytes = 0L
        var smoothedSpeed = 0L
        input.use { stream ->
            FileOutputStream(partFile).use { out ->
                val buffer = ByteArray(SINGLE_STREAM_BUFFER_BYTES)
                while (true) {
                    if (pauseFlag.get() || cancelFlag.get()) break
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    copied += read
                    val now = System.currentTimeMillis()
                    val elapsed = now - lastReportAt
                    if (elapsed >= 350L) {
                        val delta = (copied - lastReportBytes).coerceAtLeast(0L)
                        val instant = (delta * 1000L) / elapsed.coerceAtLeast(1L)
                        smoothedSpeed = if (smoothedSpeed == 0L) instant else ((smoothedSpeed * 6L) + (instant * 4L)) / 10L
                        lastReportAt = now
                        lastReportBytes = copied
                        val eta = if (totalBytes > 0L && smoothedSpeed > 0L) {
                            ((totalBytes - copied).coerceAtLeast(0L)) / smoothedSpeed
                        } else {
                            -1L
                        }
                        publishLiveMetrics(
                            DownloadLiveMetrics(
                                downloadId = downloadId,
                                bytesDownloaded = copied,
                                totalBytes = totalBytes,
                                speedBytesPerSec = smoothedSpeed,
                                etaSeconds = eta,
                                activeThreads = 1,
                                connectionModeNote = connectionModeNote
                            )
                        )
                        repository.updateDownloadProgress(downloadId, copied, totalBytes, DownloadStatus.DOWNLOADING, "", "")
                        DownloadNotificationHelper.showProgress(
                            context = context,
                            downloadId = downloadId,
                            fileName = fileName,
                            downloadedBytes = copied,
                            totalBytes = totalBytes,
                            speedBytesPerSec = smoothedSpeed,
                            etaSeconds = eta,
                            activeThreads = 1
                        )
                    }
                }
                out.flush()
            }
        }
    }

    // =========================================================================
    // HTTP PROBE & REDIRECT FOLLOWING
    // =========================================================================

    private fun probeUrl(
        url: String,
        referer: String,
        userAgent: String,
        cookieHeader: String
    ): ProbeInfo {
        var finalUrl = url
        var totalBytes = -1L
        var supportsRange = false
        var etag = ""
        var lastModified = ""
        var contentDisposition: String? = null
        var mimeType = "application/octet-stream"

        // Step 1: Try lightweight HEAD request first with fast probe timeouts.
        var headConn: HttpURLConnection? = null
        try {
            headConn = openFollowingRedirects(
                initialUrl = url,
                method = "HEAD",
                referer = referer,
                userAgent = userAgent,
                cookieHeader = cookieHeader,
                extraHeaders = emptyMap(),
                connectTimeoutMs = NoticeTimingPolicy.FAST_PROBE_CONNECT_TIMEOUT_MS,
                readTimeoutMs = NoticeTimingPolicy.FAST_PROBE_READ_TIMEOUT_MS
            )
            val code = headConn.responseCode
            if (code in 200..299) {
                finalUrl = headConn.url?.toString() ?: url
                totalBytes = headConn.contentLengthLong.takeIf { it > 0L } ?: -1L
                val acceptRanges = headConn.getHeaderField("Accept-Ranges").orEmpty()
                supportsRange = acceptRanges.contains("bytes", ignoreCase = true)
                etag = headConn.getHeaderField("ETag").orEmpty()
                lastModified = headConn.getHeaderField("Last-Modified").orEmpty()
                contentDisposition = headConn.getHeaderField("Content-Disposition")
                mimeType = headConn.contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() } ?: mimeType
            }
        } catch (_: Throwable) {
            // Some servers reject HEAD; fall through to Range 0-0 GET probe.
        } finally {
            SafeUtils.safeRun(TAG) { headConn?.disconnect() }
        }

        // Step 2: Confirm Range support and exact Content-Range total size via bytes=0-0 if needed.
        if (!supportsRange || totalBytes <= 0L) {
            var rangeConn: HttpURLConnection? = null
            try {
                rangeConn = openFollowingRedirects(
                    initialUrl = finalUrl,
                    method = "GET",
                    referer = referer,
                    userAgent = userAgent,
                    cookieHeader = cookieHeader,
                    extraHeaders = mapOf("Range" to "bytes=0-0"),
                    connectTimeoutMs = NoticeTimingPolicy.FAST_PROBE_CONNECT_TIMEOUT_MS,
                    readTimeoutMs = NoticeTimingPolicy.FAST_PROBE_READ_TIMEOUT_MS
                )
                val code = rangeConn.responseCode
                finalUrl = rangeConn.url?.toString() ?: finalUrl
                if (code == HttpURLConnection.HTTP_PARTIAL) {
                    supportsRange = true
                    val cr = rangeConn.getHeaderField("Content-Range").orEmpty()
                    val parsedTotal = Regex("""/\s*(\d+)$""").find(cr)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    if (parsedTotal != null && parsedTotal > 0L) {
                        totalBytes = parsedTotal
                    }
                } else if (code == HttpURLConnection.HTTP_OK) {
                    supportsRange = false
                    val cl = rangeConn.contentLengthLong
                    if (cl > 0L) totalBytes = cl
                }
                if (etag.isBlank()) etag = rangeConn.getHeaderField("ETag").orEmpty()
                if (lastModified.isBlank()) lastModified = rangeConn.getHeaderField("Last-Modified").orEmpty()
                if (contentDisposition.isNullOrBlank()) contentDisposition = rangeConn.getHeaderField("Content-Disposition")
                val ct = rangeConn.contentType?.substringBefore(';')?.trim()
                if (!ct.isNullOrBlank()) mimeType = ct
            } catch (_: Throwable) {
                // Leave probed defaults; single-stream GET will handle cleanly.
            } finally {
                SafeUtils.safeRun(TAG) { rangeConn?.disconnect() }
            }
        }

        return ProbeInfo(
            finalUrl = finalUrl,
            totalBytes = totalBytes,
            supportsRange = supportsRange,
            etag = etag,
            lastModified = lastModified,
            contentDisposition = contentDisposition,
            mimeType = mimeType
        )
    }

    internal fun shouldForwardCookieOnHop(initialUrl: String, targetUrl: String): Boolean {
        val initHost = com.example.core.PopupBlockerPolicy.canonicalSiteHost(initialUrl)
        val hopHost = com.example.core.PopupBlockerPolicy.canonicalSiteHost(targetUrl)
        if (initHost.isBlank() || hopHost.isBlank()) return false
        if (initHost == hopHost || hopHost.endsWith(".$initHost") || initHost.endsWith(".$hopHost")) {
            return true
        }
        return registrableSiteKey(initHost) == registrableSiteKey(hopHost)
    }

    private fun registrableSiteKey(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return host
        val secondLevel = parts[parts.size - 2]
        val tld = parts.last()
        val isCompoundTld = tld.length == 2 && secondLevel in setOf("co", "com", "org", "net", "gov", "edu", "ac")
        val takeCount = if (isCompoundTld && parts.size >= 3) 3 else 2
        return parts.takeLast(takeCount).joinToString(".")
    }

    private fun openFollowingRedirects(
        initialUrl: String,
        method: String,
        referer: String,
        userAgent: String,
        cookieHeader: String,
        extraHeaders: Map<String, String>,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS
    ): HttpURLConnection {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            val sendCookie = cookieHeader.isNotBlank() && shouldForwardCookieOnHop(initialUrl, currentUrl)
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                useCaches = false
                setRequestProperty("Connection", "keep-alive")
                setRequestProperty("Accept-Encoding", "identity")
                if (userAgent.isNotBlank()) setRequestProperty("User-Agent", userAgent)
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                if (sendCookie) setRequestProperty("Cookie", cookieHeader)
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect without Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            return conn
        }
        throw IOException("Too many redirects while downloading")
    }

    private fun entityValidatorChanged(
        oldEtag: String,
        oldLastModified: String,
        newEtag: String,
        newLastModified: String
    ): Boolean {
        if (oldEtag.isNotBlank() && newEtag.isNotBlank() && oldEtag != newEtag) return true
        if (oldLastModified.isNotBlank() && newLastModified.isNotBlank() && oldLastModified != newLastModified) return true
        return false
    }

    // =========================================================================
    // STORAGE, STAGING & PERSISTENCE HELPERS
    // =========================================================================

    private fun partsDir(context: Context): File = File(context.filesDir, "download_parts").apply { mkdirs() }
    private fun partFileFor(context: Context, downloadId: Long): File = File(partsDir(context), "dl_$downloadId.part")
    private fun stateFileFor(context: Context, downloadId: Long): File = File(partsDir(context), "dl_$downloadId.state.json")

    private fun cleanupPartialFiles(context: Context, downloadId: Long) {
        SafeUtils.safeRun(TAG) { partFileFor(context, downloadId).delete() }
        deleteStateFile(context, downloadId)
    }

    private fun deleteStateFile(context: Context, downloadId: Long) {
        SafeUtils.safeRun(TAG) { stateFileFor(context, downloadId).delete() }
    }

    private fun saveStateFile(context: Context, downloadId: Long, state: PersistedDownloadState) {
        SafeUtils.safeRun(TAG) {
            val segArr = JSONArray()
            state.segments.forEach { seg ->
                segArr.put(
                    JSONObject()
                        .put("i", seg.index)
                        .put("s", seg.startByte)
                        .put("e", seg.endByte)
                        .put("w", seg.writtenBytes)
                )
            }
            val json = JSONObject()
                .put("url", state.url)
                .put("finalUrl", state.finalUrl)
                .put("fileName", state.fileName)
                .put("mimeType", state.mimeType)
                .put("totalBytes", state.totalBytes)
                .put("etag", state.etag)
                .put("lastModified", state.lastModified)
                .put("referer", state.referer)
                .put("userAgent", state.userAgent)
                .put("cookieHeader", state.cookieHeader)
                .put("supportsRange", state.supportsRange)
                .put("expectedSha256", state.expectedSha256 ?: "")
                .put("segments", segArr)
            val target = stateFileFor(context, downloadId)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(json.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(json.toString())
                tmp.delete()
            }
        }
    }

    private fun loadStateFile(context: Context, downloadId: Long): PersistedDownloadState? {
        val file = stateFileFor(context, downloadId)
        if (!file.exists()) return null
        return SafeUtils.safeCall(TAG, null) {
            val obj = JSONObject(file.readText())
            val segArr = obj.optJSONArray("segments") ?: JSONArray()
            val segs = ArrayList<DownloadSegment>(segArr.length())
            for (i in 0 until segArr.length()) {
                val s = segArr.optJSONObject(i) ?: continue
                segs.add(
                    DownloadSegment(
                        index = s.optInt("i", i),
                        startByte = s.optLong("s", 0L),
                        endByte = s.optLong("e", 0L),
                        writtenBytes = s.optLong("w", 0L)
                    )
                )
            }
            PersistedDownloadState(
                url = obj.optString("url", ""),
                finalUrl = obj.optString("finalUrl", ""),
                fileName = obj.optString("fileName", ""),
                mimeType = obj.optString("mimeType", "application/octet-stream"),
                totalBytes = obj.optLong("totalBytes", -1L),
                etag = obj.optString("etag", ""),
                lastModified = obj.optString("lastModified", ""),
                referer = obj.optString("referer", ""),
                userAgent = obj.optString("userAgent", ""),
                cookieHeader = obj.optString("cookieHeader", ""),
                supportsRange = obj.optBoolean("supportsRange", false),
                expectedSha256 = obj.optString("expectedSha256", "").takeIf { it.isNotBlank() },
                segments = segs
            )
        }
    }

    private fun availableStorageBytes(context: Context): Long {
        return SafeUtils.safeCall(TAG, Long.MAX_VALUE) {
            val stat = StatFs(context.filesDir.absolutePath)
            val statAvailable = stat.availableBytes
            if (statAvailable > 0L) statAvailable else context.filesDir.usableSpace
        }
    }

    private fun publishPartFileToDownloads(
        context: Context,
        partFile: File,
        fileName: String,
        mimeType: String
    ): String {
        return SafeUtils.safeCall(TAG, "") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/LumaBrowser")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    val outStream = resolver.openOutputStream(uri)
                    if (outStream != null) {
                        outStream.use { out ->
                            FileInputStream(partFile).use { input ->
                                val buf = ByteArray(SINGLE_STREAM_BUFFER_BYTES)
                                while (true) {
                                    val r = input.read(buf)
                                    if (r <= 0) break
                                    out.write(buf, 0, r)
                                }
                                out.flush()
                            }
                        }
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        return@safeCall uri.toString()
                    }
                }
            }
            // Fallback for API 26-28 (or Robolectric JVM environment where MediaStore output stream is null)
            val dir = File(context.filesDir, "downloads").apply { mkdirs() }
            val target = File(dir, fileName)
            FileInputStream(partFile).use { input ->
                FileOutputStream(target).use { out ->
                    val buf = ByteArray(SINGLE_STREAM_BUFFER_BYTES)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                    }
                    out.flush()
                }
            }
            SafeUtils.safeCall(TAG, Uri.fromFile(target).toString()) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target).toString()
            }
        }
    }

    private fun publishLiveMetrics(metrics: DownloadLiveMetrics) {
        _liveMetrics.value = _liveMetrics.value + (metrics.downloadId to metrics)
    }

    private fun clearMetrics(downloadId: Long) {
        _liveMetrics.value = _liveMetrics.value - downloadId
    }
}
