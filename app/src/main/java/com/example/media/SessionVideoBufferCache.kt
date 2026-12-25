package com.example.media

import java.net.URI
import java.util.Locale

enum class VideoBufferNetworkStatus {
    ONLINE_PLAYING,
    OFFLINE_BUFFER_PLAYING,
    OFFLINE_WAITING_FOR_NETWORK,
    RECOVERED_ONLINE
}

data class MediaCacheKey(
    val profileId: String,
    val isPrivate: Boolean,
    val tabId: String,
    val mediaIdentity: String
) {
    val storageKey: String
        get() = "${if (isPrivate) "priv" else "norm"}|$profileId|$tabId|$mediaIdentity"
}

data class ByteRangeSegment(
    val startByte: Long,
    val endByteInclusive: Long,
    val bytes: ByteArray,
    val cachedAtMs: Long
) {
    val sizeBytes: Long get() = bytes.size.toLong()
    val isValid: Boolean get() = startByte >= 0L && endByteInclusive >= startByte &&
        bytes.size.toLong() == (endByteInclusive - startByte + 1L)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ByteRangeSegment) return false
        return startByte == other.startByte &&
            endByteInclusive == other.endByteInclusive &&
            cachedAtMs == other.cachedAtMs &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = startByte.hashCode()
        result = 31 * result + endByteInclusive.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + cachedAtMs.hashCode()
        return result
    }
}

data class CachedMediaEntry(
    val key: MediaCacheKey,
    val mimeType: String = "video/mp4",
    val isEncryptedDrm: Boolean = false,
    val isLiveStream: Boolean = false,
    val segments: MutableList<ByteRangeSegment> = mutableListOf(),
    var activePlaybackByte: Long = -1L,
    var protectedWindowBytes: Long = 8L * 1024L * 1024L,
    var currentTimeSec: Double = 0.0,
    var bufferedRangesSec: List<Pair<Double, Double>> = emptyList(),
    var isFullscreen: Boolean = false,
    var isPip: Boolean = false,
    var lastAccessMs: Long = 0L
) {
    val totalBytes: Long
        get() = segments.sumOf { it.sizeBytes }

    fun isSegmentProtected(seg: ByteRangeSegment): Boolean {
        if (activePlaybackByte < 0L) return false
        val protectEnd = activePlaybackByte + protectedWindowBytes
        return seg.endByteInclusive >= activePlaybackByte && seg.startByte <= protectEnd
    }
}

data class OfflineServeResult(
    val served: Boolean,
    val bytes: ByteArray? = null,
    val startByte: Long = 0L,
    val endByteInclusive: Long = -1L,
    val reason: String = ""
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OfflineServeResult) return false
        return served == other.served &&
            startByte == other.startByte &&
            endByteInclusive == other.endByteInclusive &&
            reason == other.reason &&
            ((bytes == null && other.bytes == null) || (bytes != null && other.bytes != null && bytes.contentEquals(other.bytes)))
    }

    override fun hashCode(): Int {
        var result = served.hashCode()
        result = 31 * result + (bytes?.contentHashCode() ?: 0)
        result = 31 * result + startByte.hashCode()
        result = 31 * result + endByteInclusive.hashCode()
        result = 31 * result + reason.hashCode()
        return result
    }
}

data class VideoBufferPlaybackState(
    val tabId: String = "",
    val mediaIdentity: String = "",
    val isOnline: Boolean = true,
    val currentTimeSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val bufferedEndSec: Double = 0.0,
    val bufferedRanges: List<Pair<Double, Double>> = emptyList(),
    val isPlaying: Boolean = false,
    val isFullscreen: Boolean = false,
    val isWaitingForNetwork: Boolean = false,
    val isDrmOrLiveLimited: Boolean = false,
    val status: VideoBufferNetworkStatus = VideoBufferNetworkStatus.ONLINE_PLAYING
) {
    fun canSeekWithinBuffer(targetSec: Double): Boolean {
        if (targetSec < 0.0) return false
        return bufferedRanges.any { (start, end) -> targetSec >= start - 0.1 && targetSec <= end + 0.1 }
    }

    val bannerText: String?
        get() = when (status) {
            VideoBufferNetworkStatus.OFFLINE_BUFFER_PLAYING -> "Offline: playing cached buffer"
            VideoBufferNetworkStatus.OFFLINE_WAITING_FOR_NETWORK -> "Waiting for network..."
            VideoBufferNetworkStatus.ONLINE_PLAYING,
            VideoBufferNetworkStatus.RECOVERED_ONLINE -> null
        }
}

/**
 * Session-only bounded LRU media range cache.
 * - Stores ONLY bytes already fetched for playback (no pre-downloading, no permanent disk library, no DRM bypass).
 * - Strictly isolates private tabs from normal tabs; cleared on private close, clear cache/site data, or process end.
 * - Protects the active playback range from eviction when enforcing memory caps or low-storage limits.
 */
class SessionVideoBufferCache(
    private val maxTotalBytes: Long = DEFAULT_MAX_BYTES,
    private val lowStorageBytesCap: Long = DEFAULT_LOW_STORAGE_CAP_BYTES,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val DEFAULT_MAX_BYTES = 48L * 1024L * 1024L
        const val DEFAULT_LOW_STORAGE_CAP_BYTES = 12L * 1024L * 1024L
        private const val VOLATILE_SEGMENT_EPSILON_SEC = 0.25

        private val EXPIRING_QUERY_KEYS = setOf(
            "expire", "expires", "exp", "sig", "signature", "lsig", "sparams",
            "key", "token", "hmac", "policy", "ei", "pot", "potc", "n", "rn", "rbuf", "cver"
        )

        /**
         * Normalizes expiring media URLs (including googlevideo.com playback URLs) into a stable
         * session-local media identity so cached bytes stay addressable offline without refetching
         * an expired signed URL. Keeps identifying parameters like video/itag/range context distinct.
         */
        fun normalizeMediaIdentity(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) return ""
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed.take(240)
            val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
            val path = uri.rawPath.orEmpty()
            val query = uri.rawQuery.orEmpty()
            val isGoogleVideo = host == "googlevideo.com" || host.endsWith(".googlevideo.com")
            if (query.isBlank()) return "$host$path"
            val kept = query.split("&")
                .mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    val k = if (idx >= 0) pair.substring(0, idx).lowercase(Locale.ROOT) else pair.lowercase(Locale.ROOT)
                    if (k.isBlank() || k in EXPIRING_QUERY_KEYS) return@mapNotNull null
                    if (isGoogleVideo && (k == "range" || k == "sq" || k == "lmt" || k == "cpn" || k == "id" || k == "itag" || k == "mime" || k == "clen")) {
                        pair
                    } else if (!isGoogleVideo && k != "range" && k != "bytestart" && k != "byteend") {
                        pair
                    } else {
                        null
                    }
                }
                .sorted()
            val baseHost = if (isGoogleVideo) "googlevideo.com" else host
            return if (kept.isEmpty()) "$baseHost$path" else "$baseHost$path?${kept.joinToString("&")}"
        }

        fun evaluateOfflinePlaybackState(
            previous: VideoBufferPlaybackState,
            isOnline: Boolean,
            currentTimeSec: Double,
            bufferedRanges: List<Pair<Double, Double>>,
            isPlaying: Boolean,
            isFullscreen: Boolean,
            isDrmOrLiveLimited: Boolean = false
        ): VideoBufferPlaybackState {
            val bufferedEnd = bufferedRanges.maxOfOrNull { it.second } ?: 0.0
            val hasRemainingBuffer = bufferedRanges.any { (start, end) ->
                currentTimeSec >= start - VOLATILE_SEGMENT_EPSILON_SEC &&
                    currentTimeSec < end - VOLATILE_SEGMENT_EPSILON_SEC
            }
            val nextStatus = when {
                isOnline && !previous.isOnline -> VideoBufferNetworkStatus.RECOVERED_ONLINE
                isOnline -> VideoBufferNetworkStatus.ONLINE_PLAYING
                hasRemainingBuffer -> VideoBufferNetworkStatus.OFFLINE_BUFFER_PLAYING
                else -> VideoBufferNetworkStatus.OFFLINE_WAITING_FOR_NETWORK
            }
            return VideoBufferPlaybackState(
                tabId = previous.tabId,
                mediaIdentity = previous.mediaIdentity,
                isOnline = isOnline,
                currentTimeSec = currentTimeSec,
                durationSec = previous.durationSec,
                bufferedEndSec = bufferedEnd,
                bufferedRanges = bufferedRanges,
                isPlaying = if (nextStatus == VideoBufferNetworkStatus.OFFLINE_WAITING_FOR_NETWORK) false else isPlaying,
                isFullscreen = isFullscreen,
                isWaitingForNetwork = nextStatus == VideoBufferNetworkStatus.OFFLINE_WAITING_FOR_NETWORK,
                isDrmOrLiveLimited = isDrmOrLiveLimited,
                status = nextStatus
            )
        }
    }

    private val entries = LinkedHashMap<String, CachedMediaEntry>(16, 0.75f, true)
    private var lowStorageMode = false
    private val lock = Any()

    fun setLowStorageMode(enabled: Boolean) {
        synchronized(lock) {
            lowStorageMode = enabled
            evictIfNeeded()
        }
    }

    fun effectiveCapBytes(): Long {
        return synchronized(lock) {
            if (lowStorageMode) minOf(maxTotalBytes, lowStorageBytesCap) else maxTotalBytes
        }
    }

    fun totalCachedBytes(): Long {
        return synchronized(lock) {
            entries.values.sumOf { it.totalBytes }
        }
    }

    fun entryCount(): Int {
        return synchronized(lock) { entries.size }
    }

    fun putSegment(
        key: MediaCacheKey,
        startByte: Long,
        bytes: ByteArray,
        mimeType: String = "video/mp4",
        isEncryptedDrm: Boolean = false,
        isLiveStream: Boolean = false,
        activePlaybackByte: Long = -1L
    ): Boolean {
        if (isEncryptedDrm || bytes.isEmpty() || startByte < 0L) return false
        val endByte = startByte + bytes.size.toLong() - 1L
        val seg = ByteRangeSegment(
            startByte = startByte,
            endByteInclusive = endByte,
            bytes = bytes.copyOf(),
            cachedAtMs = clockMs()
        )
        if (!seg.isValid) return false

        synchronized(lock) {
            val cap = if (lowStorageMode) minOf(maxTotalBytes, lowStorageBytesCap) else maxTotalBytes
            if (seg.sizeBytes > cap) return false
            val entry = entries.getOrPut(key.storageKey) {
                CachedMediaEntry(
                    key = key,
                    mimeType = mimeType,
                    isEncryptedDrm = false,
                    isLiveStream = isLiveStream,
                    activePlaybackByte = activePlaybackByte,
                    lastAccessMs = clockMs()
                )
            }
            if (activePlaybackByte >= 0L) {
                entry.activePlaybackByte = activePlaybackByte
            }
            entry.segments.removeAll { it.startByte == startByte && it.endByteInclusive == endByte }
            val needsSort = entry.segments.isNotEmpty() && entry.segments.last().startByte > seg.startByte
            entry.segments.add(seg)
            if (needsSort) {
                entry.segments.sortBy { it.startByte }
            }
            entry.lastAccessMs = clockMs()
            evictIfNeeded(protectedStorageKey = key.storageKey)
            return true
        }
    }

    fun updatePlaybackPosition(
        key: MediaCacheKey,
        currentTimeSec: Double,
        activePlaybackByte: Long = -1L,
        bufferedRangesSec: List<Pair<Double, Double>> = emptyList(),
        isFullscreen: Boolean = false,
        isPip: Boolean = false
    ) {
        synchronized(lock) {
            val entry = entries[key.storageKey] ?: return
            entry.currentTimeSec = currentTimeSec
            if (activePlaybackByte >= 0L) entry.activePlaybackByte = activePlaybackByte
            if (bufferedRangesSec.isNotEmpty()) entry.bufferedRangesSec = bufferedRangesSec
            entry.isFullscreen = isFullscreen
            entry.isPip = isPip
            entry.lastAccessMs = clockMs()
        }
    }

    fun getEntry(key: MediaCacheKey): CachedMediaEntry? {
        synchronized(lock) {
            return entries[key.storageKey]?.copy(
                segments = entries[key.storageKey]!!.segments.toMutableList()
            )
        }
    }

    fun resolveOfflineServe(
        requestKey: MediaCacheKey,
        startByte: Long,
        endByteInclusive: Long
    ): OfflineServeResult {
        if (startByte < 0L || endByteInclusive < startByte) {
            return OfflineServeResult(served = false, reason = "invalid_range")
        }
        synchronized(lock) {
            // Strict private isolation: lookup strictly by full storageKey including isPrivate, profileId, and tabId.
            val entry = entries[requestKey.storageKey]
                ?: return OfflineServeResult(served = false, reason = "cache_miss_or_isolated")
            val match = entry.segments.firstOrNull { seg ->
                startByte >= seg.startByte && endByteInclusive <= seg.endByteInclusive
            } ?: return OfflineServeResult(served = false, reason = "range_not_buffered")
            val offset = (startByte - match.startByte).toInt()
            val length = (endByteInclusive - startByte + 1L).toInt()
            entry.lastAccessMs = clockMs()
            return OfflineServeResult(
                served = true,
                bytes = match.bytes.copyOfRange(offset, offset + length),
                startByte = startByte,
                endByteInclusive = endByteInclusive,
                reason = "served_from_session_cache"
            )
        }
    }

    fun clearTab(tabId: String) {
        synchronized(lock) {
            entries.entries.removeAll { it.value.key.tabId == tabId }
        }
    }

    fun clearPrivate() {
        synchronized(lock) {
            entries.entries.removeAll { it.value.key.isPrivate }
        }
    }

    fun clearSession() {
        synchronized(lock) {
            entries.clear()
        }
    }

    /**
     * Releases cached media bytes under OS memory pressure without breaking active playback.
     * Non-aggressive trim activates the low-storage cap and evicts unprotected segments;
     * aggressive trim drops all non-protected entries and clears everything if still over cap.
     */
    fun trimForMemoryPressure(aggressive: Boolean) {
        synchronized(lock) {
            lowStorageMode = true
            if (aggressive) {
                entries.entries.removeAll { (_, entry) ->
                    entry.segments.none { entry.isSegmentProtected(it) }
                }
                entries.values.forEach { entry ->
                    entry.segments.removeAll { !entry.isSegmentProtected(it) }
                }
                entries.entries.removeAll { (_, entry) -> entry.segments.isEmpty() }
            }
            evictIfNeeded()
        }
    }

    private fun evictIfNeeded(protectedStorageKey: String? = null) {
        val cap = if (lowStorageMode) minOf(maxTotalBytes, lowStorageBytesCap) else maxTotalBytes
        var total = entries.values.sumOf { it.totalBytes }
        if (total <= cap) return

        // Pass 1: Evict oldest non-playing, non-protected entries first.
        val candidates = entries.entries
            .sortedBy { it.value.lastAccessMs }
            .map { it.key }
        for (storageKey in candidates) {
            if (total <= cap) break
            if (storageKey == protectedStorageKey) continue
            val entry = entries[storageKey] ?: continue
            val hasProtectedSeg = entry.segments.any { entry.isSegmentProtected(it) }
            if (!hasProtectedSeg) {
                total -= entry.totalBytes
                entries.remove(storageKey)
            }
        }
        if (total <= cap) return

        // Pass 2: Trim unprotected segments from oldest entries while preserving active playback range.
        for (storageKey in candidates) {
            if (total <= cap) break
            val entry = entries[storageKey] ?: continue
            val removable = entry.segments
                .filter { !entry.isSegmentProtected(it) }
                .sortedBy { it.cachedAtMs }
            for (seg in removable) {
                if (total <= cap) break
                entry.segments.remove(seg)
                total -= seg.sizeBytes
            }
            if (entry.segments.isEmpty()) {
                entries.remove(storageKey)
            }
        }
    }
}
