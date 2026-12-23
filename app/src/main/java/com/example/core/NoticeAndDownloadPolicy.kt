package com.example.core

/**
 * Timing, deduplication, banner merging, and ordering policies for transient
 * browser notices (popup blocked, download started) and the downloads list.
 * Kept pure Kotlin so all behaviors are deterministically unit-testable.
 */
object NoticeTimingPolicy {
    /** Auto-dismiss window for the transient "Popup blocked" banner. */
    const val POPUP_BLOCKED_AUTO_DISMISS_MS: Long = 3_000L

    /** Auto-dismiss window for the noticeable "Download started" banner (6-8s). */
    const val DOWNLOAD_STARTED_AUTO_DISMISS_MS: Long = 7_000L

    /** Window during which repeated taps on the same download URL deduplicate. */
    const val DUPLICATE_DOWNLOAD_WINDOW_MS: Long = 2_500L

    /** Fast connect/read timeouts for HEAD or bytes=0-0 capability probes. */
    const val FAST_PROBE_CONNECT_TIMEOUT_MS: Int = 3_500
    const val FAST_PROBE_READ_TIMEOUT_MS: Int = 4_000
}

/**
 * Represents a single merged transient popup-blocked notice for one tab.
 * Repeated blocks update [count], [latestHost], and [latestReason] in place
 * instead of stacking multiple banners.
 */
data class PopupBlockedBannerState(
    val tabId: String,
    val count: Int,
    val latestHost: String,
    val latestReason: String,
    val shownAtMs: Long,
    val generation: Long = 1L
) {
    val label: String
        get() = if (count <= 1) "Popup blocked" else "$count popups blocked"

    companion object {
        fun merge(
            existing: PopupBlockedBannerState?,
            tabId: String,
            sourceHost: String,
            reason: String,
            nowMs: Long
        ): PopupBlockedBannerState {
            val cleanHost = sourceHost.trim()
            val cleanReason = reason.trim().ifBlank { "Unrequested popup" }
            if (existing != null && existing.tabId == tabId) {
                return existing.copy(
                    count = existing.count + 1,
                    latestHost = cleanHost.ifBlank { existing.latestHost },
                    latestReason = cleanReason,
                    shownAtMs = nowMs,
                    generation = existing.generation + 1L
                )
            }
            return PopupBlockedBannerState(
                tabId = tabId,
                count = 1,
                latestHost = cleanHost,
                latestReason = cleanReason,
                shownAtMs = nowMs,
                generation = (existing?.generation ?: 0L) + 1L
            )
        }
    }
}

/**
 * Thread-safe duplicate-tap guard for downloads.
 * Tracks both currently in-flight downloads and recently started URLs within
 * [windowMs] so rapid double-taps return the existing download id instead of
 * spawning duplicate database rows or duplicate network streams.
 */
class DownloadDedupeTracker(
    private val windowMs: Long = NoticeTimingPolicy.DUPLICATE_DOWNLOAD_WINDOW_MS
) {
    private data class Entry(val downloadId: Long, val startedAtMs: Long, var active: Boolean)

    private val lock = Any()
    private val byKey = LinkedHashMap<String, Entry>()

    fun normalizeKey(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val hashIdx = trimmed.indexOf('#')
        return if (hashIdx > 0) trimmed.substring(0, hashIdx) else trimmed
    }

    /**
     * Returns an existing downloadId if [rawUrl] is already active or was started
     * within [windowMs]. Otherwise returns null.
     */
    fun findDuplicate(rawUrl: String, nowMs: Long = System.currentTimeMillis()): Long? {
        val key = normalizeKey(rawUrl)
        if (key.isEmpty()) return null
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            val entry = byKey[key] ?: return null
            if (entry.active || (nowMs - entry.startedAtMs) < windowMs) {
                return entry.downloadId
            }
            return null
        }
    }

    fun register(rawUrl: String, downloadId: Long, nowMs: Long = System.currentTimeMillis()) {
        val key = normalizeKey(rawUrl)
        if (key.isEmpty() || downloadId <= 0L) return
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            byKey[key] = Entry(downloadId = downloadId, startedAtMs = nowMs, active = true)
        }
    }

    fun markFinished(rawUrl: String, downloadId: Long, nowMs: Long = System.currentTimeMillis()) {
        val key = normalizeKey(rawUrl)
        if (key.isEmpty()) return
        synchronized(lock) {
            val entry = byKey[key]
            if (entry != null && entry.downloadId == downloadId) {
                entry.active = false
                if ((nowMs - entry.startedAtMs) >= windowMs) {
                    byKey.remove(key)
                }
            }
            pruneExpiredLocked(nowMs)
        }
    }

    fun clear() {
        synchronized(lock) { byKey.clear() }
    }

    private fun pruneExpiredLocked(nowMs: Long) {
        val it = byKey.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next().value
            if (!entry.active && (nowMs - entry.startedAtMs) >= windowMs) {
                it.remove()
            }
        }
    }
}

/**
 * Pure ordering helper for the Downloads list.
 * When a user taps the download-started notice or notification, the targeted
 * download is pinned at index 0 (the very top) while preserving relative order
 * of all remaining items.
 */
object DownloadOrderHelper {
    fun <T> prioritizeFocused(
        items: List<T>,
        focusDownloadId: Long?,
        idSelector: (T) -> Long
    ): List<T> {
        if (focusDownloadId == null || items.size <= 1) return items
        val focusIdx = items.indexOfFirst { idSelector(it) == focusDownloadId }
        if (focusIdx <= 0) return items
        val out = ArrayList<T>(items.size)
        out.add(items[focusIdx])
        for (i in items.indices) {
            if (i != focusIdx) out.add(items[i])
        }
        return out
    }
}
