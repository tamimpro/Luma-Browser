package com.example.core

import java.util.Locale

/**
 * Single source of truth for per-tab blocked tracker/ad counts.
 * Guarantees:
 * - Resets cleanly when a new document commits.
 * - Preserves count on same-document fragment (#hash) changes.
 * - Never decrements or goes backwards within a navigation.
 * - Deduplicates repeated notifications for the same blocked resource key.
 */
data class TabTrackerCountState(
    val navigationId: Long = 0L,
    val documentKey: String = "",
    val count: Int = 0,
    val seenKeys: Set<String> = emptySet()
)

object TabTrackerCounter {
    private const val MAX_SEEN_KEYS = 256

    fun canonicalDocumentKey(url: String): String {
        return UrlUtils.stripUserinfo(url.trim())
            .substringBefore('#')
            .trim()
            .lowercase(Locale.US)
    }

    fun onDocumentCommitted(
        current: TabTrackerCountState,
        navigationId: Long,
        committedUrl: String
    ): TabTrackerCountState {
        val nextKey = canonicalDocumentKey(committedUrl)
        if (nextKey.isBlank()) {
            return TabTrackerCountState(
                navigationId = navigationId,
                documentKey = "",
                count = 0,
                seenKeys = emptySet()
            )
        }
        val sameDocument = current.documentKey.isNotBlank() &&
            current.documentKey == nextKey &&
            current.navigationId == navigationId
        if (sameDocument) {
            return current
        }
        return TabTrackerCountState(
            navigationId = navigationId,
            documentKey = nextKey,
            count = 0,
            seenKeys = emptySet()
        )
    }

    fun recordBlocked(
        current: TabTrackerCountState,
        navigationId: Long,
        dedupeKey: String = ""
    ): TabTrackerCountState {
        if (navigationId != current.navigationId) return current
        val normalizedKey = dedupeKey.trim().lowercase(Locale.US)
        if (normalizedKey.isNotBlank() && normalizedKey in current.seenKeys) {
            return current
        }
        val nextSeen = if (normalizedKey.isNotBlank()) {
            if (current.seenKeys.size >= MAX_SEEN_KEYS) {
                current.seenKeys
            } else {
                current.seenKeys + normalizedKey
            }
        } else {
            current.seenKeys
        }
        return current.copy(
            count = current.count + 1,
            seenKeys = nextSeen
        )
    }
}
