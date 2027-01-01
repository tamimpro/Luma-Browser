package com.example.engine

import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.os.Looper
import com.example.core.BrowserSettings
import com.example.core.DarkWebsitePolicy
import com.example.core.DohProvider
import com.example.core.GoogleDomainPolicy
import com.example.core.LocalNetworkPolicy
import com.example.core.LumaThemeMode
import com.example.core.MediaRenderHealthPolicy
import com.example.core.MediaRenderProfile
import com.example.core.PopupBlockerPolicy
import com.example.core.PrivacyLevel
import android.content.res.Configuration
import com.example.core.SafeUtils
import com.example.core.SiteDarkStatusReport
import com.example.core.UserTapContext
import com.example.core.CompiledFilterSnapshot
import com.example.core.WebAppIconCandidate
import com.example.core.WebAppManifestInfo
import com.example.core.WebAppPolicy
import com.example.media.SessionVideoBufferCache
import com.example.media.VideoBufferNetworkStatus
import com.example.media.VideoBufferPlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.util.Locale

sealed interface EngineStatus {
    data object Uninitialized : EngineStatus
    data class Ready(val geckoVersion: String) : EngineStatus
    data class Failed(val reason: String) : EngineStatus
}

/**
 * Lazily initializes and manages the single GeckoRuntime on the Android main thread only.
 */
object GeckoEngineManager {

    private const val TAG = "GeckoEngineManager"
    private const val BUILTIN_HELPER_ID = "luma-helper@lumabrowser.local"

    private var runtime: GeckoRuntime? = null
    private var appContextRef: Context? = null
    private var helperPort: WebExtension.Port? = null
    private var lastAppliedSettings: BrowserSettings = BrowserSettings()
    private var lastLiveAppliedSettings: BrowserSettings? = null
    private var lastAppliedLocales: Array<String> = emptyArray()
    private var temporaryHttpsBypassActive: Boolean = false
    private val dohExcludedDomains = LinkedHashSet<String>(LocalNetworkPolicy.defaultDohExcludedDomains)
    private var activeDohOverride: DohProvider? = null
    private var disabledAdHosts: Set<String> = emptySet()
    @Volatile
    private var systemDarkMode: Boolean = true
    private var lastLiveSystemDarkMode: Boolean = true
    private var lastSentYtmNativeMini: Boolean? = null

    private val _siteDarkStatusByHost = MutableStateFlow<Map<String, SiteDarkStatusReport>>(emptyMap())
    val siteDarkStatusByHost: StateFlow<Map<String, SiteDarkStatusReport>> = _siteDarkStatusByHost.asStateFlow()

    fun setSystemDarkTheme(isDark: Boolean) {
        if (systemDarkMode == isDark) return
        systemDarkMode = isDark
        if (lastAppliedSettings.themeMode == LumaThemeMode.DYNAMIC) {
            lastLiveSystemDarkMode = isDark
            applyThemeAndDarkWebsitesLive(lastAppliedSettings)
        }
    }

    fun isDarkWebsiteThemeActive(settings: BrowserSettings = lastAppliedSettings): Boolean {
        return DarkWebsitePolicy.isDarkThemeActive(
            themeMode = settings.themeMode,
            isPrivateMode = false,
            isSystemDark = systemDarkMode
        )
    }

    @Volatile
    var isDohWarmedUp: Boolean = false
        private set

    private val rememberedDohByHost = java.util.concurrent.ConcurrentHashMap<String, DohProvider>()
    private val dohWarmupStarted = java.util.concurrent.atomic.AtomicBoolean(false)

    data class CapturedRequestHeaders(
        val url: String,
        val host: String,
        val cookie: String,
        val referer: String,
        val userAgent: String,
        val capturedAtMs: Long
    )

    private val recentRequestHeaders = java.util.concurrent.ConcurrentHashMap<String, CapturedRequestHeaders>()
    private const val HEADER_CACHE_TTL_MS = 5L * 60L * 1000L

    @Volatile
    private var lastUserTapContext: UserTapContext? = null

    private val honoredTapIds = java.util.Collections.synchronizedList(mutableListOf<Long>())

    @Volatile
    var onAdBlockedListener: ((pageUrl: String, blockedUrl: String, kind: String) -> Unit)? = null

    @Volatile
    var onVideoStateListener: ((JSONObject) -> Unit)? = null

    @Volatile
    var onVideoProbeListener: ((JSONObject) -> Unit)? = null

    @Volatile
    var onVideoCommandAckListener: ((command: String, handled: Boolean, currentTimeSec: Double) -> Unit)? = null

    @Volatile
    var onPageScrollMetricsListener: ((pageUrl: String, scrollHeight: Int, viewportHeight: Int, scrollY: Int) -> Unit)? = null

    @Volatile
    var onRedirectStubDetectedListener: ((pageUrl: String, targetUrl: String) -> Unit)? = null

    @Volatile
    var onRememberedDohChangedListener: ((Map<String, DohProvider>) -> Unit)? = null

    @Volatile
    var onCrossfadeStateListener: ((phase: String, pageUrl: String, nextUrl: String, nextTitle: String) -> Unit)? = null

    @Volatile
    var onFullscreenOverlayStateListener: ((pageUrl: String, isOpen: Boolean) -> Unit)? = null

    @Volatile
    var onFullscreenExitIntentListener: ((pageUrl: String) -> Unit)? = null

    @Volatile
    var onDarkModeStatusListener: ((SiteDarkStatusReport) -> Unit)? = null

    @Volatile
    var onStandaloneScrollMetricsListener: ((pageUrl: String, scrollY: Int, isAtTop: Boolean, isShorts: Boolean, isDraggingMedia: Boolean) -> Unit)? = null

    @Volatile
    var onYtmPlayerUiStateListener: ((JSONObject) -> Unit)? = null

    @Volatile
    var onYtmSaveOfflineRequestListener: ((JSONObject) -> Unit)? = null

    private val bgAdvanceHandler by lazy {
        android.os.Handler(android.os.Looper.getMainLooper())
    }

    @Volatile
    private var pendingBgAdvanceRunnable: Runnable? = null

    private fun scheduleBackgroundAutoAdvance(isMusic: Boolean, pageUrl: String, nextUrl: String) {
        if (!com.example.media.MediaPlaybackBridge.backgroundPlayEnabled ||
            com.example.media.MediaPlaybackBridge.userExplicitlyStopped ||
            com.example.media.MediaPlaybackBridge.userExplicitlyPaused
        ) {
            return
        }
        val endedEpoch = com.example.media.MediaPlaybackBridge.bgAdvanceEpoch
        com.example.media.MediaPlaybackBridge.beginTrackTransition(7_000L)
        pendingBgAdvanceRunnable?.let { bgAdvanceHandler.removeCallbacks(it) }
        val delayMs = if (isMusic) 1_800L else 950L
        val runnable = Runnable {
            pendingBgAdvanceRunnable = null
            if (!com.example.media.MediaPlaybackBridge.backgroundPlayEnabled ||
                com.example.media.MediaPlaybackBridge.userExplicitlyStopped ||
                com.example.media.MediaPlaybackBridge.userExplicitlyPaused
            ) {
                return@Runnable
            }
            if (com.example.media.MediaPlaybackBridge.bgAdvanceEpoch != endedEpoch) {
                return@Runnable
            }
            com.example.media.MediaPlaybackBridge.beginTrackTransition(7_000L)
            val commandSent = SafeUtils.safeCall("GeckoEngine", false) {
                sendVideoCommand("bg_advance_next", if (nextUrl.isNotBlank()) 1.0 else 0.0)
            }
            if (!commandSent) {
                SafeUtils.safeRun("GeckoEngine") {
                    com.example.media.MediaPlaybackBridge.onNextCommand?.invoke()
                }
            }
        }
        pendingBgAdvanceRunnable = runnable
        bgAdvanceHandler.postDelayed(runnable, delayMs)
    }

    @Volatile
    private var lastAppliedRenderProfile: MediaRenderProfile = MediaRenderHealthPolicy.BALANCED_PROFILE

    val sessionVideoBufferCache = SessionVideoBufferCache()

    private val _detectedManifestByHost = MutableStateFlow<Map<String, WebAppManifestInfo>>(emptyMap())
    val detectedManifestByHost: StateFlow<Map<String, WebAppManifestInfo>> = _detectedManifestByHost.asStateFlow()

    private val _videoBufferState = MutableStateFlow(VideoBufferPlaybackState())
    val videoBufferState: StateFlow<VideoBufferPlaybackState> = _videoBufferState.asStateFlow()

    fun manifestForUrl(url: String): WebAppManifestInfo? {
        val key = DarkWebsitePolicy.canonicalHostKey(url)
        if (key.isBlank()) return null
        return _detectedManifestByHost.value[key]
    }

    fun clearTabVideoBufferCache(tabId: String) {
        sessionVideoBufferCache.clearTab(tabId)
    }

    /**
     * Adjusts media buffers and hardware forcing flags dynamically when memory/thermal pressure rises.
     */
    fun applyMediaRenderProfile(profile: MediaRenderProfile) {
        if (lastAppliedRenderProfile == profile) return
        lastAppliedRenderProfile = profile
        sessionVideoBufferCache.setLowStorageMode(profile == MediaRenderHealthPolicy.CONSTRAINED_PROFILE)
        if (runtime == null) return
        SafeUtils.safeRun(TAG) {
            val branch = GeckoPreferenceController.PREF_BRANCH_USER
            GeckoPreferenceController.setGeckoPref("media.hardware-video-decoding.force-enabled", profile.forceHardwareDecode, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.eviction_threshold.audio", profile.audioEvictionThresholdBytes, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.eviction_threshold.video", profile.videoEvictionThresholdBytes, branch)
            GeckoPreferenceController.setGeckoPref("media.cache_size", profile.mediaCacheSizeKb, branch)
            GeckoPreferenceController.setGeckoPref("media.video-queue.default-size", profile.videoQueueDefaultSize, branch)
            GeckoPreferenceController.setGeckoPref("media.cache_readahead_limit", profile.cacheReadaheadLimitSec, branch)
            GeckoPreferenceController.setGeckoPref("media.cache_resume_threshold", profile.cacheResumeThresholdSec, branch)
            GeckoPreferenceController.setGeckoPref("layers.acceleration.force-enabled", profile.forceLayerAcceleration, branch)
        }
    }

    fun onTrimMemory(
        level: Int,
        isLowRamDevice: Boolean = false,
        isPowerSaveMode: Boolean = false,
        thermalStatusSevereOrHigher: Boolean = false
    ) {
        if (MediaRenderHealthPolicy.shouldEnableLowStorageCap(level)) {
            sessionVideoBufferCache.trimForMemoryPressure(
                aggressive = MediaRenderHealthPolicy.shouldTrimBufferAggressively(level)
            )
        }
        val profile = MediaRenderHealthPolicy.resolveProfile(
            isLowRamDevice = isLowRamDevice,
            trimMemoryLevel = level,
            isPowerSaveMode = isPowerSaveMode,
            thermalStatusSevereOrHigher = thermalStatusSevereOrHigher
        )
        applyMediaRenderProfile(profile)
    }

    fun latestUserTapContext(): UserTapContext? = lastUserTapContext

    internal fun recordUserTapContext(context: UserTapContext) {
        val prev = lastUserTapContext
        val resolvedTapId = if (context.tapId > 0L) {
            context.tapId
        } else if (prev != null &&
            (context.timestampMs - prev.timestampMs) in 0..150L &&
            prev.pageUrl == context.pageUrl
        ) {
            prev.tapId
        } else {
            context.timestampMs
        }
        val normalized = if (context.tapId == resolvedTapId) context else context.copy(tapId = resolvedTapId)
        lastUserTapContext = normalized
    }

    fun markTapDestinationHonored(tapId: Long) {
        if (tapId <= 0L) return
        synchronized(honoredTapIds) {
            if (!honoredTapIds.contains(tapId)) {
                honoredTapIds.add(tapId)
                while (honoredTapIds.size > 12) {
                    honoredTapIds.removeAt(0)
                }
            }
        }
    }

    fun isTapDestinationHonored(tapId: Long): Boolean {
        if (tapId <= 0L) return false
        synchronized(honoredTapIds) {
            return honoredTapIds.contains(tapId)
        }
    }

    fun consumeUserTapContext(timestampMs: Long) {
        val current = lastUserTapContext
        if (current != null && current.timestampMs == timestampMs) {
            lastUserTapContext = null
        }
    }

    fun recordRequestHeadersHint(url: String, cookie: String, referer: String, userAgent: String) {
        if (url.isBlank()) return
        val host = GoogleDomainPolicy.normalizeHost(url)
        val now = System.currentTimeMillis()
        val entry = CapturedRequestHeaders(
            url = url,
            host = host,
            cookie = cookie,
            referer = referer,
            userAgent = userAgent,
            capturedAtMs = now
        )
        recentRequestHeaders[url] = entry
        if (host.isNotBlank() && cookie.isNotBlank()) {
            recentRequestHeaders["host:$host"] = entry
        }
        if (recentRequestHeaders.size > 64) {
            val cutoff = now - HEADER_CACHE_TTL_MS
            recentRequestHeaders.entries.removeIf { it.value.capturedAtMs < cutoff }
        }
    }

    fun lookupRequestHeadersForDownload(url: String): CapturedRequestHeaders? {
        if (url.isBlank()) return null
        val now = System.currentTimeMillis()
        val exact = recentRequestHeaders[url]?.takeIf { now - it.capturedAtMs <= HEADER_CACHE_TTL_MS }
        if (exact != null) return exact
        val host = GoogleDomainPolicy.normalizeHost(url)
        if (host.isBlank()) return null
        return recentRequestHeaders["host:$host"]?.takeIf { now - it.capturedAtMs <= HEADER_CACHE_TTL_MS }
    }

    fun clearRequestHeadersCache() {
        recentRequestHeaders.clear()
    }

    fun loadRememberedDohProviders(entries: Map<String, DohProvider>) {
        rememberedDohByHost.clear()
        rememberedDohByHost.putAll(entries)
    }

    fun getRememberedDohProvider(urlOrHost: String): DohProvider? {
        val key = com.example.core.UnblockNavigationPolicy.canonicalHostKey(urlOrHost)
        if (key.isBlank()) return null
        return rememberedDohByHost[key]
    }

    fun rememberWorkingDohProvider(urlOrHost: String, provider: DohProvider) {
        if (provider == DohProvider.OFF) return
        val key = com.example.core.UnblockNavigationPolicy.canonicalHostKey(urlOrHost)
        if (key.isBlank()) return
        val prev = rememberedDohByHost.put(key, provider)
        if (prev != provider) {
            onRememberedDohChangedListener?.invoke(rememberedDohByHost.toMap())
        }
    }

    fun clearRememberedDohProvider(urlOrHost: String) {
        val key = com.example.core.UnblockNavigationPolicy.canonicalHostKey(urlOrHost)
        if (key.isBlank()) return
        if (rememberedDohByHost.remove(key) != null) {
            onRememberedDohChangedListener?.invoke(rememberedDohByHost.toMap())
        }
    }

    /**
     * Warms up the active and alternate DoH TLS connections early in the background
     * without delaying app startup or homepage rendering, eliminating cold-TRR first-navigation races.
     */
    fun warmUpSecureDnsAsync(settings: BrowserSettings) {
        if (settings.dohProvider == DohProvider.OFF) return
        if (!dohWarmupStarted.compareAndSet(false, true)) return
        val chain = com.example.core.UnblockNavigationPolicy.buildProviderChain(settings).take(2)
        if (chain.isEmpty()) return
        Thread {
            var anyReady = false
            for (provider in chain) {
                val uri = when (provider) {
                    DohProvider.CUSTOM -> settings.customDohUri.trim()
                    DohProvider.OFF -> ""
                    else -> provider.dohUri
                }
                if (uri.isBlank()) continue
                var conn: java.net.HttpURLConnection? = null
                try {
                    conn = (java.net.URL(uri).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "HEAD"
                        connectTimeout = 2500
                        readTimeout = 2500
                        useCaches = false
                        setRequestProperty("Accept", "application/dns-message")
                    }
                    val code = conn.responseCode
                    if (code in 200..499) {
                        anyReady = true
                        // If primary failed and alternate responded cleanly, promote alternate early.
                        if (provider != activeDohProvider(settings) && !isDohWarmedUp && provider != settings.dohProvider) {
                            activeDohOverride = provider
                        }
                        break
                    }
                } catch (_: Throwable) {
                    // Try next provider in chain silently.
                } finally {
                    SafeUtils.safeRun(TAG) { conn?.disconnect() }
                }
            }
            if (anyReady) {
                isDohWarmedUp = true
            }
        }.apply {
            name = "luma-doh-warmup"
            isDaemon = true
            start()
        }
    }

    fun syncDisabledAdHosts(hosts: Set<String>) {
        if (disabledAdHosts == hosts) return
        disabledAdHosts = hosts
        pushPrivacyToExtension(lastAppliedSettings)
    }

    fun syncRememberedAdDomains() {
        pushPrivacyToExtension(lastAppliedSettings)
    }

    fun clearPrivateBrowsingData() {
        clearRequestHeadersCache()
        sessionVideoBufferCache.clearPrivate()
        SafeUtils.safeRun(TAG) {
            helperPort?.postMessage(
                JSONObject().put("type", "clear_private_state")
            )
        }
    }

    fun activeDohProvider(settings: BrowserSettings): DohProvider {
        if (settings.dohProvider == DohProvider.OFF) return DohProvider.OFF
        return activeDohOverride ?: settings.dohProvider
    }

    fun activeDohUri(settings: BrowserSettings): String {
        val provider = activeDohProvider(settings)
        return when (provider) {
            DohProvider.CUSTOM -> settings.customDohUri.trim()
            DohProvider.OFF -> ""
            else -> provider.dohUri
        }
    }

    fun activeBootstrapAddress(settings: BrowserSettings): String {
        val provider = activeDohProvider(settings)
        return provider.bootstrapAddress
    }

    /**
     * Switches directly to a specific DoH provider (still in TRR_MODE_ONLY with strict ECH and IP bootstrap).
     */
    fun switchToDohProvider(provider: DohProvider, settings: BrowserSettings): DohProvider? {
        if (settings.dohProvider == DohProvider.OFF || provider == DohProvider.OFF) return null
        val uri = if (provider == DohProvider.CUSTOM) settings.customDohUri.trim() else provider.dohUri
        if (uri.isBlank()) return null
        activeDohOverride = if (provider == settings.dohProvider) null else provider
        applyActiveDohToRuntime(settings)
        return provider
    }

    /**
     * Applies a previously remembered working DoH provider for this host before navigation starts
     * so repeat visits unblock immediately on the first try.
     */
    fun applyRememberedDohForUrl(url: String, settings: BrowserSettings): DohProvider? {
        if (settings.dohProvider == DohProvider.OFF) return null
        val remembered = getRememberedDohProvider(url) ?: return null
        if (remembered == activeDohProvider(settings)) return remembered
        return switchToDohProvider(remembered, settings)
    }

    /**
     * Switches to the backup DoH provider (still in TRR_MODE_ONLY with strict ECH and IP bootstrap)
     * when the primary provider is unreachable or fails ECH/DNS resolution.
     */
    fun switchToAlternateDohProvider(settings: BrowserSettings): DohProvider? {
        if (settings.dohProvider == DohProvider.OFF || settings.effectiveDohUri.isBlank()) return null
        val current = activeDohProvider(settings)
        val alternate = current.alternateProvider()
        if (alternate == DohProvider.OFF || alternate == current || alternate.dohUri.isBlank()) {
            return null
        }
        activeDohOverride = alternate
        applyActiveDohToRuntime(settings)
        return alternate
    }

    internal fun resetDohOverrideForTesting() {
        activeDohOverride = null
        isDohWarmedUp = false
        dohWarmupStarted.set(false)
        rememberedDohByHost.clear()
        recentRequestHeaders.clear()
    }

    private fun applyActiveDohToRuntime(settings: BrowserSettings) {
        val rt = runtime ?: return
        val mode = resolveTrrMode(settings)
        val uri = activeDohUri(settings)
        val bootstrap = activeBootstrapAddress(settings)
        SafeUtils.safeRun(TAG) {
            rt.settings.setTrustedRecursiveResolverMode(mode)
            if (uri.isNotBlank()) {
                rt.settings.setTrustedRecursiveResolverUri(uri)
            }
            val branch = GeckoPreferenceController.PREF_BRANCH_USER
            GeckoPreferenceController.setGeckoPref("network.trr.mode", resolveTrrPrefInt(settings), branch)
            if (uri.isNotBlank()) {
                GeckoPreferenceController.setGeckoPref("network.trr.uri", uri, branch)
            }
            if (bootstrap.isNotBlank()) {
                GeckoPreferenceController.setGeckoPref("network.trr.bootstrapAddr", bootstrap, branch)
            }
            GeckoPreferenceController.setGeckoPref("network.trr.request_timeout_ms", 2500, branch)
            GeckoPreferenceController.setGeckoPref("network.trr.request_timeout_mode_trronly_ms", 3200, branch)
            GeckoPreferenceController.setGeckoPref("network.trr.retry_on_error", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dnsCacheExpirationGracePeriod", 0, branch)
            GeckoPreferenceController.setGeckoPref(
                "network.trr.excluded-domains",
                dohExcludedDomains.joinToString(","),
                branch
            )
            // Keep ECH strict across alternate DoH retry so blocked hostnames are not exposed in plaintext.
            GeckoPreferenceController.setGeckoPref("network.dns.echconfig.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.http3_echconfig.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.echconfig.fallback_to_origin_when_all_failed", false, branch)
        }
    }

    private val _engineStatus = MutableStateFlow<EngineStatus>(EngineStatus.Uninitialized)
    val engineStatus: StateFlow<EngineStatus> = _engineStatus.asStateFlow()

    @Volatile private var onReaderArticleExtracted: ((ok: Boolean, reason: String, article: com.example.core.ReaderArticle?) -> Unit)? = null
    @Volatile private var onTranslateNodesBatch: ((requestId: Int, pageUrl: String, batchIndex: Int, batchCount: Int, totalNodes: Int, nodes: List<com.example.core.TranslateNodePayload>, isLast: Boolean) -> Unit)? = null

    fun setOnReaderArticleExtractedListener(
        listener: ((ok: Boolean, reason: String, article: com.example.core.ReaderArticle?) -> Unit)?
    ) {
        onReaderArticleExtracted = listener
    }

    fun setOnTranslateNodesBatchListener(
        listener: ((requestId: Int, pageUrl: String, batchIndex: Int, batchCount: Int, totalNodes: Int, nodes: List<com.example.core.TranslateNodePayload>, isLast: Boolean) -> Unit)?
    ) {
        onTranslateNodesBatch = listener
    }

    fun resolveSystemLocaleTags(): Array<String> {
        val tags = LinkedHashSet<String>()
        try {
            val list = LocaleList.getDefault()
            for (i in 0 until list.size()) {
                val locale = list.get(i) ?: continue
                val tag = locale.toLanguageTag()
                if (tag.isNotBlank() && tag != "und") {
                    tags.add(tag)
                }
                if (locale.language.isNotBlank()) {
                    tags.add(locale.language)
                }
            }
        } catch (_: Throwable) {
            // Pure JVM unit tests do not mock android.os.LocaleList; fall back to java.util.Locale.
        }
        if (tags.isEmpty()) {
            val fallback = Locale.getDefault()
            val tag = fallback.toLanguageTag()
            if (tag.isNotBlank() && tag != "und") tags.add(tag)
            if (fallback.language.isNotBlank()) tags.add(fallback.language)
        }
        if (tags.isEmpty()) {
            tags.add("en-US")
            tags.add("en")
        }
        return tags.toTypedArray()
    }

    internal fun buildAcceptLanguagesHeader(localeTags: Array<String>): String {
        val cleaned = LinkedHashSet<String>()
        localeTags.forEach { raw ->
            val tag = raw.trim()
            if (tag.isNotEmpty() && tag != "und") cleaned.add(tag)
        }
        if (cleaned.isEmpty()) {
            cleaned.add("en-US")
            cleaned.add("en")
        }
        return cleaned.joinToString(",")
    }

    internal fun buildCoherentMobileUserAgentFallback(
        androidRelease: String,
        geckoVersion: String
    ): String {
        val cleanAndroid = androidRelease.trim()
            .replace(";", "")
            .ifBlank { "14" }
        val rvMajor = Regex("""^(\d+(?:\.\d+)?)""").find(geckoVersion.trim())?.groupValues?.get(1)
            ?: "136.0"
        val rv = if (rvMajor.contains('.')) rvMajor else "$rvMajor.0"
        return "Mozilla/5.0 (Android $cleanAndroid; Mobile; rv:$rv) Gecko/$rv Firefox/$rv"
    }

    fun getDefaultMobileUserAgent(): String {
        val fallback = buildCoherentMobileUserAgentFallback(
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            geckoVersion = SafeUtils.safeCall(TAG, "") {
                org.mozilla.geckoview.BuildConfig.MOZ_APP_VERSION.orEmpty()
            }
        )
        return SafeUtils.safeCall(TAG, fallback) {
            GeckoSession.getDefaultUserAgent()
        }
    }

    fun getOrCreateRuntime(context: Context, settings: BrowserSettings): GeckoRuntime? {
        appContextRef = context.applicationContext
        runtime?.let { return it }

        if (Looper.myLooper() != Looper.getMainLooper()) {
            val msg = "GeckoRuntime must only be created on the main thread."
            SafeUtils.safeLog(TAG, msg)
            _engineStatus.value = EngineStatus.Failed(msg)
            return null
        }

        return try {
            val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            if (nightMask == Configuration.UI_MODE_NIGHT_YES || nightMask == Configuration.UI_MODE_NIGHT_NO) {
                systemDarkMode = nightMask == Configuration.UI_MODE_NIGHT_YES
                lastLiveSystemDarkMode = systemDarkMode
            }
            lastAppliedSettings = settings
            val isStrict = settings.privacyLevel == PrivacyLevel.STRICT
            val configPath = writeRuntimeConfigYaml(context, settings)
            val contentBlocking = buildContentBlockingSettings(settings)
            val zoomFactor = (settings.defaultTextZoomPercent.coerceIn(50, 150)) / 100f
            val locales = resolveSystemLocaleTags()
            val builder = GeckoRuntimeSettings.Builder()
                .javaScriptEnabled(true)
                .webManifest(true)
                .globalPrivacyControlEnabled(isStrict)
                .automaticFontSizeAdjustment(false)
                .fontSizeFactor(zoomFactor)
                .enterpriseRootsEnabled(true)
                .locales(locales)
                .contentBlocking(contentBlocking)
                .preferredColorScheme(resolveColorScheme(settings.themeMode))
                .allowInsecureConnections(
                    if (settings.httpsOnlyEnabled) GeckoRuntimeSettings.HTTPS_ONLY
                    else GeckoRuntimeSettings.ALLOW_ALL
                )
                .trustedRecursiveResolverMode(resolveTrrMode(settings))
            val initialDohUri = activeDohUri(settings)
            if (initialDohUri.isNotBlank()) {
                builder.trustedRecursiveResolverUri(initialDohUri)
            }
            if (configPath != null) {
                builder.configFilePath(configPath)
            }

            val created = GeckoRuntime.create(context.applicationContext, builder.build())
            created.settings.setGlobalPrivacyControl(isStrict)
            created.settings.setFingerprintingProtection(isStrict)
            created.settings.setFingerprintingProtectionPrivateBrowsing(isStrict)
            created.settings.setBaselineFingerprintingProtection(isStrict)
            if (dohExcludedDomains.isNotEmpty()) {
                created.settings.setTrustedRecursiveResolverExcludedDomains(dohExcludedDomains.toList())
            }
            applyRuntimePrefs(settings)
            lastAppliedLocales = locales
            lastLiveAppliedSettings = settings
            temporaryHttpsBypassActive = false
            runtime = created
            setupWebExtensions(created)
            _engineStatus.value = EngineStatus.Ready(getGeckoVersion())
            created
        } catch (t: Throwable) {
            runtime = null
            SafeUtils.safeLog(TAG, "Failed to create GeckoRuntime", t)
            val detail = "${t::class.java.simpleName}: ${t.message ?: "Luma engine could not start."}"
            _engineStatus.value = EngineStatus.Failed(detail)
            null
        }
    }

    fun getExistingRuntime(): GeckoRuntime? = runtime

    fun retryInitialization(context: Context, settings: BrowserSettings): GeckoRuntime? {
        runtime = null
        _engineStatus.value = EngineStatus.Uninitialized
        return getOrCreateRuntime(context, settings)
    }

    private val configWriteExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "luma-config-write").apply { isDaemon = true }
    }
    @Volatile
    private var pendingConfigSettings: BrowserSettings? = null
    private val configWriteScheduled = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun scheduleRuntimeConfigWrite(context: Context, settings: BrowserSettings) {
        pendingConfigSettings = settings
        if (configWriteScheduled.compareAndSet(false, true)) {
            configWriteExecutor.execute {
                try {
                    while (true) {
                        val next = pendingConfigSettings ?: break
                        pendingConfigSettings = null
                        writeRuntimeConfigYaml(context, next)
                    }
                } finally {
                    configWriteScheduled.set(false)
                    val remaining = pendingConfigSettings
                    if (remaining != null) {
                        scheduleRuntimeConfigWrite(context, remaining)
                    }
                }
            }
        }
    }

    fun applySettingsLive(settings: BrowserSettings) {
        val prev = lastAppliedSettings
        val dohSelectionChanged = prev.dohProvider != settings.dohProvider ||
            prev.customDohUri != settings.customDohUri
        if (dohSelectionChanged) {
            activeDohOverride = null
        }
        lastAppliedSettings = settings
        // Coalesce YAML writes onto one daemon thread so rapid toggles never spawn redundant threads.
        appContextRef?.let { ctx ->
            scheduleRuntimeConfigWrite(ctx, settings)
        }
        val rt = runtime ?: return
        val prevLive = lastLiveAppliedSettings
        if (prevLive == settings && lastLiveSystemDarkMode == systemDarkMode) return
        lastLiveAppliedSettings = settings
        lastLiveSystemDarkMode = systemDarkMode

        val themeOrDarkOnly = prevLive != null &&
            prevLive.privacyLevel == settings.privacyLevel &&
            prevLive.webRtcEnabled == settings.webRtcEnabled &&
            prevLive.dohProvider == settings.dohProvider &&
            prevLive.customDohUri == settings.customDohUri &&
            prevLive.httpsOnlyEnabled == settings.httpsOnlyEnabled &&
            prevLive.blockPopupsEnabled == settings.blockPopupsEnabled &&
            prevLive.defaultTextZoomPercent == settings.defaultTextZoomPercent
        if (themeOrDarkOnly) {
            applyThemeAndDarkWebsitesLive(settings)
            return
        }

        SafeUtils.safeRun(TAG) {
            val s = rt.settings
            val isStrict = settings.privacyLevel == PrivacyLevel.STRICT
            val zoomFactor = (settings.defaultTextZoomPercent.coerceIn(50, 150)) / 100f
            s.setAutomaticFontSizeAdjustment(false)
            s.setFontSizeFactor(zoomFactor)
            val locales = resolveSystemLocaleTags()
            if (!locales.contentEquals(lastAppliedLocales)) {
                lastAppliedLocales = locales
                s.setLocales(locales)
                GeckoPreferenceController.setGeckoPref(
                    "intl.accept_languages",
                    buildAcceptLanguagesHeader(locales),
                    GeckoPreferenceController.PREF_BRANCH_USER
                )
            }
            s.setPreferredColorScheme(resolveColorScheme(settings.themeMode))
            temporaryHttpsBypassActive = false
            s.setAllowInsecureConnections(
                if (settings.httpsOnlyEnabled) {
                    GeckoRuntimeSettings.HTTPS_ONLY
                } else {
                    GeckoRuntimeSettings.ALLOW_ALL
                }
            )
            s.setGlobalPrivacyControl(isStrict)
            s.setFingerprintingProtection(isStrict)
            s.setFingerprintingProtectionPrivateBrowsing(isStrict)
            s.setBaselineFingerprintingProtection(isStrict)
            applyRuntimePrefs(settings)
            applyActiveDohToRuntime(settings)
            s.contentBlocking.setEnhancedTrackingProtectionLevel(
                if (isStrict) ContentBlocking.EtpLevel.STRICT else ContentBlocking.EtpLevel.DEFAULT
            )
            s.contentBlocking.setEnhancedTrackingProtectionCategory(
                if (isStrict) ContentBlocking.EtpCategory.STRICT else ContentBlocking.EtpCategory.STANDARD
            )
            s.contentBlocking.setAntiTracking(resolveAntiTrackingFlags(isStrict))
            s.contentBlocking.setCookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            s.contentBlocking.setCookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            s.contentBlocking.setStrictSocialTrackingProtection(isStrict)
            s.contentBlocking.setAllowListBaselineTrackingProtection(!isStrict)
            s.contentBlocking.setAllowListConvenienceTrackingProtection(!isStrict)
            s.contentBlocking.setQueryParameterStrippingEnabled(true)
            s.contentBlocking.setQueryParameterStrippingPrivateBrowsingEnabled(true)
            s.contentBlocking.setQueryParameterStrippingAllowList(*GoogleDomainPolicy.queryParamAllowlistArray)
            pushPrivacyToExtension(settings)
        }
    }

    private fun applyThemeAndDarkWebsitesLive(settings: BrowserSettings) {
        val rt = runtime ?: return
        SafeUtils.safeRun(TAG) {
            rt.settings.setPreferredColorScheme(resolveColorScheme(settings.themeMode))
            applyDarkModePrefs(settings)
            pushDarkModeToExtension(settings)
        }
    }

    private fun applyDarkModePrefs(settings: BrowserSettings) {
        val darkActive = isDarkWebsiteThemeActive(settings)
        val contentOverride = when (settings.themeMode) {
            LumaThemeMode.LUNAR_LIGHT -> 1 // Light
            LumaThemeMode.DYNAMIC -> if (systemDarkMode) 0 else 1
            else -> 0 // Dark
        }
        val bgHex = if (darkActive) "#000000" else "#FFFFFF"
        val branch = GeckoPreferenceController.PREF_BRANCH_USER
        GeckoPreferenceController.setGeckoPref("layout.css.prefers-color-scheme.content-override", contentOverride, branch)
        GeckoPreferenceController.setGeckoPref("ui.systemUsesDarkTheme", if (darkActive) 1 else 0, branch)
        GeckoPreferenceController.setGeckoPref("browser.display.background_color", bgHex, branch)
    }

    fun excludeHostFromDoh(rawHost: String): Boolean {
        val host = GoogleDomainPolicy.normalizeHost(rawHost)
        if (host.isBlank()) return false
        val addedHost = dohExcludedDomains.add(host)
        val canonical = GoogleDomainPolicy.canonicalControlHost(host)
        val addedCanonical = if (canonical.isNotBlank()) dohExcludedDomains.add(canonical) else false
        runtime?.let { rt ->
            SafeUtils.safeRun(TAG) {
                rt.settings.setTrustedRecursiveResolverExcludedDomains(dohExcludedDomains.toList())
                GeckoPreferenceController.setGeckoPref(
                    "network.trr.excluded-domains",
                    dohExcludedDomains.joinToString(","),
                    GeckoPreferenceController.PREF_BRANCH_USER
                )
            }
        }
        return addedHost || addedCanonical
    }

    fun clearCookiesForHost(rawHost: String) {
        val host = GoogleDomainPolicy.normalizeHost(rawHost)
        if (host.isBlank()) return
        val rt = runtime ?: return
        SafeUtils.safeRun(TAG) {
            rt.storageController.clearDataFromBaseDomain(host, StorageController.ClearFlags.COOKIES)
        }
    }

    private fun applyRuntimePrefs(settings: BrowserSettings) {
        val isStrict = settings.privacyLevel == PrivacyLevel.STRICT
        val trrInt = resolveTrrPrefInt(settings)
        val uri = activeDohUri(settings)
        val bootstrap = activeBootstrapAddress(settings)
        SafeUtils.safeRun(TAG) {
            val branch = GeckoPreferenceController.PREF_BRANCH_USER
            GeckoPreferenceController.setGeckoPref("media.peerconnection.enabled", settings.webRtcEnabled, branch)
            GeckoPreferenceController.setGeckoPref("privacy.resistFingerprinting", isStrict, branch)
            GeckoPreferenceController.setGeckoPref("privacy.resistFingerprinting.pbmode", isStrict, branch)
            GeckoPreferenceController.setGeckoPref("privacy.fingerprintingProtection", isStrict, branch)
            GeckoPreferenceController.setGeckoPref("privacy.baselineFingerprintingProtection", isStrict, branch)
            GeckoPreferenceController.setGeckoPref("network.trr.mode", trrInt, branch)
            if (uri.isNotBlank()) {
                GeckoPreferenceController.setGeckoPref("network.trr.uri", uri, branch)
            }
            if (bootstrap.isNotBlank()) {
                GeckoPreferenceController.setGeckoPref("network.trr.bootstrapAddr", bootstrap, branch)
            }
            GeckoPreferenceController.setGeckoPref("network.trr.wait-for-portal", false, branch)
            GeckoPreferenceController.setGeckoPref("network.trr.request_timeout_ms", 2500, branch)
            GeckoPreferenceController.setGeckoPref("network.trr.request_timeout_mode_trronly_ms", 3200, branch)
            GeckoPreferenceController.setGeckoPref("network.trr.retry_on_error", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dnsCacheExpirationGracePeriod", 0, branch)
            GeckoPreferenceController.setGeckoPref(
                "network.trr.excluded-domains",
                dohExcludedDomains.joinToString(","),
                branch
            )
            GeckoPreferenceController.setGeckoPref("network.http.http3.enable", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.echconfig.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.http3_echconfig.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.echconfig.fallback_to_origin_when_all_failed", true, branch)
            GeckoPreferenceController.setGeckoPref(
                "intl.accept_languages",
                buildAcceptLanguagesHeader(resolveSystemLocaleTags()),
                branch
            )
            GeckoPreferenceController.setGeckoPref("security.mixed_content.block_active_content", true, branch)
            GeckoPreferenceController.setGeckoPref("security.mixed_content.upgrade_display_content", true, branch)
            GeckoPreferenceController.setGeckoPref("dom.security.https_only_mode", settings.httpsOnlyEnabled, branch)
            GeckoPreferenceController.setGeckoPref("dom.security.https_only_mode_pbm", settings.httpsOnlyEnabled, branch)
            applyDarkModePrefs(settings)
            GeckoPreferenceController.setGeckoPref("dom.disable_open_during_load", settings.blockPopupsEnabled, branch)
            GeckoPreferenceController.setGeckoPref("dom.popup_maximum", 3, branch)
            GeckoPreferenceController.setGeckoPref("dom.popup_allowed_events", "click dblclick", branch)
            // Balanced mobile media & audio quality configuration (H.264, VP9, AV1 HW decode; full-channel/full-rate audio; bounded buffers).
            val renderProfile = lastAppliedRenderProfile
            GeckoPreferenceController.setGeckoPref("media.hardware-video-decoding.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.hardware-video-decoding.force-enabled", renderProfile.forceHardwareDecode, branch)
            GeckoPreferenceController.setGeckoPref("media.av1.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.av1.use-dav1d", true, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.audio.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.mp4.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.vp9.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.webm.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.opus.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.flac.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.ogg.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.wave.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.hls.enabled", true, branch)
            GeckoPreferenceController.setGeckoPref("media.cubeb.output_voice_routing", false, branch)
            GeckoPreferenceController.setGeckoPref("media.audio.max_channels", 8, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.eviction_threshold.audio", renderProfile.audioEvictionThresholdBytes, branch)
            GeckoPreferenceController.setGeckoPref("media.mediasource.eviction_threshold.video", renderProfile.videoEvictionThresholdBytes, branch)
            GeckoPreferenceController.setGeckoPref("media.cache_size", renderProfile.mediaCacheSizeKb, branch)
            GeckoPreferenceController.setGeckoPref("media.video-queue.default-size", renderProfile.videoQueueDefaultSize, branch)
            GeckoPreferenceController.setGeckoPref("media.cache_readahead_limit", renderProfile.cacheReadaheadLimitSec, branch)
            GeckoPreferenceController.setGeckoPref("media.cache_resume_threshold", renderProfile.cacheResumeThresholdSec, branch)
            GeckoPreferenceController.setGeckoPref("media.suspend-bkgnd-video.enabled", !settings.backgroundPlayEnabled, branch)
            GeckoPreferenceController.setGeckoPref("nglayout.initialpaint.delay", 0, branch)
            GeckoPreferenceController.setGeckoPref("nglayout.initialpaint.delay_in_oopif", 0, branch)
            GeckoPreferenceController.setGeckoPref("gfx.color_management.mode", 2, branch)
            GeckoPreferenceController.setGeckoPref("gfx.color_management.enablev4", true, branch)
            // Match active display refresh rate (90/120/144 Hz) and hardware compositing for smooth scrolling.
            GeckoPreferenceController.setGeckoPref("layout.frame_rate", -1, branch)
            GeckoPreferenceController.setGeckoPref("gfx.webrender.all", true, branch)
            GeckoPreferenceController.setGeckoPref("layers.acceleration.force-enabled", renderProfile.forceLayerAcceleration, branch)
        }
    }

    fun setTemporaryHttpsOnlyBypass(bypass: Boolean) {
        if (temporaryHttpsBypassActive == bypass) return
        temporaryHttpsBypassActive = bypass
        val rt = runtime ?: return
        SafeUtils.safeRun(TAG) {
            val mode = if (!bypass && lastAppliedSettings.httpsOnlyEnabled) {
                GeckoRuntimeSettings.HTTPS_ONLY
            } else {
                GeckoRuntimeSettings.ALLOW_ALL
            }
            rt.settings.setAllowInsecureConnections(mode)
        }
    }

    fun triggerReaderModeOnActiveSession(): Boolean {
        val port = helperPort ?: return false
        return SafeUtils.safeCall(TAG, false) {
            port.postMessage(JSONObject().put("action", "toggle_reader"))
            true
        }
    }

    fun sendExtractTranslateNodes(requestId: Int, reset: Boolean = false): Boolean {
        val port = helperPort ?: return false
        return SafeUtils.safeCall(TAG, false) {
            port.postMessage(
                JSONObject()
                    .put("action", "extract_translate_nodes")
                    .put("requestId", requestId)
                    .put("reset", reset)
            )
            true
        }
    }

    fun sendApplyTranslatedNodes(requestId: Int, items: List<com.example.core.TranslateNodePayload>): Boolean {
        val port = helperPort ?: return false
        return SafeUtils.safeCall(TAG, false) {
            val arr = org.json.JSONArray()
            for (item in items) {
                arr.put(JSONObject().put("id", item.id).put("text", item.text))
            }
            port.postMessage(
                JSONObject()
                    .put("action", "apply_translated_nodes")
                    .put("requestId", requestId)
                    .put("items", arr)
            )
            true
        }
    }

    fun sendRestoreOriginalNodes(): Boolean {
        val port = helperPort ?: return false
        return SafeUtils.safeCall(TAG, false) {
            port.postMessage(JSONObject().put("action", "restore_original_nodes"))
            true
        }
    }

    fun closePlayerOverlay(): Boolean {
        val port = helperPort ?: return false
        return SafeUtils.safeCall(TAG, false) {
            port.postMessage(JSONObject().put("action", "close_player_overlay"))
            true
        }
    }

    fun cancelCrossfade(reason: String = "manual"): Boolean {
        val port = helperPort ?: return false
        return SafeUtils.safeCall(TAG, false) {
            port.postMessage(
                JSONObject()
                    .put("action", "cancel_crossfade")
                    .put("reason", reason)
            )
            true
        }
    }

    fun sendVideoCommand(
        command: String,
        value: Double? = null,
        qualityId: String? = null,
        wasPlaying: Boolean? = null
    ): Boolean {
        val port = helperPort ?: return false
        return SafeUtils.safeCall(TAG, false) {
            val payload = JSONObject()
                .put("action", "video_command")
                .put("command", command)
            if (value != null && value.isFinite()) {
                payload.put("value", value)
            }
            if (!qualityId.isNullOrBlank()) {
                payload.put("qualityId", qualityId)
            }
            if (wasPlaying != null) {
                payload.put("wasPlaying", wasPlaying)
            }
            port.postMessage(payload)
            true
        }
    }

    fun notifyFullscreenState(active: Boolean) {
        val port = helperPort ?: return
        SafeUtils.safeRun(TAG) {
            port.postMessage(
                JSONObject()
                    .put("action", "fullscreen_state")
                    .put("active", active)
            )
        }
    }

    fun notifyStandaloneAppMode(active: Boolean, appUrl: String) {
        val port = helperPort ?: return
        SafeUtils.safeRun(TAG) {
            val host = GoogleDomainPolicy.normalizeHost(appUrl)
            port.postMessage(
                JSONObject()
                    .put("action", "standalone_app_mode")
                    .put("active", active)
                    .put("host", host)
                    .put("appUrl", appUrl)
            )
        }
    }

    fun notifyYtmNativeMiniState(active: Boolean) {
        val port = helperPort ?: run {
            lastSentYtmNativeMini = null
            return
        }
        if (lastSentYtmNativeMini == active) return
        SafeUtils.safeRun(TAG) {
            port.postMessage(
                JSONObject()
                    .put("action", "apply_ytm_native_mini")
                    .put("active", active)
            )
            lastSentYtmNativeMini = active
        }
    }

    fun forceNotifyYtmNativeMiniState(active: Boolean) {
        lastSentYtmNativeMini = null
        notifyYtmNativeMiniState(active)
    }

    fun fetchUrlForDownload(
        context: Context,
        settings: BrowserSettings,
        url: String,
        onResponse: (WebResponse) -> Unit,
        onError: (String) -> Unit
    ) {
        val rt = getOrCreateRuntime(context, settings)
        if (rt == null) {
            onError("Engine is not ready yet.")
            return
        }
        SafeUtils.safeRun(TAG) {
            val executor = GeckoWebExecutor(rt)
            executor.fetch(WebRequest(url)).accept(
                { resp ->
                    if (resp != null) onResponse(resp)
                    else onError("No response body for download.")
                },
                { err ->
                    SafeUtils.safeLog(TAG, "GeckoWebExecutor fetch failed", err)
                    onError(err?.message ?: "Download request failed.")
                }
            )
        }
    }

    fun clearBrowsingData(
        clearCookies: Boolean,
        clearCache: Boolean,
        clearSiteData: Boolean,
        onDone: (Boolean) -> Unit
    ) {
        val rt = runtime
        if (rt == null) {
            onDone(true)
            return
        }
        SafeUtils.safeRun(TAG) {
            var flags = 0L
            if (clearCookies) flags = flags or StorageController.ClearFlags.COOKIES
            if (clearCache) flags = flags or StorageController.ClearFlags.ALL_CACHES
            if (clearSiteData) flags = flags or StorageController.ClearFlags.SITE_DATA
            if (clearCache || clearSiteData) {
                sessionVideoBufferCache.clearSession()
            }
            if (flags == 0L) {
                onDone(true)
                return@safeRun
            }
            rt.storageController.clearData(flags).accept(
                { onDone(true) },
                { err ->
                    SafeUtils.safeLog(TAG, "clearData error", err)
                    onDone(false)
                }
            )
        }
    }

    fun getGeckoVersion(): String {
        return SafeUtils.safeCall(TAG, "Luma Engine") {
            val ver = org.mozilla.geckoview.BuildConfig.MOZ_APP_VERSION
            val build = org.mozilla.geckoview.BuildConfig.MOZ_APP_BUILDID
            "Luma Engine $ver ($build)"
        }
    }

    private fun setupWebExtensions(rt: GeckoRuntime) {
        SafeUtils.safeRun(TAG) {
            val controller = rt.webExtensionController

            controller.installBuiltIn("resource://android/assets/extensions/luma_helper/").accept(
                { ext ->
                    SafeUtils.safeRun(TAG) {
                        ext?.setMessageDelegate(object : WebExtension.MessageDelegate {
                            override fun onConnect(port: WebExtension.Port) {
                                SafeUtils.safeRun(TAG) {
                                    if (port.name == "lumaHelper") {
                                        helperPort = port
                                        lastSentYtmNativeMini = null
                                        port.setDelegate(object : WebExtension.PortDelegate {
                                            override fun onPortMessage(message: Any, port: WebExtension.Port) {
                                                SafeUtils.safeRun(TAG) {
                                                    val obj = message as? JSONObject ?: return@safeRun
                                                    when (obj.optString("type")) {
                                                        "user_tap_context" -> {
                                                            recordUserTapContext(
                                                                UserTapContext(
                                                                    pageUrl = obj.optString("pageUrl", ""),
                                                                    href = obj.optString("href", ""),
                                                                    isVisibleLink = obj.optBoolean("isVisibleLink", false),
                                                                    isOverlayTrap = obj.optBoolean("isOverlayTrap", false),
                                                                    isInteractiveButton = obj.optBoolean("isInteractiveButton", false),
                                                                    timestampMs = System.currentTimeMillis(),
                                                                    isDownloadTarget = obj.optBoolean("isDownloadTarget", false),
                                                                    isAuthOrPaymentTarget = obj.optBoolean("isAuthOrPaymentTarget", false),
                                                                    targetBlank = obj.optBoolean("targetBlank", false),
                                                                    isVideoPlayerTap = obj.optBoolean("isVideoPlayerTap", false),
                                                                    videoCurrentTimeSec = obj.optDouble("videoCurrentTimeSec", -1.0),
                                                                    isContinueOrDownloadButton = obj.optBoolean("isContinueOrDownloadButton", false),
                                                                    tapId = obj.optLong("tapId", 0L),
                                                                    recoveredFromOverlay = obj.optBoolean("recoveredFromOverlay", false)
                                                                )
                                                            )
                                                        }
                                                        "ad_blocked" -> {
                                                            onAdBlockedListener?.invoke(
                                                                obj.optString("pageUrl", ""),
                                                                obj.optString("blockedUrl", ""),
                                                                obj.optString("kind", "network")
                                                            )
                                                        }
                                                        "video_state" -> {
                                                            onVideoStateListener?.invoke(obj)
                                                        }
                                                        "video_probe_result" -> {
                                                            onVideoProbeListener?.invoke(obj)
                                                        }
                                                        "ytm_av_switch" -> {
                                                            if (obj.optString("phase") == "start") {
                                                                com.example.media.MediaPlaybackBridge.beginTrackTransition(
                                                                    com.example.core.YouTubeMusicPolicy.AV_SWITCH_TRANSITION_MS
                                                                )
                                                            }
                                                        }
                                                        "ytm_ad_state" -> {
                                                            val phase = obj.optString("phase")
                                                            if (phase == "start") {
                                                                com.example.media.MediaPlaybackBridge.beginTrackTransition(
                                                                    com.example.core.YouTubeMusicPolicy.AV_SWITCH_TRANSITION_MS
                                                                )
                                                                val cur = com.example.media.MediaPlaybackBridge.mediaInfo.value
                                                                if (!cur.isAdPlaying) {
                                                                    com.example.media.MediaPlaybackBridge.updateMedia(cur.copy(isAdPlaying = true))
                                                                }
                                                            } else if (phase == "end") {
                                                                com.example.media.MediaPlaybackBridge.clearTrackTransition()
                                                                val cur = com.example.media.MediaPlaybackBridge.mediaInfo.value
                                                                if (cur.isAdPlaying) {
                                                                    com.example.media.MediaPlaybackBridge.updateMedia(cur.copy(isAdPlaying = false))
                                                                }
                                                            }
                                                        }
                                                        "ytm_player_ui_state" -> {
                                                            val cur = com.example.media.MediaPlaybackBridge.mediaInfo.value
                                                            val pageUrl = obj.optString("pageUrl", "").trim()
                                                            val isYtmEvent = com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(pageUrl) ||
                                                                (pageUrl.isBlank() && com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(cur.pageUrl))
                                                            if (!isYtmEvent) return@safeRun
                                                            if (!cur.isOfflineLocalOwner) {
                                                                val isOpen = obj.optBoolean("isOpen", cur.isPlayerPageExpanded)
                                                                val hasBar = obj.optBoolean("hasBar", false)
                                                                val title = obj.optString("title", "").trim()
                                                                val artist = obj.optString("artist", "").trim()
                                                                val artworkUrl = obj.optString("artworkUrl", "").trim()
                                                                val isAdPlaying = obj.optBoolean("isAdPlaying", false)
                                                                val durationSec = obj.optDouble("duration", -1.0)
                                                                val currentSec = obj.optDouble("currentTime", -1.0)
                                                                val paused = obj.optBoolean("paused", !cur.isPlaying)
                                                                val nextPosMs = if (currentSec.isFinite() && currentSec >= 0.0) (currentSec * 1000.0).toLong() else cur.positionMs
                                                                val nextDurMs = if (durationSec.isFinite() && durationSec > 0.0) (durationSec * 1000.0).toLong() else cur.durationMs
                                                                val nextArtworkUrl = artworkUrl.ifBlank { cur.artworkUrl }
                                                                val nextArtwork = if (artworkUrl.isNotBlank() && artworkUrl != cur.artworkUrl) null else cur.artwork
                                                                com.example.media.MediaPlaybackBridge.updateMedia(
                                                                    cur.copy(
                                                                        pageUrl = pageUrl.ifBlank { cur.pageUrl },
                                                                        isPlayerPageExpanded = isOpen,
                                                                        isAdPlaying = isAdPlaying,
                                                                        title = title.ifBlank { cur.title },
                                                                        artist = artist.ifBlank { cur.artist },
                                                                        artwork = nextArtwork,
                                                                        artworkUrl = nextArtworkUrl,
                                                                        positionMs = nextPosMs,
                                                                        durationMs = nextDurMs,
                                                                        isPlaying = if (hasBar || cur.isActive) !paused else cur.isPlaying,
                                                                        isActive = cur.isActive || (hasBar && title.isNotBlank())
                                                                    )
                                                                )
                                                            }
                                                            onYtmPlayerUiStateListener?.invoke(obj)
                                                        }
                                                        "ytm_save_offline_request" -> {
                                                            onYtmSaveOfflineRequestListener?.invoke(obj)
                                                        }
                                                        "ytm_crossfade_handoff" -> {
                                                            com.example.media.MediaPlaybackBridge.beginTrackTransition(
                                                                com.example.core.YouTubeMusicPolicy.AV_SWITCH_TRANSITION_MS
                                                            )
                                                        }
                                                        "video_command_ack" -> {
                                                            onVideoCommandAckListener?.invoke(
                                                                obj.optString("command", ""),
                                                                obj.optBoolean("handled", false),
                                                                obj.optDouble("currentTime", -1.0)
                                                            )
                                                        }
                                                        "request_headers_hint" -> {
                                                            recordRequestHeadersHint(
                                                                url = obj.optString("url", ""),
                                                                cookie = obj.optString("cookie", ""),
                                                                referer = obj.optString("referer", ""),
                                                                userAgent = obj.optString("userAgent", "")
                                                            )
                                                        }
                                                        "page_scroll_metrics" -> {
                                                            val pageUrl = obj.optString("pageUrl", "")
                                                            val scrollHeight = obj.optInt("scrollHeight", 0)
                                                            val viewportHeight = obj.optInt("viewportHeight", 0)
                                                            val scrollY = obj.optInt("scrollY", 0)
                                                            onPageScrollMetricsListener?.invoke(
                                                                pageUrl,
                                                                scrollHeight,
                                                                viewportHeight,
                                                                scrollY
                                                            )
                                                            onStandaloneScrollMetricsListener?.invoke(
                                                                pageUrl,
                                                                scrollY,
                                                                obj.optBoolean("atTop", scrollY <= 2),
                                                                obj.optBoolean("isShorts", false),
                                                                obj.optBoolean("isDraggingMedia", false)
                                                            )
                                                        }
                                                        "redirect_stub_detected" -> {
                                                            onRedirectStubDetectedListener?.invoke(
                                                                obj.optString("pageUrl", ""),
                                                                obj.optString("targetUrl", "")
                                                            )
                                                        }
                                                        "crossfade_state" -> {
                                                            onCrossfadeStateListener?.invoke(
                                                                obj.optString("phase", "IDLE"),
                                                                obj.optString("pageUrl", ""),
                                                                obj.optString("nextUrl", ""),
                                                                obj.optString("nextTitle", "")
                                                            )
                                                        }
                                                        "bg_media_ended" -> {
                                                            scheduleBackgroundAutoAdvance(
                                                                isMusic = obj.optBoolean("isMusic", false),
                                                                pageUrl = obj.optString("pageUrl", ""),
                                                                nextUrl = obj.optString("nextUrl", "")
                                                            )
                                                        }
                                                        "fullscreen_overlay_state" -> {
                                                            onFullscreenOverlayStateListener?.invoke(
                                                                obj.optString("pageUrl", ""),
                                                                obj.optBoolean("isOpen", false)
                                                            )
                                                        }
                                                        "fullscreen_exit_intent" -> {
                                                            onFullscreenExitIntentListener?.invoke(
                                                                obj.optString("pageUrl", "")
                                                            )
                                                        }
                                                        "dark_mode_status" -> {
                                                            val host = DarkWebsitePolicy.canonicalHostKey(obj.optString("host", ""))
                                                            if (host.isNotBlank()) {
                                                                val report = SiteDarkStatusReport(
                                                                    host = host,
                                                                    effectiveMode = obj.optString("effectiveMode", "off"),
                                                                    hasNativeDark = obj.optBoolean("hasNativeDark", false),
                                                                    matchMediaDark = obj.optBoolean("matchMediaDark", false),
                                                                    documentColorScheme = obj.optString("documentColorScheme", ""),
                                                                    fallbackReason = obj.optString("fallbackReason", ""),
                                                                    contrastPassRate = obj.optDouble("contrastPassRate", -1.0)
                                                                )
                                                                val current = _siteDarkStatusByHost.value
                                                                val next = if (current.size >= 120 && !current.containsKey(host)) {
                                                                    current.entries.drop(1).associate { it.key to it.value } + (host to report)
                                                                } else {
                                                                    current + (host to report)
                                                                }
                                                                _siteDarkStatusByHost.value = next
                                                                onDarkModeStatusListener?.invoke(report)
                                                            }
                                                        }
                                                        "pwa_manifest_detected" -> {
                                                            val pageUrl = obj.optString("pageUrl", "")
                                                            val host = DarkWebsitePolicy.canonicalHostKey(pageUrl)
                                                            if (host.isNotBlank() && WebAppPolicy.isSupportedShortcutUrl(pageUrl)) {
                                                                val iconsArr = obj.optJSONArray("icons")
                                                                val icons = mutableListOf<WebAppIconCandidate>()
                                                                if (iconsArr != null) {
                                                                    for (i in 0 until iconsArr.length().coerceAtMost(16)) {
                                                                        val item = iconsArr.optJSONObject(i) ?: continue
                                                                        val src = item.optString("src", "").trim()
                                                                        if (src.isBlank()) continue
                                                                        icons.add(
                                                                            WebAppIconCandidate(
                                                                                src = src,
                                                                                sizes = item.optString("sizes", ""),
                                                                                type = item.optString("type", ""),
                                                                                purpose = item.optString("purpose", "any")
                                                                            )
                                                                        )
                                                                    }
                                                                }
                                                                val info = WebAppManifestInfo(
                                                                    pageUrl = pageUrl,
                                                                    manifestUrl = obj.optString("manifestUrl", ""),
                                                                    name = obj.optString("name", ""),
                                                                    shortName = obj.optString("shortName", ""),
                                                                    startUrl = obj.optString("startUrl", pageUrl),
                                                                    scope = obj.optString("scope", ""),
                                                                    display = obj.optString("display", "browser"),
                                                                    themeColor = obj.optString("themeColor", ""),
                                                                    backgroundColor = obj.optString("backgroundColor", ""),
                                                                    icons = icons,
                                                                    fallbackIconUrl = obj.optString("fallbackIconUrl", ""),
                                                                    hasServiceWorker = obj.optBoolean("hasServiceWorker", false),
                                                                    isSecureContext = obj.optBoolean("isSecureContext", false)
                                                                )
                                                                val current = _detectedManifestByHost.value
                                                                val next = if (current.size >= 100 && !current.containsKey(host)) {
                                                                    current.entries.drop(1).associate { it.key to it.value } + (host to info)
                                                                } else {
                                                                    current + (host to info)
                                                                }
                                                                _detectedManifestByHost.value = next
                                                            }
                                                        }
                                                        "video_buffer_state" -> {
                                                            val mediaSrc = obj.optString("mediaSrc", "")
                                                            val rangesArr = obj.optJSONArray("bufferedRanges")
                                                            val parsedRanges = mutableListOf<Pair<Double, Double>>()
                                                            if (rangesArr != null) {
                                                                for (i in 0 until rangesArr.length().coerceAtMost(16)) {
                                                                    val pair = rangesArr.optJSONArray(i) ?: continue
                                                                    if (pair.length() >= 2) {
                                                                        parsedRanges.add(pair.optDouble(0, 0.0) to pair.optDouble(1, 0.0))
                                                                    }
                                                                }
                                                            }
                                                            val isOnline = obj.optBoolean("isOnline", true)
                                                            val waiting = obj.optBoolean("isWaitingForNetwork", false)
                                                            val isDrmOrLive = obj.optBoolean("isDrmLimited", false) ||
                                                                obj.optBoolean("isLiveStream", false)
                                                            val status = when {
                                                                !isOnline && waiting -> VideoBufferNetworkStatus.OFFLINE_WAITING_FOR_NETWORK
                                                                !isOnline -> VideoBufferNetworkStatus.OFFLINE_BUFFER_PLAYING
                                                                !_videoBufferState.value.isOnline && isOnline -> VideoBufferNetworkStatus.RECOVERED_ONLINE
                                                                else -> VideoBufferNetworkStatus.ONLINE_PLAYING
                                                            }
                                                            _videoBufferState.value = VideoBufferPlaybackState(
                                                                mediaIdentity = SessionVideoBufferCache.normalizeMediaIdentity(mediaSrc),
                                                                isOnline = isOnline,
                                                                currentTimeSec = obj.optDouble("currentTimeSec", 0.0),
                                                                durationSec = obj.optDouble("durationSec", -1.0),
                                                                bufferedEndSec = obj.optDouble("bufferedEndSec", 0.0),
                                                                bufferedRanges = parsedRanges,
                                                                isPlaying = obj.optBoolean("isPlaying", false),
                                                                isFullscreen = obj.optBoolean("isFullscreen", false),
                                                                isWaitingForNetwork = waiting,
                                                                isDrmOrLiveLimited = isDrmOrLive,
                                                                status = status
                                                            )
                                                        }
                                                        "reader_article_extracted" -> {
                                                            val ok = obj.optBoolean("ok", false)
                                                            val reason = obj.optString("reason", "")
                                                            val article = if (ok) {
                                                                com.example.core.ReaderArticleParser.parse(obj.optJSONObject("article"))
                                                            } else {
                                                                null
                                                            }
                                                            onReaderArticleExtracted?.invoke(ok && article != null, reason, article)
                                                        }
                                                        "translate_nodes_batch" -> {
                                                            val reqId = obj.optInt("requestId", 0)
                                                            val pageUrl = obj.optString("pageUrl", "")
                                                            val batchIdx = obj.optInt("batchIndex", 0)
                                                            val batchCount = obj.optInt("batchCount", 1).coerceAtLeast(1)
                                                            val totalNodes = obj.optInt("totalNodes", 0)
                                                            val isLast = obj.optBoolean("isLast", true)
                                                            val nodesArr = obj.optJSONArray("nodes")
                                                            val payload = mutableListOf<com.example.core.TranslateNodePayload>()
                                                            if (nodesArr != null) {
                                                                for (i in 0 until nodesArr.length()) {
                                                                    val n = nodesArr.optJSONObject(i) ?: continue
                                                                    val id = n.optInt("id", -1)
                                                                    val text = n.optString("text", "")
                                                                    if (id >= 0 && text.isNotEmpty()) {
                                                                        payload.add(com.example.core.TranslateNodePayload(id, text))
                                                                    }
                                                                }
                                                            }
                                                            onTranslateNodesBatch?.invoke(reqId, pageUrl, batchIdx, batchCount, totalNodes, payload, isLast)
                                                        }
                                                    }
                                                }
                                            }
                                        })
                                        pushPrivacyToExtension(lastAppliedSettings)
                                    }
                                }
                            }
                        }, "lumaHelper")
                    }
                },
                { err -> SafeUtils.safeLog(TAG, "Built-in helper install note", err) }
            )
        }
    }

    @Volatile
    private var latestFilterSnapshot: CompiledFilterSnapshot = CompiledFilterSnapshot()
    @Volatile
    private var cachedFilterJsonSnapshotRef: CompiledFilterSnapshot? = null
    private var cachedFilterDomainsJson: JSONArray = JSONArray()
    private var cachedFilterExceptionsJson: JSONArray = JSONArray()
    private var cachedCosmeticGlobalJson: JSONArray = JSONArray()
    private var cachedCosmeticByHostJson: JSONObject = JSONObject()
    private var cachedScriptletByHostJson: JSONObject = JSONObject()
    private val filterJsonLock = Any()

    fun applyFilterSnapshot(snapshot: CompiledFilterSnapshot) {
        latestFilterSnapshot = snapshot
        pushPrivacyToExtension(lastAppliedSettings)
    }

    private fun pushDarkModeToExtension(settings: BrowserSettings) {
        SafeUtils.safeRun(TAG) {
            val port = helperPort ?: return@safeRun
            val msg = JSONObject()
                .put("type", "apply_privacy")
                .put("darkModeEnabled", isDarkWebsiteThemeActive(settings))
                .put("forceDarkDisabledHosts", JSONArray(settings.forceDarkDisabledHosts.toList()))
                .put("learnedDarkFallbackHosts", JSONArray(settings.learnedDarkFallbackHosts.toList()))
                .put(
                    "siteDarkModes",
                    JSONObject().apply {
                        settings.siteDarkModes.forEach { (host, mode) ->
                            put(host, mode.id)
                        }
                    }
                )
                .put("backgroundPlayEnabled", settings.backgroundPlayEnabled)
                .put("crossfadeEnabled", settings.backgroundCrossfadeEnabled)
                .put("crossfadeSeconds", settings.backgroundCrossfadeSeconds)
            port.postMessage(msg)
        }
    }

    private fun ensureCachedFilterJson(snap: CompiledFilterSnapshot) {
        if (cachedFilterJsonSnapshotRef === snap) return
        synchronized(filterJsonLock) {
            if (cachedFilterJsonSnapshotRef === snap) return
            cachedFilterDomainsJson = JSONArray(snap.exportBlockedHostsForExtension())
            cachedFilterExceptionsJson = JSONArray(snap.exportExceptionHostsForExtension())
            cachedCosmeticGlobalJson = JSONArray(snap.exportGlobalCosmeticSelectors())
            cachedCosmeticByHostJson = JSONObject().apply {
                snap.exportCosmeticByHost().forEach { (host, selectors) ->
                    put(host, JSONArray(selectors))
                }
            }
            cachedScriptletByHostJson = JSONObject().apply {
                snap.exportScriptletsByHost().forEach { (host, names) ->
                    put(host, JSONArray(names))
                }
            }
            cachedFilterJsonSnapshotRef = snap
        }
    }

    private fun pushPrivacyToExtension(settings: BrowserSettings) {
        SafeUtils.safeRun(TAG) {
            val port = helperPort ?: return@safeRun
            val snap = latestFilterSnapshot
            ensureCachedFilterJson(snap)
            val msg = JSONObject()
                .put("type", "apply_privacy")
                .put("webRtcEnabled", settings.webRtcEnabled)
                .put("adBlockEnabled", true)
                .put("adDomains", JSONArray(PopupBlockerPolicy.blockedAdAndPopunderDomains.toList()))
                .put("videoAdDomains", JSONArray(PopupBlockerPolicy.blockedVideoAdDomains.toList()))
                .put("pathMarkers", JSONArray(PopupBlockerPolicy.fakeDownloadOrPopunderPathMarkers))
                .put("queryKeys", JSONArray(PopupBlockerPolicy.popupAdQueryKeys.toList()))
                .put("disabledAdHosts", JSONArray(disabledAdHosts.toList()))
                .put("filterDomains", cachedFilterDomainsJson)
                .put("filterExceptionDomains", cachedFilterExceptionsJson)
                .put("cosmeticGlobalSelectors", cachedCosmeticGlobalJson)
                .put("cosmeticByHost", cachedCosmeticByHostJson)
                .put("scriptletByHost", cachedScriptletByHostJson)
                .put(
                    "rememberedAdDomainsBySite",
                    JSONArray(PopupBlockerPolicy.exportRememberedRedirectDomains().toList())
                )
                .put("darkModeEnabled", isDarkWebsiteThemeActive(settings))
                .put("forceDarkDisabledHosts", JSONArray(settings.forceDarkDisabledHosts.toList()))
                .put("learnedDarkFallbackHosts", JSONArray(settings.learnedDarkFallbackHosts.toList()))
                .put(
                    "siteDarkModes",
                    JSONObject().apply {
                        settings.siteDarkModes.forEach { (host, mode) ->
                            put(host, mode.id)
                        }
                    }
                )
                .put("backgroundPlayEnabled", settings.backgroundPlayEnabled)
                .put("crossfadeEnabled", settings.backgroundCrossfadeEnabled)
                .put("crossfadeSeconds", settings.backgroundCrossfadeSeconds)
            port.postMessage(msg)
        }
    }

    internal fun resolveAntiTrackingFlags(isStrict: Boolean): Int {
        return if (isStrict) {
            ContentBlocking.AntiTracking.AD or
                ContentBlocking.AntiTracking.ANALYTIC or
                ContentBlocking.AntiTracking.SOCIAL or
                ContentBlocking.AntiTracking.CRYPTOMINING or
                ContentBlocking.AntiTracking.FINGERPRINTING or
                ContentBlocking.AntiTracking.STP
        } else {
            ContentBlocking.AntiTracking.AD or
                ContentBlocking.AntiTracking.ANALYTIC or
                ContentBlocking.AntiTracking.SOCIAL or
                ContentBlocking.AntiTracking.CRYPTOMINING
        }
    }

    internal fun buildContentBlockingSettings(settings: BrowserSettings): ContentBlocking.Settings {
        val isStrict = settings.privacyLevel == PrivacyLevel.STRICT
        return ContentBlocking.Settings.Builder()
            .enhancedTrackingProtectionLevel(
                if (isStrict) ContentBlocking.EtpLevel.STRICT else ContentBlocking.EtpLevel.DEFAULT
            )
            .enhancedTrackingProtectionCategory(
                if (isStrict) ContentBlocking.EtpCategory.STRICT else ContentBlocking.EtpCategory.STANDARD
            )
            .antiTracking(resolveAntiTrackingFlags(isStrict))
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .strictSocialTrackingProtection(isStrict)
            .allowListBaselineTrackingProtection(!isStrict)
            .allowListConvenienceTrackingProtection(!isStrict)
            .queryParameterStrippingEnabled(true)
            .queryParameterStrippingPrivateBrowsingEnabled(true)
            .queryParameterStrippingAllowList(*GoogleDomainPolicy.queryParamAllowlistArray)
            .build()
    }

    internal fun resolveTrrMode(settings: BrowserSettings): Int {
        return if (settings.dohProvider == DohProvider.OFF || activeDohUri(settings).isBlank()) {
            GeckoRuntimeSettings.TRR_MODE_DISABLED
        } else {
            // TRR_MODE_ONLY enforces DoH-only resolution so ISP DNS cannot silently hijack or block domains.
            GeckoRuntimeSettings.TRR_MODE_ONLY
        }
    }

    internal fun resolveTrrPrefInt(settings: BrowserSettings): Int {
        return if (settings.dohProvider == DohProvider.OFF || activeDohUri(settings).isBlank()) {
            5 // Off by user choice
        } else {
            3 // DoH-only (no silent fallback to native ISP DNS)
        }
    }

    private fun resolveColorScheme(mode: LumaThemeMode): Int {
        return when (mode) {
            LumaThemeMode.LUNAR_LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
            LumaThemeMode.DYNAMIC -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            else -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        }
    }

    internal fun buildRuntimeConfigYaml(settings: BrowserSettings): String {
        val isStrict = settings.privacyLevel == PrivacyLevel.STRICT
        val trrPref = resolveTrrPrefInt(settings)
        val dohUri = activeDohUri(settings)
        val bootstrap = activeBootstrapAddress(settings)
        val defaultProfile = MediaRenderHealthPolicy.BALANCED_PROFILE
        return buildString {
            appendLine("prefs:")
            appendLine("  media.peerconnection.enabled: ${settings.webRtcEnabled}")
            appendLine("  media.hardware-video-decoding.enabled: true")
            appendLine("  media.hardware-video-decoding.force-enabled: ${defaultProfile.forceHardwareDecode}")
            appendLine("  media.av1.enabled: true")
            appendLine("  media.av1.use-dav1d: true")
            appendLine("  media.mediasource.enabled: true")
            appendLine("  media.mediasource.audio.enabled: true")
            appendLine("  media.mediasource.mp4.enabled: true")
            appendLine("  media.mediasource.vp9.enabled: true")
            appendLine("  media.mediasource.webm.enabled: true")
            appendLine("  media.opus.enabled: true")
            appendLine("  media.flac.enabled: true")
            appendLine("  media.ogg.enabled: true")
            appendLine("  media.wave.enabled: true")
            appendLine("  media.hls.enabled: true")
            appendLine("  media.cubeb.output_voice_routing: false")
            appendLine("  media.audio.max_channels: 8")
            appendLine("  media.mediasource.eviction_threshold.audio: ${defaultProfile.audioEvictionThresholdBytes}")
            appendLine("  media.mediasource.eviction_threshold.video: ${defaultProfile.videoEvictionThresholdBytes}")
            appendLine("  media.cache_size: ${defaultProfile.mediaCacheSizeKb}")
            appendLine("  media.video-queue.default-size: ${defaultProfile.videoQueueDefaultSize}")
            appendLine("  media.cache_readahead_limit: ${defaultProfile.cacheReadaheadLimitSec}")
            appendLine("  media.cache_resume_threshold: ${defaultProfile.cacheResumeThresholdSec}")
            appendLine("  media.suspend-bkgnd-video.enabled: ${!settings.backgroundPlayEnabled}")
            appendLine("  nglayout.initialpaint.delay: 0")
            appendLine("  nglayout.initialpaint.delay_in_oopif: 0")
            appendLine("  gfx.color_management.mode: 2")
            appendLine("  gfx.color_management.enablev4: true")
            appendLine("  gfx.canvas.accelerated: true")
            appendLine("  layout.frame_rate: -1")
            appendLine("  gfx.webrender.all: true")
            appendLine("  layers.acceleration.force-enabled: ${defaultProfile.forceLayerAcceleration}")
            appendLine("  privacy.resistFingerprinting: $isStrict")
            appendLine("  privacy.resistFingerprinting.pbmode: $isStrict")
            appendLine("  privacy.fingerprintingProtection: $isStrict")
            appendLine("  privacy.baselineFingerprintingProtection: $isStrict")
            appendLine("  network.trr.mode: $trrPref")
            if (dohUri.isNotBlank()) {
                appendLine("  network.trr.uri: \"$dohUri\"")
            }
            if (bootstrap.isNotBlank()) {
                appendLine("  network.trr.bootstrapAddr: \"$bootstrap\"")
            }
            val darkActive = isDarkWebsiteThemeActive(settings)
            val contentOverride = when (settings.themeMode) {
                LumaThemeMode.LUNAR_LIGHT -> 1
                LumaThemeMode.DYNAMIC -> if (systemDarkMode) 0 else 1
                else -> 0
            }
            val bgHex = if (darkActive) "#000000" else "#FFFFFF"
            appendLine("  layout.css.prefers-color-scheme.content-override: $contentOverride")
            appendLine("  ui.systemUsesDarkTheme: ${if (darkActive) 1 else 0}")
            appendLine("  browser.display.background_color: \"$bgHex\"")
            appendLine("  network.trr.wait-for-portal: false")
            appendLine("  network.trr.request_timeout_ms: 2500")
            appendLine("  network.trr.request_timeout_mode_trronly_ms: 3200")
            appendLine("  network.trr.retry_on_error: true")
            appendLine("  network.dnsCacheExpirationGracePeriod: 0")
            appendLine("  network.trr.excluded-domains: \"${dohExcludedDomains.joinToString(",")}\"")
            appendLine("  network.http.http3.enable: true")
            appendLine("  network.dns.echconfig.enabled: true")
            appendLine("  network.dns.http3_echconfig.enabled: true")
            appendLine("  network.dns.echconfig.fallback_to_origin_when_all_failed: true")
            appendLine("  intl.accept_languages: \"${buildAcceptLanguagesHeader(resolveSystemLocaleTags())}\"")
            appendLine("  security.mixed_content.block_active_content: true")
            appendLine("  security.mixed_content.upgrade_display_content: true")
            appendLine("  dom.security.https_only_mode: ${settings.httpsOnlyEnabled}")
            appendLine("  dom.security.https_only_mode_pbm: ${settings.httpsOnlyEnabled}")
            appendLine("  network.http.referer.XOriginTrimmingPolicy: 2")
            appendLine("  privacy.query_stripping.enabled: true")
            appendLine("  privacy.query_stripping.enabled.pbmode: true")
            appendLine("  privacy.sanitize.sanitizeOnShutdown: false")
            appendLine("  network.prefetch-next: false")
            appendLine("  network.predictor.enabled: false")
            appendLine("  dom.disable_open_during_load: ${settings.blockPopupsEnabled}")
            appendLine("  dom.popup_maximum: 3")
            appendLine("  dom.popup_allowed_events: \"click dblclick\"")
        }
    }

    private fun writeRuntimeConfigYaml(context: Context, settings: BrowserSettings): String? {
        return SafeUtils.safeCall(TAG, null) {
            val file = File(context.filesDir, "luma-geckoview-config.yaml")
            file.writeText(buildRuntimeConfigYaml(settings))
            file.absolutePath
        }
    }
}
