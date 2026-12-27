package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.example.core.BlockedPopupReason
import com.example.core.BrowserSettings
import com.example.core.BrowserTab
import com.example.core.DohProvider
import com.example.core.ExternalAppDecision
import com.example.core.GoogleDomainPolicy
import com.example.core.LocalNetworkPolicy
import com.example.core.NavigationSecurityPolicy
import com.example.core.PageSecurityState
import com.example.core.PermissionDefaultMode
import com.example.core.PopupBlockerPolicy
import com.example.core.PopupDecision
import com.example.core.RedirectResolver
import com.example.core.SafeUtils
import com.example.core.SiteControlRule
import com.example.core.SmartBypassAction
import com.example.core.TabSessionPoolPolicy
import com.example.core.UnblockNavigationPolicy
import com.example.core.UrlUtils
import com.example.core.VideoRecoveryPolicy
import com.example.core.VideoRecoverySnapshot
import com.example.data.BrowserRepository
import com.example.data.SitePermissionType
import com.example.media.MediaPlaybackBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

interface SessionHostCallbacks {
    fun currentSettings(): BrowserSettings
    fun siteRuleForUrl(url: String): SiteControlRule?
    fun currentTab(tabId: String): BrowserTab?
    fun isActiveTab(tabId: String): Boolean
    fun onTabMetaUpdated(tabId: String, transform: (BrowserTab) -> BrowserTab)
    fun onNavigationStarted(tabId: String, pendingUrl: String) = Unit
    fun onPageCommitted(tabId: String, url: String)
    fun onNavigationStopped(tabId: String, success: Boolean) = Unit
    fun onTrackerOrAdBlocked(tabId: String, dedupeKey: String) = Unit
    fun onOpenNewTabFromSession(sourceTabId: String, session: GeckoSession, isPrivate: Boolean, url: String)
    fun onGeckoFullscreen(tabId: String, entered: Boolean)
    fun onVideoAspectReported(tabId: String, width: Int, height: Int)
    fun onScrollDelta(tabId: String, scrollY: Int)
    fun onShowContextMenu(request: ContextMenuRequest)
    fun onShowPrompt(prompt: WebPromptRequest)
    fun onShowFileUpload(request: FileUploadRequest)
    fun onShowSitePermission(request: SitePermissionRequest)
    fun onRequestAndroidPermissions(request: AndroidPermRequest)
    fun onShowToast(message: String)
    fun onDownloadResponse(response: WebResponse)
    fun onPopupBlocked(tabId: String, sourceHost: String, targetUrl: String, reason: BlockedPopupReason)
    fun onExternalAppBlocked(tabId: String, sourceHost: String, targetUri: String, displayTarget: String)
    fun onMediaPlaybackUpdated(
        tabId: String,
        title: String? = null,
        isPlaying: Boolean? = null,
        durationSec: Double? = null,
        positionSec: Double? = null,
        playbackRate: Float? = null,
        hasNext: Boolean? = null,
        hasPrevious: Boolean? = null,
        canSeek: Boolean? = null,
        deactivated: Boolean = false
    ) = Unit
    fun onRememberRedirectAdDomain(sourceHost: String, redirectHost: String) = Unit
    fun onFtpUrlRequested(tabId: String, url: String) = Unit
}

/**
 * Manages live GeckoSession instances per tab, keeping sessions alive across tab switches
 * and throttling inactive tabs.
 */
class TabSessionManager(
    private val context: Context,
    private val repository: BrowserRepository,
    private val scope: CoroutineScope,
    private val callbacks: SessionHostCallbacks
) {
    private data class AllowedNewSessionHint(
        val uri: String,
        val hasUserGesture: Boolean,
        val timestampMs: Long
    )

    private data class SlippedVideoRedirect(
        val sourceUrl: String,
        val sourceHost: String,
        val slippedHost: String,
        val playbackTimeSec: Double
    )

    private data class PendingVideoRestore(
        val url: String,
        val positionSec: Double,
        val wasPlaying: Boolean
    )

    private val sessions = mutableMapOf<String, GeckoSession>()
    private val mediaSessions = mutableMapOf<String, MediaSession>()
    private val allowHttpOnceHosts = mutableSetOf<String>()
    private val allowExternalOnceUris = mutableSetOf<String>()
    private val lastCapturedUrlByTab = mutableMapOf<String, String>()
    private val lastCommittedUrlByTab = mutableMapOf<String, String>()
    private val titleMatchedUrlByTab = mutableMapOf<String, String>()
    private val lastHistoryJobByTab = mutableMapOf<String, Job>()
    private val allowedNewSessionHintsByTab = mutableMapOf<String, AllowedNewSessionHint>()
    private val slippedVideoRedirectByTab = ConcurrentHashMap<String, SlippedVideoRedirect>()
    private val pendingVideoRestoreByTab = ConcurrentHashMap<String, PendingVideoRestore>()
    private val savedSessionStates = ConcurrentHashMap<String, GeckoSession.SessionState>()
    private val videoSnapshotsByTab = ConcurrentHashMap<String, VideoRecoverySnapshot>()
    private val osKilledTabIds = ConcurrentHashMap.newKeySet<String>()
    private val discardedTabIds = ConcurrentHashMap.newKeySet<String>()
    private val lastTouchedAtByTab = ConcurrentHashMap<String, Long>()
    private val recentAutoRestoresByTab = ConcurrentHashMap<String, List<Long>>()
    private val pendingSmartBypassByTab = ConcurrentHashMap<String, Runnable>()
    private val popupInitialCommittedByTab = mutableSetOf<String>()
    private val popupUserNavDepthByTab = mutableMapOf<String, Int>()
    private val pendingPopupUserNavByTab = mutableSetOf<String>()
    private val privateSessionPermissions = ConcurrentHashMap<Pair<String, SitePermissionType>, Boolean>()
    private val autoUnblockAttemptsByTab = ConcurrentHashMap<String, Int>()
    private val triedDohProvidersByTab = ConcurrentHashMap<String, MutableSet<DohProvider>>()
    private val unblockRetryActiveByTab = ConcurrentHashMap<String, Boolean>()
    private val pendingSeekFallbackByTab = ConcurrentHashMap<String, Runnable>()
    private val followedStubRedirectsByTab = ConcurrentHashMap<String, MutableSet<String>>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun clearPrivatePermissions() {
        privateSessionPermissions.clear()
    }

    fun getVideoSnapshot(tabId: String): VideoRecoverySnapshot? = videoSnapshotsByTab[tabId]

    fun saveVideoSnapshot(
        tabId: String,
        url: String,
        positionSec: Double? = null,
        durationSec: Double? = null,
        isPlaying: Boolean? = null
    ) {
        if (url.isBlank() || !UrlUtils.isHttpOrHttps(url)) return
        val merged = VideoRecoveryPolicy.mergeSnapshot(
            existing = videoSnapshotsByTab[tabId],
            tabId = tabId,
            url = url,
            positionSec = positionSec,
            durationSec = durationSec,
            isPlaying = isPlaying,
            nowMs = System.currentTimeMillis()
        )
        videoSnapshotsByTab[tabId] = merged
    }

    fun isSessionOpen(tabId: String): Boolean {
        val session = sessions[tabId] ?: return false
        return SafeUtils.safeCall("TabSessionManager", false) { session.isOpen }
    }

    fun isTabOsKilled(tabId: String): Boolean = osKilledTabIds.contains(tabId)

    fun recentAutoRestores(tabId: String): List<Long> = recentAutoRestoresByTab[tabId].orEmpty()

    fun cancelPendingSmartBypass(tabId: String) {
        pendingSmartBypassByTab.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
    }

    fun recreateAndRestoreTab(
        tab: BrowserTab,
        snapshot: VideoRecoverySnapshot? = videoSnapshotsByTab[tab.id]
    ): GeckoSession? {
        val now = System.currentTimeMillis()
        val updated = VideoRecoveryPolicy.recordAutoRestoreTimestamp(recentAutoRestoresByTab[tab.id].orEmpty(), now)
        recentAutoRestoresByTab[tab.id] = updated
        osKilledTabIds.remove(tab.id)

        val oldSession = sessions.remove(tab.id)
        mediaSessions.remove(tab.id)
        cancelPendingSmartBypass(tab.id)
        SafeUtils.safeRun("TabSessionManager") {
            oldSession?.close()
        }

        val restoreTargetUrl = snapshot?.url?.takeIf { UrlUtils.isHttpOrHttps(it) } ?: tab.url
        if (snapshot != null && (snapshot.hasRecoverablePosition || snapshot.wasPlaying)) {
            pendingVideoRestoreByTab[tab.id] = PendingVideoRestore(
                url = restoreTargetUrl,
                positionSec = snapshot.positionSec.coerceAtLeast(0.0),
                wasPlaying = snapshot.wasPlaying
            )
        }

        callbacks.onTabMetaUpdated(tab.id) { it.copy(hasCrashed = false, isLoading = true) }
        val newSession = getOrCreateSession(tab.copy(hasCrashed = false)) ?: return null
        val savedState = if (!tab.isPrivate) savedSessionStates[tab.id] else null
        SafeUtils.safeRun("TabSessionManager") {
            applyPolicyToSession(tab.id, tab.isPrivate, newSession, restoreTargetUrl)
            if (savedState != null) {
                newSession.restoreState(savedState)
            } else if (UrlUtils.isHttpOrHttps(restoreTargetUrl)) {
                newSession.loadUri(restoreTargetUrl)
            }
            newSession.setActive(callbacks.isActiveTab(tab.id))
            if (callbacks.isActiveTab(tab.id)) {
                newSession.setPriorityHint(GeckoSession.PRIORITY_HIGH)
            }
        }
        return newSession
    }

    fun getExistingSession(tabId: String): GeckoSession? = sessions[tabId]

    fun getOrCreateSession(tab: BrowserTab): GeckoSession? {
        sessions[tab.id]?.let { return it }
        val settings = callbacks.currentSettings()
        val runtime = GeckoEngineManager.getOrCreateRuntime(context, settings)
            ?: return null

        return SafeUtils.safeCall("TabSessionManager", null) {
            val siteRule = callbacks.siteRuleForUrl(tab.url)
            val useTp = GoogleDomainPolicy.shouldEnableTrackingProtection(
                urlOrHost = tab.url,
                globalPrivacy = settings.privacyLevel,
                siteRule = siteRule
            )
            val desktop = GoogleDomainPolicy.effectiveDesktopMode(tab.desktopMode, siteRule)
            val useDesktopUa = com.example.core.YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic(
                urlOrHost = tab.url,
                tabDesktopMode = desktop,
                siteRuleDesktopOverride = siteRule?.desktopMode
            )
            val sessionSettings = GeckoSessionSettings.Builder()
                .usePrivateMode(tab.isPrivate)
                .useTrackingProtection(useTp)
                .userAgentMode(
                    if (useDesktopUa) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                    else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                )
                .displayMode(GeckoSessionSettings.DISPLAY_MODE_BROWSER)
                .suspendMediaWhenInactive(!settings.backgroundPlayEnabled)
                .build()

            val session = GeckoSession(sessionSettings)
            wireDelegates(tab.id, tab.isPrivate, session)
            session.open(runtime)
            sessions[tab.id] = session
            lastTouchedAtByTab[tab.id] = System.currentTimeMillis()
            val wasDiscarded = discardedTabIds.remove(tab.id)
            if (wasDiscarded) {
                val savedState = if (!tab.isPrivate) savedSessionStates[tab.id] else null
                if (savedState != null) {
                    session.restoreState(savedState)
                } else if (UrlUtils.isHttpOrHttps(tab.url)) {
                    session.loadUri(tab.url)
                }
            }
            session
        }
    }

    fun attachPrecreatedSession(tab: BrowserTab, session: GeckoSession) {
        wireDelegates(tab.id, tab.isPrivate, session)
        sessions[tab.id] = session
        lastTouchedAtByTab[tab.id] = System.currentTimeMillis()
        discardedTabIds.remove(tab.id)
    }

    fun liveSessionCount(): Int = sessions.size

    fun isSessionDiscarded(tabId: String): Boolean = discardedTabIds.contains(tabId)

    /**
     * Safely discards an inactive GeckoSession to reclaim RAM while preserving its
     * savedSessionState, video snapshot, and preview thumbnail for seamless restore.
     */
    fun discardSession(tabId: String): Boolean {
        val session = sessions.remove(tabId) ?: return false
        mediaSessions.remove(tabId)
        discardedTabIds.add(tabId)
        pendingSeekFallbackByTab.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        cancelPendingSmartBypass(tabId)
        SafeUtils.safeRun("TabSessionManager") {
            session.setActive(false)
            session.close()
        }
        return true
    }

    /**
     * Enforces the LRU live-session cap across 30+ open tabs. Protects the active tab,
     * pinned tabs, and any tab currently playing media/audio.
     */
    fun trimInactiveSessions(
        tabs: List<BrowserTab>,
        activeTabId: String?,
        maxLive: Int = TabSessionPoolPolicy.MAX_LIVE_NORMAL_SESSIONS,
        allowPrivateDiscard: Boolean = false
    ): Int {
        val bridgeInfo = MediaPlaybackBridge.mediaInfo.value
        val protectedIds = buildSet {
            if (bridgeInfo.isPlaying && bridgeInfo.tabId.isNotBlank()) {
                add(bridgeInfo.tabId)
            }
            mediaSessions.keys.forEach { id ->
                if (bridgeInfo.tabId == id && bridgeInfo.isPlaying) {
                    add(id)
                }
            }
        }
        val effectiveTabs = tabs.map { t ->
            val touched = lastTouchedAtByTab[t.id]
            if (touched != null && touched > t.lastActiveAt) t.copy(lastActiveAt = touched) else t
        }
        val toDiscard = TabSessionPoolPolicy.selectTabsToDiscard(
            tabs = effectiveTabs,
            liveTabIds = sessions.keys.toSet(),
            activeTabId = activeTabId,
            protectedTabIds = protectedIds,
            maxLive = maxLive,
            allowPrivateDiscard = allowPrivateDiscard
        )
        var discardedCount = 0
        for (id in toDiscard) {
            if (discardSession(id)) discardedCount++
        }
        return discardedCount
    }

    fun cleanupOrphanThumbnails(openTabIds: Set<String>) {
        scope.launch(Dispatchers.IO) {
            SafeUtils.safeRun("TabSessionManager") {
                val dir = File(context.filesDir, "thumbnails")
                if (!dir.exists() || !dir.isDirectory) return@safeRun
                val files = dir.listFiles().orEmpty()
                val storedIds = files.mapNotNull { f ->
                    if (f.isFile && f.name.endsWith(".jpg")) f.name.removeSuffix(".jpg") else null
                }.toSet()
                val orphans = TabSessionPoolPolicy.orphanThumbnailIds(openTabIds, storedIds)
                for (id in orphans) {
                    val f = File(dir, "$id.jpg")
                    com.example.ui.screens.ThumbnailMemoryCache.evictByPath(f.absolutePath)
                    f.delete()
                }
            }
        }
    }

    fun setActiveTab(activeTabId: String?) {
        if (!activeTabId.isNullOrBlank()) {
            lastTouchedAtByTab[activeTabId] = System.currentTimeMillis()
        }
        sessions.forEach { (id, session) ->
            SafeUtils.safeRun("TabSessionManager") {
                val active = id == activeTabId
                session.setActive(active)
                session.setPriorityHint(
                    if (active) GeckoSession.PRIORITY_HIGH else GeckoSession.PRIORITY_DEFAULT
                )
            }
        }
        val bridgeInfo = MediaPlaybackBridge.mediaInfo.value
        val mediaOwnerTabId = TabSessionPoolPolicy.resolveMediaOwnerTabId(
            activeTabId = activeTabId,
            currentBridgeTabId = bridgeInfo.tabId,
            liveMediaTabIds = mediaSessions.keys.toSet(),
            isBridgePlaying = bridgeInfo.isPlaying
        )
        val targetMedia = mediaOwnerTabId?.let { mediaSessions[it] }
        if (targetMedia != null) {
            bindMediaCommands(targetMedia)
        } else if (bridgeInfo.tabId.isNotBlank() &&
            !bridgeInfo.isStandaloneOwner &&
            !bridgeInfo.isOfflineLocalOwner &&
            !mediaSessions.containsKey(bridgeInfo.tabId)
        ) {
            MediaPlaybackBridge.onPlayCommand = null
            MediaPlaybackBridge.onPauseCommand = null
            MediaPlaybackBridge.onStopCommand = null
            MediaPlaybackBridge.onNextCommand = null
            MediaPlaybackBridge.onPreviousCommand = null
            MediaPlaybackBridge.onOpenPlayerCommand = null
            MediaPlaybackBridge.onSeekToCommand = null
        }
    }

    private fun bindMediaCommands(mediaSession: MediaSession) {
        MediaPlaybackBridge.onPlayCommand = {
            mainHandler.post { SafeUtils.safeRun("TabSessionManager") { mediaSession.play() } }
        }
        MediaPlaybackBridge.onPauseCommand = {
            mainHandler.post { SafeUtils.safeRun("TabSessionManager") { mediaSession.pause() } }
        }
        MediaPlaybackBridge.onStopCommand = {
            mainHandler.post { SafeUtils.safeRun("TabSessionManager") { mediaSession.stop() } }
        }
        MediaPlaybackBridge.onNextCommand = {
            val activeId = MediaPlaybackBridge.mediaInfo.value.tabId
            if (activeId.isNotBlank()) {
                MediaPlaybackBridge.beginTrackTransition()
                mainHandler.post {
                    mediaNextTrack(activeId)
                }
            }
        }
        MediaPlaybackBridge.onPreviousCommand = {
            val activeId = MediaPlaybackBridge.mediaInfo.value.tabId
            if (activeId.isNotBlank()) {
                MediaPlaybackBridge.beginTrackTransition()
                mainHandler.post {
                    mediaPreviousTrack(activeId)
                }
            }
        }
        MediaPlaybackBridge.onOpenPlayerCommand = {
            mainHandler.post {
                SafeUtils.safeRun("TabSessionManager") {
                    GeckoEngineManager.sendVideoCommand("ytm_open_player")
                }
            }
        }
        MediaPlaybackBridge.onSeekToCommand = { positionSec ->
            val targetSec = positionSec.coerceAtLeast(0.0)
            mainHandler.post {
                SafeUtils.safeRun("TabSessionManager") {
                    mediaSession.seekTo(targetSec, false)
                }
            }
        }
        MediaPlaybackBridge.onDuckCommand = { factor ->
            mainHandler.post {
                SafeUtils.safeRun("TabSessionManager") {
                    GeckoEngineManager.sendVideoCommand("set_ducked", factor.coerceIn(0.05f, 1.0f).toDouble())
                }
            }
        }
        MediaPlaybackBridge.onUnduckCommand = {
            mainHandler.post {
                SafeUtils.safeRun("TabSessionManager") {
                    GeckoEngineManager.sendVideoCommand("unduck", 1.0)
                }
            }
        }
        MediaPlaybackBridge.onRecoverAudioCommand = { positionMs, wasPlaying ->
            mainHandler.post {
                SafeUtils.safeRun("TabSessionManager") {
                    val posSec = (positionMs.coerceAtLeast(0L)) / 1000.0
                    val sent = GeckoEngineManager.sendVideoCommand(
                        command = "recover_video",
                        value = posSec,
                        wasPlaying = wasPlaying
                    )
                    if (!sent && wasPlaying) {
                        mediaSession.play()
                    }
                }
            }
        }
    }

    fun loadUrl(tab: BrowserTab, rawUrl: String) {
        val session = getOrCreateSession(tab) ?: return
        SafeUtils.safeRun("TabSessionManager") {
            resetUnblockRetryState(tab.id)
            followedStubRedirectsByTab.remove(tab.id)
            val unwrapped = RedirectResolver.unwrapKnownRedirectUrl(rawUrl) ?: rawUrl
            val siteRule = callbacks.siteRuleForUrl(unwrapped)
            val desktop = GoogleDomainPolicy.effectiveDesktopMode(tab.desktopMode, siteRule)
            val normalized = prepareUrl(unwrapped, desktop)
            if (LocalNetworkPolicy.shouldBypassDoh(normalized)) {
                GeckoEngineManager.excludeHostFromDoh(normalized)
            } else {
                GeckoEngineManager.applyRememberedDohForUrl(normalized, callbacks.currentSettings())
            }
            if (LocalNetworkPolicy.shouldBypassHttpsOnly(normalized)) {
                GeckoEngineManager.setTemporaryHttpsOnlyBypass(true)
            }
            applyPolicyToSession(tab.id, tab.isPrivate, session, normalized, tabDesktopOverride = desktop)
            session.loadUri(normalized)
        }
    }

    private fun resetUnblockRetryState(tabId: String) {
        autoUnblockAttemptsByTab.remove(tabId)
        triedDohProvidersByTab.remove(tabId)
        unblockRetryActiveByTab.remove(tabId)
    }

    fun handleRedirectStubDetected(tabId: String, stubPageUrl: String, rawTargetUrl: String) {
        val session = sessions[tabId] ?: return
        val target = RedirectResolver.unwrapKnownRedirectUrl(rawTargetUrl) ?: rawTargetUrl.trim()
        val followed = followedStubRedirectsByTab.computeIfAbsent(tabId) {
            ConcurrentHashMap.newKeySet()
        }
        if (!RedirectResolver.canFollowRedirectStubTarget(stubPageUrl, target, followed)) {
            return
        }
        followed.add(target)
        mainHandler.post {
            SafeUtils.safeRun("TabSessionManager") {
                val tab = callbacks.currentTab(tabId)
                val siteRule = callbacks.siteRuleForUrl(target)
                val desktop = GoogleDomainPolicy.effectiveDesktopMode(tab?.desktopMode == true, siteRule)
                val normalized = prepareUrl(target, desktop)
                applyPolicyToSession(tabId, tab?.isPrivate == true, session, normalized, tabDesktopOverride = desktop)
                session.load(
                    GeckoSession.Loader()
                        .uri(normalized)
                        .flags(GeckoSession.LOAD_FLAGS_REPLACE_HISTORY)
                )
            }
        }
    }

    fun refreshPolicyForHost(hostOrUrl: String, reloadMatching: Boolean = true) {
        val canonicalTarget = GoogleDomainPolicy.canonicalControlHost(hostOrUrl)
        if (canonicalTarget.isBlank()) return
        sessions.forEach { (tabId, session) ->
            val tab = callbacks.currentTab(tabId) ?: return@forEach
            if (tab.isHomepage) return@forEach
            if (GoogleDomainPolicy.canonicalControlHost(tab.url) == canonicalTarget) {
                val siteRule = callbacks.siteRuleForUrl(tab.url)
                val desktop = GoogleDomainPolicy.effectiveDesktopMode(tab.desktopMode, siteRule)
                applyPolicyToSession(tabId, tab.isPrivate, session, tab.url, tabDesktopOverride = desktop)
                if (reloadMatching) {
                    SafeUtils.safeRun("TabSessionManager") { session.reload() }
                }
            }
        }
    }

    fun reload(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") { sessions[tabId]?.reload() }
    }

    fun stop(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") { sessions[tabId]?.stop() }
    }

    fun mediaPlay(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") {
            mediaSessions[tabId]?.play()
            GeckoEngineManager.sendVideoCommand("play")
        }
    }

    fun mediaPause(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") {
            mediaSessions[tabId]?.pause()
            GeckoEngineManager.sendVideoCommand("pause")
        }
    }

    fun notifyVideoCommandAck(command: String, handled: Boolean) {
        if (!handled) return
        if (command == "seek_to" || command == "seek_by") {
            pendingSeekFallbackByTab.values.forEach { mainHandler.removeCallbacks(it) }
            pendingSeekFallbackByTab.clear()
        }
    }

    private fun scheduleSeekFallback(tabId: String, targetSec: Double) {
        pendingSeekFallbackByTab.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        val fallback = Runnable {
            pendingSeekFallbackByTab.remove(tabId)
            SafeUtils.safeRun("TabSessionManager") {
                mediaSessions[tabId]?.seekTo(targetSec.coerceAtLeast(0.0), false)
            }
        }
        pendingSeekFallbackByTab[tabId] = fallback
        mainHandler.postDelayed(fallback, 240L)
    }

    fun mediaSeekTo(tabId: String, seconds: Double) {
        if (!seconds.isFinite() || seconds < 0.0) return
        SafeUtils.safeRun("TabSessionManager") {
            val sentToScript = GeckoEngineManager.sendVideoCommand("seek_to", seconds)
            if (!sentToScript) {
                mediaSessions[tabId]?.seekTo(seconds, false)
            } else {
                // If no frame confirms the seek within 240ms (e.g. restricted player), fall back cleanly to MediaSession.
                scheduleSeekFallback(tabId, seconds)
            }
        }
    }

    fun mediaSeekBy(tabId: String, deltaSeconds: Double, fallbackCurrentSec: Double) {
        if (!deltaSeconds.isFinite()) return
        SafeUtils.safeRun("TabSessionManager") {
            val target = (fallbackCurrentSec + deltaSeconds).coerceAtLeast(0.0)
            val sentToScript = GeckoEngineManager.sendVideoCommand("seek_by", deltaSeconds)
            if (!sentToScript) {
                mediaSessions[tabId]?.seekTo(target, false)
            } else {
                scheduleSeekFallback(tabId, target)
            }
        }
    }

    fun mediaNextTrack(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") {
            val tabUrl = callbacks.currentTab(tabId)?.url.orEmpty()
                .ifBlank { MediaPlaybackBridge.mediaInfo.value.pageUrl }
            val session = mediaSessions[tabId]
            if (com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(tabUrl) && session != null) {
                session.nextTrack()
                return@safeRun
            }
            val sent = GeckoEngineManager.sendVideoCommand("next_track")
            if (!sent) session?.nextTrack()
        }
    }

    fun mediaPreviousTrack(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") {
            val tabUrl = callbacks.currentTab(tabId)?.url.orEmpty()
                .ifBlank { MediaPlaybackBridge.mediaInfo.value.pageUrl }
            val session = mediaSessions[tabId]
            if (com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(tabUrl) && session != null) {
                session.previousTrack()
                return@safeRun
            }
            val sent = GeckoEngineManager.sendVideoCommand("prev_track")
            if (!sent) session?.previousTrack()
        }
    }

    fun goBack(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") {
            val slipped = slippedVideoRedirectByTab.remove(tabId)
            if (slipped != null) {
                if (PopupBlockerPolicy.rememberRedirectDomainForSite(slipped.sourceHost, slipped.slippedHost)) {
                    callbacks.onRememberRedirectAdDomain(slipped.sourceHost, slipped.slippedHost)
                }
                if (slipped.playbackTimeSec > 0.0) {
                    pendingVideoRestoreByTab[tabId] = PendingVideoRestore(
                        url = slipped.sourceUrl,
                        positionSec = slipped.playbackTimeSec,
                        wasPlaying = true
                    )
                }
                val session = sessions[tabId]
                val tab = callbacks.currentTab(tabId)
                if (session != null) {
                    if (tab?.canGoBack == true) {
                        session.goBack()
                    } else {
                        session.loadUri(slipped.sourceUrl)
                    }
                    return@safeRun
                }
            }
            val tab = callbacks.currentTab(tabId)
            if (tab?.isPopupTab == true) {
                val nextDepth = ((popupUserNavDepthByTab[tabId] ?: 0) - 1).coerceAtLeast(0)
                popupUserNavDepthByTab[tabId] = nextDepth
                callbacks.onTabMetaUpdated(tabId) { it.copy(hasPopupUserHistory = nextDepth > 0) }
            }
            sessions[tabId]?.goBack()
        }
    }

    fun allowExternalUriOnce(tab: BrowserTab?, uri: String) {
        val trimmed = uri.trim()
        if (trimmed.isBlank()) return
        SafeUtils.safeRun("TabSessionManager") {
            if (UrlUtils.isExternalScheme(trimmed)) {
                ExternalSchemeHandler.openExternalUri(context, trimmed, callbacks::onShowToast)
            } else if (tab != null) {
                allowExternalOnceUris.add(trimmed)
                loadUrl(tab, trimmed)
            }
        }
    }

    fun goForward(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") { sessions[tabId]?.goForward() }
    }

    fun setDesktopMode(tab: BrowserTab, desktop: Boolean) {
        val session = sessions[tab.id] ?: return
        SafeUtils.safeRun("TabSessionManager") {
            session.settings.userAgentOverride = null
            session.settings.userAgentMode = if (desktop) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            val currentUrl = tab.url
            if (UrlUtils.isYoutubeUrl(currentUrl)) {
                val switched = UrlUtils.applyYoutubeMobilePreference(currentUrl, desktop)
                session.loadUri(switched)
            } else {
                session.reload()
            }
        }
    }

    fun findInPage(tabId: String, query: String, forward: Boolean = true) {
        val session = sessions[tabId] ?: return
        SafeUtils.safeRun("TabSessionManager") {
            if (query.isBlank()) {
                session.finder.clear()
            } else {
                val flags = if (forward) 0 else GeckoSession.FINDER_FIND_BACKWARDS
                session.finder.find(query, flags)
            }
        }
    }

    fun clearFindInPage(tabId: String) {
        SafeUtils.safeRun("TabSessionManager") { sessions[tabId]?.finder?.clear() }
    }

    fun saveAsPdf(tab: BrowserTab) {
        val session = sessions[tab.id] ?: run {
            callbacks.onShowToast("Open a web page first to save as PDF.")
            return
        }
        SafeUtils.safeRun("TabSessionManager") {
            session.saveAsPdf().accept(
                { stream ->
                    if (stream != null) {
                        val name = UrlUtils.sanitizeFileName(tab.title.ifBlank { tab.host }, "application/pdf")
                        val pdfName = if (name.endsWith(".pdf", ignoreCase = true)) name else "$name.pdf"
                        DownloadStreamer.saveStreamAsFile(
                            context = context,
                            repository = repository,
                            scope = scope,
                            fileName = pdfName,
                            mimeType = "application/pdf",
                            sourceUrl = tab.url,
                            inputStream = stream,
                            onStatusMessage = callbacks::onShowToast
                        )
                    } else {
                        callbacks.onShowToast("Could not generate PDF for this page.")
                    }
                },
                { err ->
                    SafeUtils.safeLog("TabSessionManager", "saveAsPdf failed", err)
                    callbacks.onShowToast("Could not save PDF.")
                }
            )
        }
    }

    fun captureThumbnailIfAllowed(tab: BrowserTab, geckoView: GeckoView?, force: Boolean = false) {
        if (tab.isPrivate || tab.isHomepage || tab.isFtpPage || geckoView == null) return
        if (!force && lastCapturedUrlByTab[tab.id] == tab.url && !tab.thumbnailPath.isNullOrBlank()) return
        SafeUtils.safeRun("TabSessionManager") {
            geckoView.capturePixels().accept(
                { bitmap ->
                    if (bitmap != null && !bitmap.isRecycled) {
                        val capturedUrl = tab.url
                        scope.launch(Dispatchers.IO) {
                            val path = saveBitmapThumbnail(tab.id, bitmap)
                            if (path != null) {
                                lastCapturedUrlByTab[tab.id] = capturedUrl
                                callbacks.onTabMetaUpdated(tab.id) { it.copy(thumbnailPath = path) }
                            }
                        }
                    }
                },
                { _ -> }
            )
        }
    }

    fun closeSession(tabId: String) {
        val session = sessions.remove(tabId)
        mediaSessions.remove(tabId)
        if (MediaPlaybackBridge.mediaInfo.value.tabId == tabId) {
            MediaPlaybackBridge.onPlayCommand = null
            MediaPlaybackBridge.onPauseCommand = null
            MediaPlaybackBridge.onStopCommand = null
            MediaPlaybackBridge.onNextCommand = null
            MediaPlaybackBridge.onSeekToCommand = null
            MediaPlaybackBridge.stopService(context)
        }
        pendingSeekFallbackByTab.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        cancelPendingSmartBypass(tabId)
        lastCapturedUrlByTab.remove(tabId)
        lastCommittedUrlByTab.remove(tabId)
        titleMatchedUrlByTab.remove(tabId)
        lastHistoryJobByTab.remove(tabId)
        allowedNewSessionHintsByTab.remove(tabId)
        savedSessionStates.remove(tabId)
        videoSnapshotsByTab.remove(tabId)
        pendingVideoRestoreByTab.remove(tabId)
        osKilledTabIds.remove(tabId)
        discardedTabIds.remove(tabId)
        lastTouchedAtByTab.remove(tabId)
        recentAutoRestoresByTab.remove(tabId)
        popupInitialCommittedByTab.remove(tabId)
        popupUserNavDepthByTab.remove(tabId)
        pendingPopupUserNavByTab.remove(tabId)
        resetUnblockRetryState(tabId)
        followedStubRedirectsByTab.remove(tabId)
        SafeUtils.safeRun("TabSessionManager") {
            session?.close()
        }
        scope.launch(Dispatchers.IO) {
            SafeUtils.safeRun("TabSessionManager") {
                val thumbFile = File(context.filesDir, "thumbnails/$tabId.jpg")
                com.example.ui.screens.ThumbnailMemoryCache.evictByPath(thumbFile.absolutePath)
                thumbFile.delete()
            }
        }
    }

    fun closeAllSessions() {
        val keys = sessions.keys.toList()
        keys.forEach { closeSession(it) }
        MediaPlaybackBridge.stopService(context)
    }

    private fun saveBitmapThumbnail(tabId: String, bitmap: Bitmap): String? {
        return SafeUtils.safeCall("TabSessionManager", null) {
            val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val out = File(dir, "$tabId.jpg")
            val scaled = if (bitmap.width > 420) {
                val h = (bitmap.height * (420f / bitmap.width)).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, 420, h, true)
            } else {
                bitmap
            }
            FileOutputStream(out).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, fos)
            }
            if (scaled !== bitmap) scaled.recycle()
            out.absolutePath
        }
    }

    private fun prepareUrl(raw: String, desktopMode: Boolean): String {
        val stripped = UrlUtils.stripTrackingParams(raw)
        return UrlUtils.applyYoutubeMobilePreference(stripped, desktopMode)
    }

    private fun applyPolicyToSession(
        tabId: String,
        isPrivate: Boolean,
        session: GeckoSession,
        url: String,
        tabDesktopOverride: Boolean? = null
    ) {
        if (url.isBlank() || url.startsWith("data:") || url.startsWith("about:")) return
        SafeUtils.safeRun("TabSessionManager") {
            val settings = callbacks.currentSettings()
            val siteRule = callbacks.siteRuleForUrl(url)
            val tab = callbacks.currentTab(tabId)
            val desktop = tabDesktopOverride ?: GoogleDomainPolicy.effectiveDesktopMode(tab?.desktopMode == true, siteRule)
            val useDesktopUa = com.example.core.YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic(
                urlOrHost = url,
                tabDesktopMode = desktop,
                siteRuleDesktopOverride = siteRule?.desktopMode
            )
            val useTp = GoogleDomainPolicy.shouldEnableTrackingProtection(url, settings.privacyLevel, siteRule)
            val targetUaMode = if (useDesktopUa) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            if (session.settings.useTrackingProtection != useTp) {
                session.settings.useTrackingProtection = useTp
            }
            if (session.settings.userAgentOverride != null) {
                session.settings.userAgentOverride = null
            }
            if (session.settings.userAgentMode != targetUaMode) {
                session.settings.userAgentMode = targetUaMode
            }
            if (!isPrivate && siteRule != null && !siteRule.cookiesAllowed) {
                GeckoEngineManager.clearCookiesForHost(url)
            }
        }
    }

    private fun isDnsOrNetworkRecoverableError(code: Int): Boolean {
        return UnblockNavigationPolicy.isRecoverableBlockStyleError(code)
    }

    private fun trySmartPopupBypass(
        tabId: String,
        session: GeckoSession,
        sourcePageUrl: String,
        blockedTargetUrl: String
    ): Boolean {
        val lastTap = GeckoEngineManager.latestUserTapContext()
        val tapId = lastTap?.tapId ?: 0L
        val alreadyHonored = GeckoEngineManager.isTapDestinationHonored(tapId)
        val action = PopupBlockerPolicy.resolveSmartBypass(
            sourcePageUrl = sourcePageUrl,
            blockedTargetUrl = blockedTargetUrl,
            lastTap = lastTap,
            tapAlreadyHonored = alreadyHonored
        )
        if (action !is SmartBypassAction.NavigateToRememberedLink) return false
        cancelPendingSmartBypass(tabId)
        val runner = Runnable {
            pendingSmartBypassByTab.remove(tabId)
            if (tapId > 0L && GeckoEngineManager.isTapDestinationHonored(tapId)) {
                return@Runnable
            }
            if (tapId > 0L) {
                GeckoEngineManager.markTapDestinationHonored(tapId)
            }
            if (lastTap != null) {
                GeckoEngineManager.consumeUserTapContext(lastTap.timestampMs)
            }
            SafeUtils.safeRun("TabSessionManager") {
                val tab = callbacks.currentTab(tabId)
                val siteRule = callbacks.siteRuleForUrl(action.url)
                val desktop = GoogleDomainPolicy.effectiveDesktopMode(tab?.desktopMode == true, siteRule)
                applyPolicyToSession(tabId, tab?.isPrivate == true, session, action.url, tabDesktopOverride = desktop)
                session.load(
                    GeckoSession.Loader()
                        .uri(action.url)
                        .referrer(session)
                )
            }
        }
        if (tapId > 0L) {
            // Brief window so a legitimate <a target="_blank"> or button navigation arriving right
            // after a blocked ad popup cancels this fallback and opens cleanly once without double load.
            pendingSmartBypassByTab[tabId] = runner
            mainHandler.postDelayed(runner, 120L)
        } else {
            mainHandler.post(runner)
        }
        return true
    }

    private fun wireDelegates(tabId: String, isPrivate: Boolean, session: GeckoSession) {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                return SafeUtils.safeCall("TabSessionManager", GeckoResult.fromValue(AllowOrDeny.ALLOW)) {
                    val uri = request.uri
                    val settings = callbacks.currentSettings()
                    val tab = callbacks.currentTab(tabId)
                    val currentPageUrl = tab?.url.orEmpty().ifBlank { request.triggerUri.orEmpty() }
                    val sourceHost = PopupBlockerPolicy.canonicalSiteHost(currentPageUrl)

                    if (LocalNetworkPolicy.isFtpUrl(uri)) {
                        callbacks.onFtpUrlRequested(tabId, uri)
                        return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                    }

                    if (uri.startsWith("luma-allow-http://")) {
                        val actual = "http://" + uri.removePrefix("luma-allow-http://")
                        val rawHost = UrlUtils.extractRawHost(actual)
                        if (rawHost.isNotBlank()) {
                            allowHttpOnceHosts.add(rawHost)
                        }
                        GeckoEngineManager.setTemporaryHttpsOnlyBypass(true)
                        session.loadUri(actual)
                        return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                    }

                    if (uri.startsWith("luma-retry://")) {
                        val actual = android.net.Uri.decode(uri.removePrefix("luma-retry://"))
                        if (UrlUtils.isHttpOrHttps(actual)) {
                            resetUnblockRetryState(tabId)
                            GeckoEngineManager.clearRememberedDohProvider(actual)
                            session.load(
                                GeckoSession.Loader()
                                    .uri(actual)
                                    .flags(GeckoSession.LOAD_FLAGS_BYPASS_CACHE)
                            )
                        }
                        return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                    }

                    if (uri.startsWith("luma-native-dns://")) {
                        val actual = android.net.Uri.decode(uri.removePrefix("luma-native-dns://"))
                        if (UrlUtils.isHttpOrHttps(actual)) {
                            GeckoEngineManager.excludeHostFromDoh(actual)
                            val displayHost = UrlUtils.extractHost(actual).ifBlank { actual }
                            callbacks.onShowToast("Using device DNS for $displayHost once")
                            session.load(
                                GeckoSession.Loader()
                                    .uri(actual)
                                    .flags(GeckoSession.LOAD_FLAGS_BYPASS_CACHE)
                            )
                        }
                        return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                    }

                    // External app schemes (market://, intent://, custom schemes) and Play Store app redirects
                    if (PopupBlockerPolicy.isExternalOrStoreTarget(uri)) {
                        val allowedOnce = allowExternalOnceUris.remove(uri)
                        if (!allowedOnce) {
                            when (
                                val decision = PopupBlockerPolicy.evaluateExternalAppNavigation(
                                    sourcePageUrl = currentPageUrl,
                                    targetUri = uri,
                                    hasUserGesture = request.hasUserGesture,
                                    isRedirect = request.isRedirect,
                                    isDirectNavigation = request.isDirectNavigation,
                                    lastTap = GeckoEngineManager.latestUserTapContext()
                                )
                            ) {
                                is ExternalAppDecision.Block -> {
                                    callbacks.onPopupBlocked(tabId, sourceHost, uri, BlockedPopupReason.EXTERNAL_APP)
                                    val bypassed = trySmartPopupBypass(tabId, session, currentPageUrl, uri)
                                    if (!bypassed) {
                                        callbacks.onExternalAppBlocked(tabId, sourceHost, uri, decision.displayTarget)
                                    }
                                    return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                                }
                                ExternalAppDecision.Allow -> Unit
                            }
                        }
                        if (UrlUtils.isExternalScheme(uri)) {
                            ExternalSchemeHandler.openExternalUri(context, uri, callbacks::onShowToast)
                            return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }

                    // Unwrap known redirect wrappers (such as google.com/url) before loading so
                    // navigation goes straight to the clean destination without a dead 302 stub or extra history hop.
                    if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT &&
                        RedirectResolver.isKnownRedirectWrapperUrl(uri)
                    ) {
                        val unwrapped = RedirectResolver.unwrapKnownRedirectUrl(uri)
                        if (!unwrapped.isNullOrBlank() && unwrapped != uri) {
                            val siteRule = callbacks.siteRuleForUrl(unwrapped)
                            val desktop = GoogleDomainPolicy.effectiveDesktopMode(tab?.desktopMode == true, siteRule)
                            val normalized = prepareUrl(unwrapped, desktop)
                            applyPolicyToSession(tabId, isPrivate, session, normalized, desktop)
                            val loader = GeckoSession.Loader().uri(normalized)
                            if (request.isRedirect || RedirectResolver.isKnownRedirectWrapperUrl(currentPageUrl)) {
                                loader.flags(GeckoSession.LOAD_FLAGS_REPLACE_HISTORY)
                            }
                            session.load(loader)
                            return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }

                    // New-window requests (target=_blank / window.open)
                    if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                        val effectiveNewUri = RedirectResolver.unwrapKnownRedirectUrl(uri) ?: uri
                        val lastTap = GeckoEngineManager.latestUserTapContext()
                        val tapId = lastTap?.tapId ?: 0L
                        when (
                            val popupDecision = PopupBlockerPolicy.evaluateNewWindow(
                                sourcePageUrl = currentPageUrl,
                                targetUrl = effectiveNewUri,
                                hasUserGesture = request.hasUserGesture,
                                blockPopupsEnabled = settings.blockPopupsEnabled,
                                allowedSites = settings.popupAllowedSites,
                                lastTap = lastTap,
                                tapAlreadyHonored = GeckoEngineManager.isTapDestinationHonored(tapId)
                            )
                        ) {
                            is PopupDecision.Block -> {
                                callbacks.onPopupBlocked(tabId, sourceHost, uri, popupDecision.reason)
                                trySmartPopupBypass(tabId, session, currentPageUrl, uri)
                                return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                            }
                            PopupDecision.Allow -> {
                                cancelPendingSmartBypass(tabId)
                                if (tapId > 0L) {
                                    GeckoEngineManager.markTapDestinationHonored(tapId)
                                }
                                allowedNewSessionHintsByTab[tabId] = AllowedNewSessionHint(
                                    uri = uri,
                                    hasUserGesture = request.hasUserGesture,
                                    timestampMs = System.currentTimeMillis()
                                )
                            }
                        }
                    } else if (!GoogleDomainPolicy.isYoutubeHost(currentPageUrl) &&
                        !GoogleDomainPolicy.isYoutubeHost(uri)
                    ) {
                        // Block same-tab ad/popunder redirect hijacks on general websites
                        val latestTap = GeckoEngineManager.latestUserTapContext()
                        if (PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                                currentPageUrl = currentPageUrl,
                                targetUrl = uri,
                                isDirectNavigation = request.isDirectNavigation,
                                isRedirect = request.isRedirect,
                                blockPopupsEnabled = settings.blockPopupsEnabled,
                                allowedSites = settings.popupAllowedSites,
                                lastTap = latestTap
                            )
                        ) {
                            if (latestTap != null && latestTap.isVideoPlayerTap) {
                                val targetHost = PopupBlockerPolicy.canonicalSiteHost(uri)
                                if (sourceHost.isNotBlank() && targetHost.isNotBlank() &&
                                    PopupBlockerPolicy.rememberRedirectDomainForSite(sourceHost, targetHost)
                                ) {
                                    callbacks.onRememberRedirectAdDomain(sourceHost, targetHost)
                                }
                            }
                            callbacks.onPopupBlocked(tabId, sourceHost, uri, BlockedPopupReason.AD_DOMAIN)
                            trySmartPopupBypass(tabId, session, currentPageUrl, uri)
                            return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }

                    // A genuine allowed same-tab navigation supersedes any delayed smart-bypass fallback.
                    if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT && !request.isRedirect) {
                        cancelPendingSmartBypass(tabId)
                    }

                    // Track user-created navigation inside popup tabs (distinguished from automatic redirects)
                    if (tab?.isPopupTab == true &&
                        request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT &&
                        request.hasUserGesture &&
                        !request.isRedirect &&
                        tabId in popupInitialCommittedByTab
                    ) {
                        pendingPopupUserNavByTab.add(tabId)
                    }

                    val siteRule = callbacks.siteRuleForUrl(uri)
                    val desktop = GoogleDomainPolicy.effectiveDesktopMode(tab?.desktopMode == true, siteRule)
                    if (request.isDirectNavigation && UrlUtils.isYoutubeUrl(uri)) {
                        val preferred = UrlUtils.applyYoutubeMobilePreference(uri, desktop)
                        if (preferred != uri) {
                            applyPolicyToSession(tabId, isPrivate, session, preferred, desktop)
                            session.loadUri(preferred)
                            return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }
                    val host = UrlUtils.extractRawHost(uri)
                    val isLanOrLocal = LocalNetworkPolicy.shouldBypassHttpsOnly(uri)
                    if (isLanOrLocal) {
                        GeckoEngineManager.excludeHostFromDoh(uri)
                        GeckoEngineManager.setTemporaryHttpsOnlyBypass(true)
                    } else if (host in allowHttpOnceHosts) {
                        GeckoEngineManager.setTemporaryHttpsOnlyBypass(true)
                    } else {
                        GeckoEngineManager.setTemporaryHttpsOnlyBypass(false)
                        if (settings.httpsOnlyEnabled && uri.startsWith("http://")) {
                            val httpsAttempt = "https://" + uri.removePrefix("http://")
                            session.loadUri(httpsAttempt)
                            return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }
                    applyPolicyToSession(tabId, isPrivate, session, uri, desktop)
                    GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }
            }

            override fun onSubframeLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                return SafeUtils.safeCall("TabSessionManager", GeckoResult.fromValue(AllowOrDeny.ALLOW)) {
                    val uri = request.uri
                    val settings = callbacks.currentSettings()
                    val currentUrl = callbacks.currentTab(tabId)?.url.orEmpty()
                    val sourceHost = PopupBlockerPolicy.canonicalSiteHost(currentUrl)

                    if (PopupBlockerPolicy.isExternalOrStoreTarget(uri)) {
                        val display = PopupBlockerPolicy.describeExternalTarget(uri)
                        callbacks.onPopupBlocked(tabId, sourceHost, uri, BlockedPopupReason.EXTERNAL_APP)
                        callbacks.onExternalAppBlocked(tabId, sourceHost, uri, display)
                        return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    if (settings.blockPopupsEnabled &&
                        !GoogleDomainPolicy.isYoutubeHost(currentUrl) &&
                        !GoogleDomainPolicy.isYoutubeHost(uri) &&
                        !PopupBlockerPolicy.isSitePopupAllowed(currentUrl, settings.popupAllowedSites) &&
                        PopupBlockerPolicy.isBlockedAdOrPopupDomain(uri)
                    ) {
                        return@safeCall GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    val cleanUrl = url ?: return@safeRun
                    if (cleanUrl.startsWith("data:text/html") || cleanUrl == "about:blank") {
                        return@safeRun
                    }
                    val previousCommitted = lastCommittedUrlByTab[tabId]
                    val urlChanged = previousCommitted != cleanUrl
                    if (urlChanged) {
                        val recentTap = GeckoEngineManager.latestUserTapContext()
                        val now = System.currentTimeMillis()
                        if (!previousCommitted.isNullOrBlank() &&
                            UrlUtils.isHttpOrHttps(previousCommitted) &&
                            UrlUtils.isHttpOrHttps(cleanUrl) &&
                            !GoogleDomainPolicy.isYoutubeHost(previousCommitted) &&
                            !PopupBlockerPolicy.isSameSite(previousCommitted, cleanUrl) &&
                            !PopupBlockerPolicy.isTrustedAuthOrPaymentUrl(cleanUrl) &&
                            recentTap != null &&
                            recentTap.isVideoPlayerTap &&
                            (now - recentTap.timestampMs) in 0..3500L
                        ) {
                            val srcHost = PopupBlockerPolicy.canonicalSiteHost(previousCommitted)
                            val dstHost = PopupBlockerPolicy.canonicalSiteHost(cleanUrl)
                            if (srcHost.isNotBlank() && dstHost.isNotBlank()) {
                                slippedVideoRedirectByTab[tabId] = SlippedVideoRedirect(
                                    sourceUrl = previousCommitted,
                                    sourceHost = srcHost,
                                    slippedHost = dstHost,
                                    playbackTimeSec = recentTap.videoCurrentTimeSec
                                )
                            }
                        } else if (PopupBlockerPolicy.isSameSite(
                                slippedVideoRedirectByTab[tabId]?.sourceUrl.orEmpty(),
                                cleanUrl
                            )
                        ) {
                            slippedVideoRedirectByTab.remove(tabId)
                        }
                        lastCommittedUrlByTab[tabId] = cleanUrl
                        if (titleMatchedUrlByTab[tabId] != cleanUrl) {
                            titleMatchedUrlByTab.remove(tabId)
                        }
                    }
                    val currentTab = callbacks.currentTab(tabId)
                    if (currentTab?.isPopupTab == true) {
                        if (tabId !in popupInitialCommittedByTab) {
                            popupInitialCommittedByTab.add(tabId)
                        } else if (urlChanged && (pendingPopupUserNavByTab.remove(tabId) || hasUserGesture)) {
                            val nextDepth = (popupUserNavDepthByTab[tabId] ?: 0) + 1
                            popupUserNavDepthByTab[tabId] = nextDepth
                            callbacks.onTabMetaUpdated(tabId) { it.copy(hasPopupUserHistory = true) }
                        }
                    }
                    applyPolicyToSession(tabId, isPrivate, session, cleanUrl)
                    callbacks.onPageCommitted(tabId, cleanUrl)
                    if (!isPrivate &&
                        UrlUtils.isHttpOrHttps(cleanUrl) &&
                        !RedirectResolver.isKnownRedirectWrapperUrl(cleanUrl)
                    ) {
                        val safeTitle = if (titleMatchedUrlByTab[tabId] == cleanUrl) {
                            callbacks.currentTab(tabId)?.title?.takeIf { it.isNotBlank() }
                                ?: UrlUtils.extractHost(cleanUrl).ifBlank { cleanUrl }
                        } else {
                            UrlUtils.extractHost(cleanUrl).ifBlank { cleanUrl }
                        }
                        val prevJob = lastHistoryJobByTab[tabId]
                        lastHistoryJobByTab[tabId] = scope.launch(Dispatchers.IO) {
                            prevJob?.join()
                            repository.recordHistory(safeTitle, cleanUrl, isPrivate = false)
                        }
                    }
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                SafeUtils.safeRun("TabSessionManager") {
                    if (!canGoBack) {
                        popupUserNavDepthByTab[tabId] = 0
                    }
                    callbacks.onTabMetaUpdated(tabId) {
                        it.copy(
                            canGoBack = canGoBack,
                            hasPopupUserHistory = if (canGoBack) it.hasPopupUserHistory else false
                        )
                    }
                }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onTabMetaUpdated(tabId) { it.copy(canGoForward = canGoForward) }
                }
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                return SafeUtils.safeCall("TabSessionManager", GeckoResult.fromValue(null)) {
                    val settings = callbacks.currentSettings()
                    val parentTab = callbacks.currentTab(tabId)
                    val parentUrl = parentTab?.url.orEmpty()
                    val sourceHost = PopupBlockerPolicy.canonicalSiteHost(parentUrl)
                    val now = System.currentTimeMillis()
                    val hint = allowedNewSessionHintsByTab.remove(tabId)
                        ?.takeIf { (now - it.timestampMs) in 0..2000L && it.uri == uri }

                    if (hint == null) {
                        val lastTap = GeckoEngineManager.latestUserTapContext()
                        val recentTap = lastTap?.takeIf {
                            (now - it.timestampMs) in 0..PopupBlockerPolicy.USER_TAP_VALID_WINDOW_MS
                        }
                        // External app or Play Store targets triggered via window.open
                        if (PopupBlockerPolicy.isExternalOrStoreTarget(uri)) {
                            when (
                                val extDecision = PopupBlockerPolicy.evaluateExternalAppNavigation(
                                    sourcePageUrl = parentUrl,
                                    targetUri = uri,
                                    hasUserGesture = recentTap != null,
                                    isRedirect = false,
                                    isDirectNavigation = false,
                                    lastTap = lastTap,
                                    nowMs = now
                                )
                            ) {
                                is ExternalAppDecision.Block -> {
                                    callbacks.onPopupBlocked(tabId, sourceHost, uri, BlockedPopupReason.EXTERNAL_APP)
                                    val bypassed = trySmartPopupBypass(tabId, session, parentUrl, uri)
                                    if (!bypassed) {
                                        callbacks.onExternalAppBlocked(tabId, sourceHost, uri, extDecision.displayTarget)
                                    }
                                    return@safeCall GeckoResult.fromValue(null)
                                }
                                ExternalAppDecision.Allow -> Unit
                            }
                        }

                        val tapId = lastTap?.tapId ?: 0L
                        val popupDecision = PopupBlockerPolicy.evaluateNewWindow(
                            sourcePageUrl = parentUrl,
                            targetUrl = uri,
                            hasUserGesture = recentTap != null,
                            blockPopupsEnabled = settings.blockPopupsEnabled,
                            allowedSites = settings.popupAllowedSites,
                            lastTap = lastTap,
                            nowMs = now,
                            tapAlreadyHonored = GeckoEngineManager.isTapDestinationHonored(tapId)
                        )
                        if (popupDecision is PopupDecision.Block) {
                            callbacks.onPopupBlocked(tabId, sourceHost, uri, popupDecision.reason)
                            trySmartPopupBypass(tabId, session, parentUrl, uri)
                            return@safeCall GeckoResult.fromValue(null)
                        }
                        cancelPendingSmartBypass(tabId)
                        if (tapId > 0L) {
                            GeckoEngineManager.markTapDestinationHonored(tapId)
                        }
                    }

                    val siteRule = callbacks.siteRuleForUrl(uri)
                    val desktop = GoogleDomainPolicy.effectiveDesktopMode(parentTab?.desktopMode == true, siteRule)
                    val useDesktopUa = com.example.core.YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic(
                        urlOrHost = uri,
                        tabDesktopMode = desktop,
                        siteRuleDesktopOverride = siteRule?.desktopMode
                    )
                    val useTp = GoogleDomainPolicy.shouldEnableTrackingProtection(uri, settings.privacyLevel, siteRule)
                    val newSettings = GeckoSessionSettings.Builder()
                        .usePrivateMode(isPrivate)
                        .useTrackingProtection(useTp)
                        .userAgentMode(
                            if (useDesktopUa) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                            else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                        )
                        .displayMode(GeckoSessionSettings.DISPLAY_MODE_BROWSER)
                        .suspendMediaWhenInactive(false)
                        .build()
                    val child = GeckoSession(newSettings)
                    callbacks.onOpenNewTabFromSession(tabId, child, isPrivate, uri)
                    GeckoResult.fromValue(child)
                }
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String> {
                return SafeUtils.safeCall("TabSessionManager", GeckoResult.fromValue("")) {
                    val safeUri = uri ?: ""
                    val settings = callbacks.currentSettings()
                    val isRecoverable = isDnsOrNetworkRecoverableError(error.code)

                    // Bounded invisible automatic retry (max 2 auto retries) inside the same navigation
                    // so blocked sites open on the first user attempt without flashing an error page.
                    if (settings.dohProvider != DohProvider.OFF &&
                        isRecoverable &&
                        UrlUtils.isHttpOrHttps(safeUri)
                    ) {
                        val attemptsSoFar = autoUnblockAttemptsByTab[tabId] ?: 0
                        val tried = triedDohProvidersByTab.computeIfAbsent(tabId) {
                            ConcurrentHashMap.newKeySet()
                        }
                        val activeProvider = GeckoEngineManager.activeDohProvider(settings)
                        tried.add(activeProvider)
                        val plan = UnblockNavigationPolicy.planNextRetry(
                            url = safeUri,
                            errorCode = error.code,
                            attemptsSoFar = attemptsSoFar,
                            settings = settings,
                            triedProviders = tried,
                            dohWarmedUp = GeckoEngineManager.isDohWarmedUp
                        )
                        if (plan.shouldAutoRetry) {
                            autoUnblockAttemptsByTab[tabId] = plan.nextAttemptNumber
                            unblockRetryActiveByTab[tabId] = true
                            // Never cache a failed DoH provider for this host.
                            GeckoEngineManager.clearRememberedDohProvider(safeUri)
                            if (plan.nextProvider != null) {
                                tried.add(plan.nextProvider)
                                GeckoEngineManager.switchToDohProvider(plan.nextProvider, settings)
                            }
                            val targetUri = plan.useWwwVariantUrl ?: safeUri
                            callbacks.onTabMetaUpdated(tabId) {
                                it.copy(isLoading = true, progress = it.progress.coerceAtLeast(22))
                            }
                            mainHandler.postDelayed({
                                SafeUtils.safeRun("TabSessionManager") {
                                    session.load(
                                        GeckoSession.Loader()
                                            .uri(targetUri)
                                            .flags(
                                                GeckoSession.LOAD_FLAGS_BYPASS_CACHE or
                                                    GeckoSession.LOAD_FLAGS_REPLACE_HISTORY
                                            )
                                    )
                                }
                            }, plan.delayMs)
                            return@safeCall GeckoResult.fromValue("")
                        }
                    }

                    unblockRetryActiveByTab.remove(tabId)
                    if (isRecoverable && UrlUtils.isHttpOrHttps(safeUri)) {
                        GeckoEngineManager.clearRememberedDohProvider(safeUri)
                    }
                    val isSecurityError = error.category == WebRequestError.ERROR_CATEGORY_SECURITY ||
                        error.code == WebRequestError.ERROR_SECURITY_SSL ||
                        error.code == WebRequestError.ERROR_SECURITY_BAD_CERT ||
                        error.code == WebRequestError.ERROR_BAD_HSTS_CERT
                    if (safeUri.startsWith("http://") || safeUri.startsWith("https://")) {
                        callbacks.onPageCommitted(tabId, safeUri)
                    }
                    callbacks.onTabMetaUpdated(tabId) {
                        val isSecurityFailure = isSecurityError ||
                            error.code == WebRequestError.ERROR_HTTPS_ONLY ||
                            safeUri.startsWith("http://", ignoreCase = true)
                        it.copy(
                            pendingUrl = null,
                            isSecure = false,
                            certificateInfo = null,
                            hasMixedContentWarning = false,
                            securityState = if (isSecurityFailure) {
                                PageSecurityState.INSECURE_WARNING
                            } else {
                                PageSecurityState.LOADING_NEUTRAL
                            },
                            isLoading = false,
                            hasFirstPaint = true
                        )
                    }
                    val isHttpsOnly = error.code == WebRequestError.ERROR_HTTPS_ONLY
                    val httpFallback = when {
                        isSecurityError -> ""
                        safeUri.startsWith("https://") -> "luma-allow-http://" + safeUri.removePrefix("https://")
                        safeUri.startsWith("http://") -> "luma-allow-http://" + safeUri.removePrefix("http://")
                        else -> ""
                    }
                    val wwwVariant = if (!isSecurityError && UrlUtils.isHttpOrHttps(safeUri)) {
                        UrlUtils.toggleWwwVariant(safeUri)
                    } else {
                        null
                    }
                    val nativeDnsFallback = if (!isSecurityError &&
                        settings.dohProvider != DohProvider.OFF &&
                        isRecoverable &&
                        UrlUtils.isHttpOrHttps(safeUri)
                    ) {
                        "luma-native-dns://" + android.net.Uri.encode(safeUri)
                    } else {
                        null
                    }
                    val activeDohName = GeckoEngineManager.activeDohProvider(settings).displayName
                    val html = buildErrorDataUri(
                        url = safeUri,
                        error = error,
                        isHttpsOnly = isHttpsOnly,
                        httpFallbackUrl = httpFallback,
                        wwwVariantUrl = wwwVariant,
                        nativeDnsFallbackUrl = nativeDnsFallback,
                        dohEnabled = settings.dohProvider != DohProvider.OFF,
                        activeDohName = activeDohName
                    )
                    GeckoResult.fromValue(html)
                }
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                SafeUtils.safeRun("TabSessionManager") {
                    lastCapturedUrlByTab.remove(tabId)
                    applyPolicyToSession(tabId, isPrivate, session, url)
                    // Never advance committed URL, host, lock icon, certificate, or tracker count
                    // until Gecko actually commits navigation in onLocationChange.
                    callbacks.onNavigationStarted(tabId, url)
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onTabMetaUpdated(tabId) { it.copy(progress = progress) }
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                SafeUtils.safeRun("TabSessionManager") {
                    val currentUrl = callbacks.currentTab(tabId)?.url.orEmpty()
                    val wasUnblockRetry = unblockRetryActiveByTab[tabId] == true
                    if (success) {
                        val settings = callbacks.currentSettings()
                        if (wasUnblockRetry && settings.dohProvider != DohProvider.OFF && UrlUtils.isHttpOrHttps(currentUrl)) {
                            GeckoEngineManager.rememberWorkingDohProvider(
                                currentUrl,
                                GeckoEngineManager.activeDohProvider(settings)
                            )
                        }
                        resetUnblockRetryState(tabId)
                    } else if (wasUnblockRetry) {
                        // Auto-retry load is already scheduled in onLoadError; keep smooth loading bar.
                        return@safeRun
                    }
                    val pendingRestore = pendingVideoRestoreByTab[tabId]
                    if (success && pendingRestore != null &&
                        PopupBlockerPolicy.isSameSite(pendingRestore.url, currentUrl)
                    ) {
                        pendingVideoRestoreByTab.remove(tabId)
                        if (pendingRestore.positionSec > 0.0 || pendingRestore.wasPlaying) {
                            mainHandler.postDelayed({
                                val sent = GeckoEngineManager.sendVideoCommand(
                                    command = "restore_time",
                                    value = pendingRestore.positionSec.takeIf { it > 0.0 },
                                    wasPlaying = pendingRestore.wasPlaying
                                )
                                if (!sent) {
                                    val ms = mediaSessions[tabId]
                                    if (ms != null) {
                                        if (pendingRestore.positionSec > 0.0) {
                                            ms.seekTo(pendingRestore.positionSec, false)
                                        }
                                        if (pendingRestore.wasPlaying) ms.play() else ms.pause()
                                    }
                                }
                            }, 450L)
                        }
                    }
                    if (!isPrivate && currentUrl.isNotBlank()) {
                        val rule = callbacks.siteRuleForUrl(currentUrl)
                        if (rule != null && !rule.cookiesAllowed) {
                            GeckoEngineManager.clearCookiesForHost(currentUrl)
                        }
                    }
                    callbacks.onNavigationStopped(tabId, success)
                    GeckoEngineManager.setTemporaryHttpsOnlyBypass(false)
                }
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    val tab = callbacks.currentTab(tabId) ?: return@safeRun
                    val committedUrl = tab.url
                    if (committedUrl.isBlank()) return@safeRun
                    val certHost = securityInfo.host?.takeIf { it.isNotBlank() }
                        ?: UrlUtils.extractRawHost(committedUrl)
                    val certInfo = securityInfo.certificate?.let { x509 ->
                        NavigationSecurityPolicy.extractCertificateInfo(x509, certHost)
                    }
                    val mixedActiveLoaded = securityInfo.mixedModeActive ==
                        GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED
                    val updatedSec = NavigationSecurityPolicy.onSecurityChanged(
                        current = com.example.core.CommittedNavigationState(
                            committedUrl = committedUrl,
                            committedHost = UrlUtils.extractRawHost(committedUrl),
                            pendingUrl = tab.pendingUrl,
                            securityState = tab.securityState,
                            certificateInfo = tab.certificateInfo,
                            hasMixedContentWarning = tab.hasMixedContentWarning,
                            navigationId = tab.navigationId,
                            isLoading = tab.isLoading
                        ),
                        reportedHost = securityInfo.host,
                        isSecure = securityInfo.isSecure,
                        hasMixedActiveContent = mixedActiveLoaded,
                        certificateInfo = certInfo
                    )
                    callbacks.onTabMetaUpdated(tabId) {
                        it.copy(
                            isSecure = updatedSec.isSecure,
                            securityState = updatedSec.securityState,
                            certificateInfo = updatedSec.certificateInfo,
                            hasMixedContentWarning = updatedSec.hasMixedContentWarning
                        )
                    }
                }
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState
            ) {
                if (!isPrivate) {
                    savedSessionStates[tabId] = sessionState
                }
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                SafeUtils.safeRun("TabSessionManager") {
                    val clean = title?.trim()
                    if (!clean.isNullOrBlank()) {
                        val currentUrl = lastCommittedUrlByTab[tabId]
                            ?: callbacks.currentTab(tabId)?.url.orEmpty()
                        if (currentUrl.isNotBlank()) {
                            titleMatchedUrlByTab[tabId] = currentUrl
                        }
                        callbacks.onTabMetaUpdated(tabId) { it.copy(title = clean) }
                        if (!isPrivate && UrlUtils.isHttpOrHttps(currentUrl)) {
                            val prevJob = lastHistoryJobByTab[tabId]
                            lastHistoryJobByTab[tabId] = scope.launch(Dispatchers.IO) {
                                prevJob?.join()
                                repository.updateLatestHistoryTitle(currentUrl, clean)
                            }
                        }
                    }
                }
            }

            override fun onFirstContentfulPaint(session: GeckoSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onTabMetaUpdated(tabId) { it.copy(hasFirstPaint = true) }
                }
            }

            override fun onFirstComposite(session: GeckoSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onTabMetaUpdated(tabId) { it.copy(hasFirstPaint = true) }
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onGeckoFullscreen(tabId, fullScreen)
                }
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    val link = element.linkUri
                    val src = element.srcUri
                    if (!link.isNullOrBlank() || !src.isNullOrBlank()) {
                        callbacks.onShowContextMenu(
                            ContextMenuRequest(
                                tabId = tabId,
                                linkUrl = link,
                                imageUrl = src,
                                title = element.title ?: element.altText
                            )
                        )
                    }
                }
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onDownloadResponse(response)
                }
            }

            override fun onCrash(session: GeckoSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.currentTab(tabId)?.url?.let { saveVideoSnapshot(tabId, it) }
                    callbacks.onTabMetaUpdated(tabId) { it.copy(hasCrashed = true, isLoading = false) }
                }
            }

            override fun onKill(session: GeckoSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    osKilledTabIds.add(tabId)
                    callbacks.currentTab(tabId)?.url?.let { saveVideoSnapshot(tabId, it) }
                    callbacks.onTabMetaUpdated(tabId) { it.copy(hasCrashed = true, isLoading = false) }
                }
            }
        }

        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(
                session: GeckoSession,
                event: ContentBlocking.BlockEvent
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    val key = "gecko:${event.uri}:${event.antiTrackingCategory}"
                    callbacks.onTrackerOrAdBlocked(tabId, key)
                }
            }
        }

        session.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(
                session: GeckoSession,
                scrollX: Int,
                scrollY: Int
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    if (callbacks.isActiveTab(tabId)) {
                        callbacks.onScrollDelta(tabId, scrollY)
                    }
                }
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    val perms = permissions?.map { it }?.toTypedArray() ?: emptyArray()
                    if (perms.isEmpty()) {
                        callback.grant()
                        return@safeRun
                    }
                    callbacks.onRequestAndroidPermissions(
                        AndroidPermRequest(perms) { granted ->
                            SafeUtils.safeRun("TabSessionManager") {
                                if (granted) callback.grant() else callback.reject()
                            }
                        }
                    )
                }
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                return SafeUtils.safeCall(
                    "TabSessionManager",
                    GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                ) {
                    val result = GeckoResult<Int>()
                    when (perm.permission) {
                        GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> {
                            val allow = UrlUtils.isYoutubeUrl(perm.uri)
                            result.complete(
                                if (allow) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                            )
                        }
                        GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> {
                            result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                        }
                        GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> {
                            val host = UrlUtils.extractHost(perm.uri)
                            resolveOrPromptPermission(
                                host = host,
                                type = SitePermissionType.LOCATION,
                                title = "Location access",
                                permissionLabel = "share your location",
                                isPrivate = isPrivate
                            ) { allow ->
                                result.complete(
                                    if (allow) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                    else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                )
                            }
                        }
                        GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> {
                            val host = UrlUtils.extractHost(perm.uri)
                            resolveOrPromptPermission(
                                host = host,
                                type = SitePermissionType.NOTIFICATIONS,
                                title = "Notifications",
                                permissionLabel = "send notifications",
                                isPrivate = isPrivate
                            ) { allow ->
                                result.complete(
                                    if (allow) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                    else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                )
                            }
                        }
                        else -> {
                            result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT)
                        }
                    }
                    result
                }
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    if (!callbacks.currentSettings().webRtcEnabled) {
                        callbacks.onShowToast("Camera and microphone access blocked because WebRTC is off in Settings.")
                        callback.reject()
                        return@safeRun
                    }
                    val host = UrlUtils.extractHost(uri)
                    val wantsVideo = !video.isNullOrEmpty()
                    val wantsAudio = !audio.isNullOrEmpty()
                    val primaryType = if (wantsVideo) SitePermissionType.CAMERA else SitePermissionType.MICROPHONE
                    val needs = buildList {
                        if (wantsVideo) add("camera")
                        if (wantsAudio) add("microphone")
                    }.joinToString(" and ")

                    scope.launch {
                        val settings = callbacks.currentSettings()
                        val savedCamera = if (wantsVideo) {
                            lookupPermissionDecision(host, SitePermissionType.CAMERA, isPrivate)
                        } else null
                        val savedMic = if (wantsAudio) {
                            lookupPermissionDecision(host, SitePermissionType.MICROPHONE, isPrivate)
                        } else null

                        fun effectiveDecision(saved: Boolean?, type: SitePermissionType): PermissionDefaultMode {
                            return when (saved) {
                                true -> PermissionDefaultMode.ALLOW
                                false -> PermissionDefaultMode.BLOCK
                                null -> settings.permissionDefaultFor(type)
                            }
                        }

                        val camMode = if (wantsVideo) effectiveDecision(savedCamera, SitePermissionType.CAMERA) else null
                        val micMode = if (wantsAudio) effectiveDecision(savedMic, SitePermissionType.MICROPHONE) else null

                        if (camMode == PermissionDefaultMode.BLOCK || micMode == PermissionDefaultMode.BLOCK) {
                            SafeUtils.safeRun("TabSessionManager") { callback.reject() }
                            return@launch
                        }
                        if ((camMode == null || camMode == PermissionDefaultMode.ALLOW) &&
                            (micMode == null || micMode == PermissionDefaultMode.ALLOW)
                        ) {
                            SafeUtils.safeRun("TabSessionManager") {
                                callback.grant(video?.firstOrNull(), audio?.firstOrNull())
                            }
                            return@launch
                        }

                        callbacks.onShowSitePermission(
                            SitePermissionRequest(
                                title = "Media devices",
                                host = host,
                                permissionLabel = "use your $needs",
                                isPrivate = isPrivate
                            ) { allow, rememberChoice ->
                                if (rememberChoice) {
                                    scope.launch {
                                        if (wantsVideo) storePermissionDecision(host, SitePermissionType.CAMERA, allow, isPrivate)
                                        if (wantsAudio) storePermissionDecision(host, SitePermissionType.MICROPHONE, allow, isPrivate)
                                    }
                                }
                                SafeUtils.safeRun("TabSessionManager") {
                                    if (allow) {
                                        callback.grant(video?.firstOrNull(), audio?.firstOrNull())
                                    } else {
                                        callback.reject()
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onShowPrompt(
                        WebPromptRequest.Alert(
                            title = prompt.title ?: "Page Alert",
                            message = prompt.message ?: ""
                        ) { res.complete(prompt.dismiss()) }
                    )
                }
                return res
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onShowPrompt(
                        WebPromptRequest.Confirm(
                            title = prompt.title ?: "Confirm",
                            message = prompt.message ?: "",
                            positiveLabel = "OK",
                            negativeLabel = "Cancel"
                        ) { ok ->
                            val choice = if (ok) {
                                GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE
                            } else {
                                GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE
                            }
                            res.complete(prompt.confirm(choice))
                        }
                    )
                }
                return res
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onShowPrompt(
                        WebPromptRequest.TextInput(
                            title = prompt.title ?: "Input",
                            message = prompt.message ?: "",
                            defaultValue = prompt.defaultValue ?: ""
                        ) { value ->
                            if (value != null) res.complete(prompt.confirm(value))
                            else res.complete(prompt.dismiss())
                        }
                    )
                }
                return res
            }

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    val onlyPass = (prompt.authOptions.flags and GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0
                    callbacks.onShowPrompt(
                        WebPromptRequest.Auth(
                            title = prompt.title ?: "Authentication Required",
                            message = prompt.message ?: "",
                            defaultUsername = prompt.authOptions.username ?: "",
                            onlyPassword = onlyPass
                        ) { user, pass ->
                            if (pass != null) {
                                if (onlyPass) res.complete(prompt.confirm(pass))
                                else res.complete(prompt.confirm(user ?: "", pass))
                            } else {
                                res.complete(prompt.dismiss())
                            }
                        }
                    )
                }
                return res
            }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    val options = prompt.choices.map { c ->
                        WebPromptRequest.ChoiceOption(
                            id = c.id,
                            label = c.label,
                            selected = c.selected,
                            disabled = c.disabled,
                            isHeader = c.separator || (c.items != null)
                        )
                    }
                    val isMulti = prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE
                    callbacks.onShowPrompt(
                        WebPromptRequest.Choice(
                            title = prompt.title ?: "Choose Option",
                            multiple = isMulti,
                            options = options
                        ) { ids ->
                            if (ids != null) res.complete(prompt.confirm(ids))
                            else res.complete(prompt.dismiss())
                        }
                    )
                }
                return res
            }

            override fun onColorPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ColorPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onShowPrompt(
                        WebPromptRequest.ColorPick(
                            title = prompt.title ?: "Pick Color",
                            defaultColorHex = prompt.defaultValue ?: "#7B8BFF"
                        ) { hex ->
                            if (hex != null) res.complete(prompt.confirm(hex))
                            else res.complete(prompt.dismiss())
                        }
                    )
                }
                return res
            }

            override fun onDateTimePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.DateTimePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onShowPrompt(
                        WebPromptRequest.DateTimePick(
                            title = prompt.title ?: "Select Date or Time",
                            mode = prompt.type,
                            defaultValue = prompt.defaultValue ?: ""
                        ) { value ->
                            if (value != null) res.complete(prompt.confirm(value))
                            else res.complete(prompt.dismiss())
                        }
                    )
                }
                return res
            }

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.onShowPrompt(
                        WebPromptRequest.BeforeUnload { allowLeave ->
                            res.complete(
                                prompt.confirm(
                                    if (allowLeave) AllowOrDeny.ALLOW else AllowOrDeny.DENY
                                )
                            )
                        }
                    )
                }
                return res
            }

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                SafeUtils.safeRun("TabSessionManager") {
                    val multi = prompt.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE
                    val mimes = prompt.mimeTypes?.map { it }?.toTypedArray() ?: arrayOf("*/*")
                    callbacks.onShowFileUpload(
                        FileUploadRequest(
                            allowMultiple = multi,
                            mimeTypes = mimes,
                            onFilesChosen = { uris ->
                                SafeUtils.safeRun("TabSessionManager") {
                                    if (uris.isEmpty()) {
                                        res.complete(prompt.dismiss())
                                    } else {
                                        res.complete(prompt.confirm(context, uris.toTypedArray()))
                                    }
                                }
                            },
                            onCancelled = { res.complete(prompt.dismiss()) }
                        )
                    )
                }
                return res
            }
        }

        session.mediaSessionDelegate = object : MediaSession.Delegate {
            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    mediaSessions[tabId] = mediaSession
                    val cur = MediaPlaybackBridge.mediaInfo.value
                    val canTake = com.example.core.BackgroundPlaybackPolicy.shouldAllowMediaOwnerTakeover(
                        currentOwnerId = cur.tabId,
                        incomingOwnerId = tabId,
                        isCurrentPlaying = cur.isPlaying,
                        currentOwnerIsStandalone = cur.isStandaloneOwner,
                        incomingOwnerIsStandalone = false,
                        incomingExplicitPlay = false
                    )
                    if (canTake) {
                        bindMediaCommands(mediaSession)
                        val tab = callbacks.currentTab(tabId)
                        MediaPlaybackBridge.startOrUpdateService(
                            context,
                            cur.copy(
                                tabId = tabId,
                                title = tab?.title ?: "Media",
                                artist = tab?.host ?: "LumaBrowser",
                                isActive = true,
                                isPlaying = true,
                                isStandaloneOwner = false
                            )
                        )
                    }
                    val tab = callbacks.currentTab(tabId)
                    callbacks.onMediaPlaybackUpdated(
                        tabId = tabId,
                        title = tab?.title,
                        isPlaying = true
                    )
                }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    if (mediaSessions[tabId] !== mediaSession) return@safeRun
                    mediaSessions.remove(tabId)
                    if (MediaPlaybackBridge.mediaInfo.value.tabId == tabId &&
                        !MediaPlaybackBridge.isTransitioningTrack
                    ) {
                        MediaPlaybackBridge.stopService(context)
                    }
                    callbacks.onMediaPlaybackUpdated(tabId = tabId, isPlaying = false, deactivated = true)
                }
            }

            override fun onMetadata(
                session: GeckoSession,
                mediaSession: MediaSession,
                meta: MediaSession.Metadata
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    mediaSessions[tabId] = mediaSession
                    val tab = callbacks.currentTab(tabId)
                    val title = com.example.core.LumaBrandPolicy.resolveMediaNotificationTitle(
                        meta.title?.takeIf { it.isNotBlank() } ?: tab?.title,
                        tab?.host
                    )
                    val artist = com.example.core.LumaBrandPolicy.resolveMediaNotificationSubtitle(
                        meta.artist?.takeIf { it.isNotBlank() } ?: tab?.host,
                        tab?.host
                    )
                    val cur = MediaPlaybackBridge.mediaInfo.value
                    val canTake = com.example.core.BackgroundPlaybackPolicy.shouldAllowMediaOwnerTakeover(
                        currentOwnerId = cur.tabId,
                        incomingOwnerId = tabId,
                        isCurrentPlaying = cur.isPlaying,
                        currentOwnerIsStandalone = cur.isStandaloneOwner,
                        incomingOwnerIsStandalone = false,
                        incomingExplicitPlay = false
                    )
                    if (canTake) {
                        bindMediaCommands(mediaSession)
                        MediaPlaybackBridge.startOrUpdateService(
                            context,
                            cur.copy(
                                tabId = tabId,
                                title = title,
                                artist = artist,
                                isActive = true,
                                isStandaloneOwner = false
                            )
                        )
                    }
                    callbacks.onMediaPlaybackUpdated(tabId = tabId, title = title)
                }
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    mediaSessions[tabId] = mediaSession
                    callbacks.currentTab(tabId)?.url?.let { saveVideoSnapshot(tabId, it, isPlaying = true) }
                    val cur = MediaPlaybackBridge.mediaInfo.value
                    val canTake = com.example.core.BackgroundPlaybackPolicy.shouldAllowMediaOwnerTakeover(
                        currentOwnerId = cur.tabId,
                        incomingOwnerId = tabId,
                        isCurrentPlaying = cur.isPlaying,
                        currentOwnerIsStandalone = cur.isStandaloneOwner,
                        incomingOwnerIsStandalone = false,
                        incomingExplicitPlay = true
                    )
                    if (canTake) {
                        bindMediaCommands(mediaSession)
                        MediaPlaybackBridge.startOrUpdateService(
                            context,
                            cur.copy(
                                tabId = tabId,
                                isPlaying = true,
                                isActive = true,
                                isStandaloneOwner = false
                            )
                        )
                    }
                    callbacks.onMediaPlaybackUpdated(tabId = tabId, isPlaying = true)
                }
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    mediaSessions[tabId] = mediaSession
                    callbacks.currentTab(tabId)?.url?.let { saveVideoSnapshot(tabId, it, isPlaying = false) }
                    if (MediaPlaybackBridge.mediaInfo.value.tabId == tabId) {
                        bindMediaCommands(mediaSession)
                        MediaPlaybackBridge.startOrUpdateService(
                            context,
                            MediaPlaybackBridge.mediaInfo.value.copy(tabId = tabId, isPlaying = false, isActive = true)
                        )
                    }
                    callbacks.onMediaPlaybackUpdated(tabId = tabId, isPlaying = false)
                }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("TabSessionManager") {
                    callbacks.currentTab(tabId)?.url?.let { saveVideoSnapshot(tabId, it, isPlaying = false) }
                    if (MediaPlaybackBridge.mediaInfo.value.tabId == tabId) {
                        MediaPlaybackBridge.stopService(context)
                    }
                    callbacks.onMediaPlaybackUpdated(tabId = tabId, isPlaying = false, deactivated = true)
                }
            }

            override fun onPositionState(
                session: GeckoSession,
                mediaSession: MediaSession,
                state: MediaSession.PositionState
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    val dur = state.duration.takeIf { it.isFinite() && it > 0.0 }
                    val pos = state.position.takeIf { it.isFinite() && it >= 0.0 }
                    val rate = state.playbackRate.toFloat().takeIf { it.isFinite() && it > 0f }
                    callbacks.currentTab(tabId)?.url?.let {
                        saveVideoSnapshot(tabId, it, positionSec = pos, durationSec = dur)
                    }
                    if (MediaPlaybackBridge.mediaInfo.value.tabId == tabId) {
                        val curInfo = MediaPlaybackBridge.mediaInfo.value
                        MediaPlaybackBridge.startOrUpdateService(
                            context,
                            curInfo.copy(
                                positionMs = pos?.let { (it * 1000.0).toLong() } ?: curInfo.positionMs,
                                durationMs = dur?.let { (it * 1000.0).toLong() } ?: curInfo.durationMs,
                                playbackRate = rate ?: curInfo.playbackRate,
                                canSeek = if (dur != null) dur > 0.0 else curInfo.canSeek
                            )
                        )
                    }
                    callbacks.onMediaPlaybackUpdated(
                        tabId = tabId,
                        durationSec = dur,
                        positionSec = pos,
                        playbackRate = rate,
                        canSeek = dur != null && dur > 0.0
                    )
                }
            }

            override fun onFeatures(
                session: GeckoSession,
                mediaSession: MediaSession,
                features: Long
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    val hasNext = (features and MediaSession.Feature.NEXT_TRACK) != 0L
                    val hasPrev = (features and MediaSession.Feature.PREVIOUS_TRACK) != 0L
                    val canSeek = (features and MediaSession.Feature.SEEK_TO) != 0L
                    if (MediaPlaybackBridge.mediaInfo.value.tabId == tabId) {
                        val curInfo = MediaPlaybackBridge.mediaInfo.value
                        MediaPlaybackBridge.startOrUpdateService(
                            context,
                            curInfo.copy(canSeek = canSeek || curInfo.durationMs > 0L)
                        )
                    }
                    callbacks.onMediaPlaybackUpdated(
                        tabId = tabId,
                        hasNext = hasNext,
                        hasPrevious = hasPrev,
                        canSeek = canSeek
                    )
                }
            }

            override fun onFullscreen(
                session: GeckoSession,
                mediaSession: MediaSession,
                enabled: Boolean,
                meta: MediaSession.ElementMetadata?
            ) {
                SafeUtils.safeRun("TabSessionManager") {
                    if (meta != null && meta.width > 0 && meta.height > 0) {
                        callbacks.onVideoAspectReported(tabId, meta.width.toInt(), meta.height.toInt())
                    }
                }
            }
        }
    }

    private suspend fun lookupPermissionDecision(
        host: String,
        type: SitePermissionType,
        isPrivate: Boolean
    ): Boolean? {
        if (host.isBlank()) return null
        return if (isPrivate) {
            privateSessionPermissions[host.lowercase() to type]
        } else {
            withContext(Dispatchers.IO) { repository.getSitePermission(host, type) }
        }
    }

    private suspend fun storePermissionDecision(
        host: String,
        type: SitePermissionType,
        granted: Boolean,
        isPrivate: Boolean
    ) {
        if (host.isBlank()) return
        if (isPrivate) {
            privateSessionPermissions[host.lowercase() to type] = granted
        } else {
            withContext(Dispatchers.IO) {
                repository.setSitePermission(host, type, granted, isPrivate = false)
            }
        }
    }

    private fun resolveOrPromptPermission(
        host: String,
        type: SitePermissionType,
        title: String,
        permissionLabel: String,
        isPrivate: Boolean,
        onResolved: (Boolean) -> Unit
    ) {
        scope.launch {
            val saved = lookupPermissionDecision(host, type, isPrivate)
            if (saved != null) {
                SafeUtils.safeRun("TabSessionManager") { onResolved(saved) }
                return@launch
            }
            when (callbacks.currentSettings().permissionDefaultFor(type)) {
                PermissionDefaultMode.ALLOW -> {
                    SafeUtils.safeRun("TabSessionManager") { onResolved(true) }
                    return@launch
                }
                PermissionDefaultMode.BLOCK -> {
                    SafeUtils.safeRun("TabSessionManager") { onResolved(false) }
                    return@launch
                }
                PermissionDefaultMode.ASK -> Unit
            }
            callbacks.onShowSitePermission(
                SitePermissionRequest(
                    title = title,
                    host = host,
                    permissionLabel = permissionLabel,
                    isPrivate = isPrivate
                ) { allow, rememberChoice ->
                    if (rememberChoice) {
                        scope.launch { storePermissionDecision(host, type, allow, isPrivate) }
                    }
                    SafeUtils.safeRun("TabSessionManager") { onResolved(allow) }
                }
            )
        }
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun buildErrorDataUri(
        url: String,
        error: WebRequestError,
        isHttpsOnly: Boolean,
        httpFallbackUrl: String,
        wwwVariantUrl: String?,
        nativeDnsFallbackUrl: String?,
        dohEnabled: Boolean,
        activeDohName: String
    ): String {
        val host = UrlUtils.extractHost(url).ifBlank { url }
        val safeHost = escapeHtml(host)
        val safeUrl = escapeHtml(url)
        val retryHref = if (UrlUtils.isHttpOrHttps(url)) {
            "luma-retry://" + android.net.Uri.encode(url)
        } else {
            safeUrl
        }
        val isCertOrSecurityError = error.category == WebRequestError.ERROR_CATEGORY_SECURITY ||
            error.code == WebRequestError.ERROR_SECURITY_SSL ||
            error.code == WebRequestError.ERROR_SECURITY_BAD_CERT ||
            error.code == WebRequestError.ERROR_BAD_HSTS_CERT
        val certReport = if (isCertOrSecurityError) {
            NavigationSecurityPolicy.classifyCertificateError(
                errorCode = error.code,
                url = url,
                certificate = error.certificate
            )
        } else {
            null
        }
        val (heading, explanation) = when {
            certReport != null -> {
                certReport.title to certReport.detail
            }
            error.code == WebRequestError.ERROR_OFFLINE -> {
                "You are offline" to
                    "Your device has no active internet connection. Check Wi-Fi or mobile data and try again."
            }
            error.code == WebRequestError.ERROR_UNKNOWN_HOST -> {
                val dnsNote = if (dohEnabled) {
                    "Encrypted DNS (DoH: $activeDohName and backup DoH) failed to resolve $safeHost. LumaBrowser did NOT silently fall back to your ISP's DNS. Check the address for typos or retry later."
                } else {
                    "LumaBrowser could not resolve $safeHost using your DNS settings. Check the address for typos or enable DNS-over-HTTPS in Settings."
                }
                "Encrypted DNS lookup failed" to dnsNote
            }
            error.code == WebRequestError.ERROR_HTTPS_ONLY -> {
                "Encrypted connection unavailable" to
                    "HTTPS-Only Mode paused loading $safeHost because it did not respond over an encrypted HTTPS connection."
            }
            error.code == WebRequestError.ERROR_NET_TIMEOUT ||
                error.code == WebRequestError.ERROR_CONNECTION_REFUSED ||
                error.code == WebRequestError.ERROR_NET_RESET ||
                error.code == WebRequestError.ERROR_NET_INTERRUPT -> {
                val ipNote = if (dohEnabled) {
                    "$safeHost failed to connect using encrypted DNS ($activeDohName). LumaBrowser did NOT silently fall back to your ISP's DNS. DoH and ECH (when supported by the site) do not hide your IP address like a VPN."
                } else {
                    "$safeHost took too long to respond or closed the connection unexpectedly."
                }
                "Connection interrupted" to ipNote
            }
            else -> {
                "Could not open page" to
                    "LumaBrowser was unable to finish loading $safeHost right now."
            }
        }

        val certDetailsHtml = if (certReport?.certificateInfo != null) {
            val info = certReport.certificateInfo
            """
            <div class="certbox">
              <div><strong>Issuer:</strong> ${escapeHtml(info.issuer)}</div>
              <div><strong>Valid from:</strong> ${escapeHtml(info.notBeforeUtc)}</div>
              <div><strong>Valid until:</strong> ${escapeHtml(info.notAfterUtc)}</div>
              <div><strong>SHA-256:</strong> <code>${escapeHtml(info.sha256Fingerprint)}</code></div>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        val hardBlockNotice = if (certReport != null) {
            "<p class=\"hardblock\">Connection blocked for your security. Certificate errors cannot be bypassed in LumaBrowser.</p>"
        } else {
            ""
        }

        val retryButton = if (!isCertOrSecurityError && UrlUtils.isHttpOrHttps(url)) {
            "<a href=\"$retryHref\" class=\"btn primary\">Try again</a>"
        } else {
            ""
        }
        val wwwButton = if (!isCertOrSecurityError && !wwwVariantUrl.isNullOrBlank()) {
            val safeVariant = escapeHtml(wwwVariantUrl)
            val variantHost = escapeHtml(UrlUtils.extractHost(wwwVariantUrl).ifBlank { wwwVariantUrl })
            "<a href=\"$safeVariant\" class=\"btn secondary\">Try $variantHost</a>"
        } else {
            ""
        }
        val fallbackButton = if (!isCertOrSecurityError && isHttpsOnly && httpFallbackUrl.isNotBlank()) {
            "<a href=\"$httpFallbackUrl\" class=\"btn secondary\">Continue over HTTP once</a>"
        } else {
            ""
        }
        val nativeDnsButton = if (!isCertOrSecurityError && !nativeDnsFallbackUrl.isNullOrBlank()) {
            "<a href=\"$nativeDnsFallbackUrl\" class=\"btn secondary\">Use device DNS once</a>"
        } else {
            ""
        }
        val nativeDnsNotice = if (!isCertOrSecurityError && !nativeDnsFallbackUrl.isNullOrBlank()) {
            "<p class=\"hint\">Explicit user choice only: using device DNS bypasses DoH for $safeHost once. LumaBrowser never falls back silently.</p>"
        } else {
            ""
        }
        val html = """
            <!DOCTYPE html>
            <html><head><meta name="viewport" content="width=device-width,initial-scale=1"/>
            <style>
            body{background:#070B16;color:#EDF1FC;font-family:sans-serif;padding:28px 20px;margin:0;}
            .card{max-width:480px;margin:36px auto;background:#0F1526;border-radius:18px;padding:24px;border:1px solid #24304E;}
            h2{margin:0 0 10px;color:${if (isCertOrSecurityError) "#FF7A90" else "#7C9BFF"};font-size:20px;}
            .url{color:#8F9DC2;font-size:13px;word-break:break-word;margin:0 0 12px;}
            p{color:#D4DCF2;line-height:1.55;margin:0 0 16px;font-size:15px;}
            .hardblock{color:#FFB4C0;font-size:13px;font-weight:600;margin:8px 0 0;}
            .certbox{background:#141C32;border:1px solid #27355A;border-radius:12px;padding:12px;margin:0 0 14px;font-size:12px;line-height:1.5;word-break:break-word;color:#CBD6F2;}
            .certbox code{font-family:monospace;font-size:11px;color:#93B4FF;}
            .hint{color:#8F9DC2;font-size:12px;margin:12px 0 0;}
            .actions{display:flex;flex-wrap:wrap;gap:10px;}
            .btn{display:inline-block;padding:11px 18px;border-radius:12px;text-decoration:none;font-weight:600;font-size:14px;}
            .primary{background:#7C9BFF;color:#070B16;}
            .secondary{background:#172038;color:#EDF1FC;border:1px solid #24304E;}
            </style></head>
            <body><div class="card">
            <h2>${escapeHtml(heading)}</h2>
            <p class="url">$safeHost</p>
            <p>${escapeHtml(explanation)}</p>
            $certDetailsHtml
            $hardBlockNotice
            <div class="actions">$retryButton$wwwButton$fallbackButton$nativeDnsButton</div>
            $nativeDnsNotice
            </div></body></html>
        """.trimIndent()
        return "data:text/html;charset=utf-8," + android.net.Uri.encode(html)
    }
}
