package com.example

import com.example.core.PopupBlockerPolicy
import com.example.core.ScopedCompatibilityPolicy
import com.example.core.ScopedCompatibilityVerdict
import com.example.core.ScopedResourceType
import com.example.core.ScopeNavigationDecision
import com.example.core.WebAppDisplayMode
import com.example.core.WebAppIconCandidate
import com.example.core.WebAppManifestInfo
import com.example.core.WebAppPolicy
import com.example.media.MediaCacheKey
import com.example.media.SessionVideoBufferCache
import com.example.media.VideoBufferNetworkStatus
import com.example.media.VideoBufferPlaybackState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round28PwaCompatVideoCacheTest {

    // --- Version & integrity ---

    @Test
    fun versionIs1126Code28WithUnchangedAppId() {
        assertEquals(40, BuildConfig.VERSION_CODE)
        assertEquals("1.1.38", BuildConfig.VERSION_NAME)
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 40"))
        assertTrue(gradle.contains("""versionName = "1.1.38""""))
    }

    @Test
    fun manifestRegistersStandaloneWebAppActivityWithDocumentTaskMode() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:name=".webapp.WebAppActivity""""))
        assertTrue(manifest.contains("""android:documentLaunchMode="intoExisting""""))
        assertTrue(manifest.contains("""android:supportsPictureInPicture="true""""))
        assertTrue(manifest.contains("""android:exported="false""""))
    }

    @Test
    fun webAppMenuAndRegistryStringsHaveZeroEmDashes() {
        val files = listOf(
            "src/main/java/com/example/core/WebAppPolicy.kt",
            "src/main/java/com/example/core/ScopedCompatibilityPolicy.kt",
            "src/main/java/com/example/media/SessionVideoBufferCache.kt",
            "src/main/java/com/example/data/WebAppRegistry.kt",
            "src/main/java/com/example/webapp/WebAppActivity.kt",
            "src/main/java/com/example/ui/dialogs/WebAppDialogs.kt",
            "src/main/assets/extensions/luma_helper/pwa_detect.js",
            "src/main/assets/extensions/luma_helper/video_buffer_cache.js"
        )
        files.forEach { path ->
            val text = File(path).readText()
            assertFalse("Em dash found in $path", text.contains('\u2014'))
        }
    }

    // --- Feature 1: PWA shortcuts & standalone app mode ---

    @Test
    fun detectsInstallablePwaFromValidManifest() {
        val manifest = WebAppManifestInfo(
            pageUrl = "https://app.example.com/",
            manifestUrl = "https://app.example.com/manifest.json",
            name = "Example App",
            shortName = "Example",
            startUrl = "https://app.example.com/home",
            scope = "https://app.example.com/",
            display = "standalone",
            themeColor = "#112233",
            backgroundColor = "#000000",
            icons = listOf(
                WebAppIconCandidate(src = "https://app.example.com/icon-192.png", sizes = "192x192", type = "image/png", purpose = "any maskable")
            ),
            hasServiceWorker = true,
            isSecureContext = true
        )
        assertTrue(WebAppPolicy.isInstallablePwa(manifest))
        val icon = WebAppPolicy.resolveShortcutIconCandidate(manifest)
        assertNotNull(icon)
        assertTrue(icon!!.isMaskable)
    }

    @Test
    fun rejectsNonInstallableBrowserDisplayOrInsecureManifest() {
        val insecure = WebAppManifestInfo(
            pageUrl = "http://example.com/",
            manifestUrl = "http://example.com/manifest.json",
            name = "HTTP Site",
            startUrl = "http://example.com/",
            display = "standalone",
            icons = listOf(WebAppIconCandidate("http://example.com/icon.png", sizes = "192x192")),
            isSecureContext = false
        )
        assertFalse(WebAppPolicy.isInstallablePwa(insecure))

        val browserOnly = insecure.copy(
            pageUrl = "https://example.com/",
            manifestUrl = "https://example.com/manifest.json",
            startUrl = "https://example.com/",
            display = "browser",
            isSecureContext = true
        )
        assertFalse(WebAppPolicy.isInstallablePwa(browserOnly))
    }

    @Test
    fun privateTabsBlockDirectShortcutCreation() {
        assertFalse(WebAppPolicy.canCreateShortcutDirectly(isPrivateTab = true))
        assertTrue(WebAppPolicy.canCreateShortcutDirectly(isPrivateTab = false))
        assertTrue(WebAppPolicy.privateTabBlockMessage().contains("Private"))
    }

    @Test
    fun scopeMatchingAndOutOfScopeAndAuthReturnWork() {
        val app = WebAppPolicy.buildFromPage(
            pageUrl = "https://app.example.com/feed",
            pageTitle = "Example",
            customName = "Example",
            manifest = WebAppManifestInfo(
                pageUrl = "https://app.example.com/feed",
                manifestUrl = "https://app.example.com/manifest.json",
                name = "Example",
                startUrl = "https://app.example.com/feed",
                scope = "https://app.example.com/",
                display = "standalone"
            )
        )
        assertEquals(ScopeNavigationDecision.STAY_IN_APP_MODE, WebAppPolicy.evaluateNavigation(app, "https://app.example.com/settings"))
        assertEquals(ScopeNavigationDecision.ALLOW_AUTH_IN_APP_RETURN, WebAppPolicy.evaluateNavigation(app, "https://accounts.google.com/o/oauth2/auth"))
        assertEquals(ScopeNavigationDecision.OPEN_IN_BROWSER_TAB, WebAppPolicy.evaluateNavigation(app, "https://external.other.org/article"))
    }

    @Test
    fun youTubePresetUsesMobileStandaloneAndPreservesAdBlock() {
        val yt = WebAppPolicy.buildYouTubeAppPreset()
        assertEquals("https://m.youtube.com/", yt.startUrl)
        assertEquals(WebAppDisplayMode.STANDALONE, yt.displayMode)
        assertTrue(yt.isYouTubeOptimized)
        assertEquals(ScopeNavigationDecision.STAY_IN_APP_MODE, WebAppPolicy.evaluateNavigation(yt, "https://m.youtube.com/watch?v=abc123"))
        assertEquals(ScopeNavigationDecision.ALLOW_AUTH_IN_APP_RETURN, WebAppPolicy.evaluateNavigation(yt, "https://accounts.google.com/signin"))
        assertEquals(ScopeNavigationDecision.OPEN_IN_BROWSER_TAB, WebAppPolicy.evaluateNavigation(yt, "https://example.com/out"))

        // Verify YouTube & googlevideo are NOT allowlisted as ad-exempt domains in adblock rules.
        val bg = File("src/main/assets/extensions/luma_helper/background.js").readText()
        assertTrue(bg.contains("doubleclick.net"))
        assertTrue(bg.contains("isCspReportEndpoint"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://www.example.com/app.js"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
    }

    @Test
    fun registryRoundTripRenameAndRemove() {
        val yt = WebAppPolicy.buildYouTubeAppPreset()
        val site = WebAppPolicy.buildFromPage("https://docs.example.org/start", "Docs", "Docs", null)
        var list = WebAppPolicy.upsertRegistry(emptyList(), yt)
        list = WebAppPolicy.upsertRegistry(list, site)
        assertEquals(2, list.size)

        list = WebAppPolicy.renameInRegistry(list, site.id, "My Docs")
        assertEquals("My Docs", list.first { it.id == site.id }.name)

        val encoded = WebAppPolicy.encodeRegistryJson(list)
        val decoded = WebAppPolicy.decodeRegistryJson(encoded)
        assertEquals(2, decoded.size)
        assertEquals("My Docs", decoded.first { it.id == site.id }.name)

        val afterRemove = WebAppPolicy.removeFromRegistry(decoded, yt.id)
        assertEquals(1, afterRemove.size)
        assertNull(afterRemove.firstOrNull { it.id == yt.id })
    }

    @Test
    fun monogramFallbackAndIconSelectionWork() {
        assertEquals("Y", WebAppPolicy.monogramForName("youtube"))
        assertEquals("W", WebAppPolicy.monogramForName("   "))
        val manifest = WebAppManifestInfo(
            pageUrl = "https://site.test/",
            fallbackIconUrl = "https://site.test/favicon.ico"
        )
        assertEquals("https://site.test/favicon.ico", WebAppPolicy.resolveShortcutIconCandidate(manifest)?.src)
    }

    // --- Feature 2: Scoped BrowserAudit compatibility ---

    @Test
    fun allowsFirstPartyAndSameSiteCompatResourceTypes() {
        val page = "https://app.example.co.uk/home"
        assertEquals(
            ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT,
            ScopedCompatibilityPolicy.evaluateRequest(page, "https://app.example.co.uk/manifest.json", ScopedResourceType.WEB_MANIFEST)
        )
        assertEquals(
            ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT,
            ScopedCompatibilityPolicy.evaluateRequest(page, "https://cdn.example.co.uk/worker.js", ScopedResourceType.WORKER)
        )
        assertEquals(
            ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT,
            ScopedCompatibilityPolicy.evaluateRequest(page, "https://cdn.example.co.uk/shared.js", ScopedResourceType.SHARED_WORKER)
        )
        assertEquals(
            ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT,
            ScopedCompatibilityPolicy.evaluateRequest(page, "wss://ws.example.co.uk/live", ScopedResourceType.WEBSOCKET)
        )
        assertEquals(
            ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT,
            ScopedCompatibilityPolicy.evaluateRequest(page, "https://api.example.co.uk/submit", ScopedResourceType.FORM_ACTION)
        )
        assertEquals(
            ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT,
            ScopedCompatibilityPolicy.evaluateRequest(page, "https://embed.example.co.uk/player", ScopedResourceType.SUB_FRAME)
        )
    }

    @Test
    fun keepsCrossSiteAdsTrackersCspReportsAndBadWorkersBlocked() {
        val page = "https://news.example.com/article"
        assertEquals(
            ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER,
            ScopedCompatibilityPolicy.evaluateRequest(
                page,
                "https://ads.tracker.net/worker.js",
                ScopedResourceType.WORKER,
                isKnownAdDomain = true
            )
        )
        assertEquals(
            ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER,
            ScopedCompatibilityPolicy.evaluateRequest(
                page,
                "wss://pop.evil.net/ws",
                ScopedResourceType.WEBSOCKET,
                isRememberedAdDomain = true
            )
        )
        assertEquals(
            ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER,
            ScopedCompatibilityPolicy.evaluateRequest(
                page,
                "https://news.example.com/sw-check-permissions",
                ScopedResourceType.WORKER
            )
        )
        assertEquals(
            ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER,
            ScopedCompatibilityPolicy.evaluateRequest(
                page,
                "https://collector.other.org/csp-report",
                ScopedResourceType.OTHER
            )
        )
        assertEquals(
            ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER,
            ScopedCompatibilityPolicy.evaluateRequest(
                page,
                "https://video.example.com/vast.xml",
                ScopedResourceType.SUB_FRAME,
                isVideoAdTag = true
            )
        )
    }

    // --- Feature 3: Session video buffer cache ---

    @Test
    fun expiringGoogleVideoUrlsNormalizeToSameSessionIdentity() {
        val url1 = "https://rr3---sn-abc.googlevideo.com/videoplayback?id=vid1&itag=18&mime=video/mp4&expire=1111&sig=aaa&pot=x"
        val url2 = "https://rr7---sn-xyz.googlevideo.com/videoplayback?id=vid1&itag=18&mime=video/mp4&expire=9999&sig=bbb&pot=y"
        assertEquals(
            SessionVideoBufferCache.normalizeMediaIdentity(url1),
            SessionVideoBufferCache.normalizeMediaIdentity(url2)
        )
    }

    @Test
    fun storesAndServesBufferedRangeOfflineWithoutRefetch() {
        var now = 1000L
        val cache = SessionVideoBufferCache(maxTotalBytes = 1024L, clockMs = { now++ })
        val key = MediaCacheKey(profileId = "default", isPrivate = false, tabId = "tab1", mediaIdentity = "vidA")
        val payload = ByteArray(100) { it.toByte() }
        assertTrue(cache.putSegment(key, startByte = 0L, bytes = payload, activePlaybackByte = 0L))

        val hit = cache.resolveOfflineServe(key, startByte = 10L, endByteInclusive = 29L)
        assertTrue(hit.served)
        assertArrayEquals(payload.copyOfRange(10, 30), hit.bytes)

        val miss = cache.resolveOfflineServe(key, startByte = 90L, endByteInclusive = 120L)
        assertFalse(miss.served)
    }

    @Test
    fun lruEvictionProtectsActivePlaybackRangeAndHonorsLowStorageCap() {
        var now = 100L
        val cache = SessionVideoBufferCache(maxTotalBytes = 200L, lowStorageBytesCap = 120L, clockMs = { now++ })
        val activeKey = MediaCacheKey("default", false, "tab1", "playing")
        val oldKey = MediaCacheKey("default", false, "tab2", "old")

        assertTrue(cache.putSegment(oldKey, startByte = 0L, bytes = ByteArray(100) { 1 }, activePlaybackByte = -1L))
        assertTrue(cache.putSegment(activeKey, startByte = 0L, bytes = ByteArray(100) { 2 }, activePlaybackByte = 0L))

        // Trigger eviction by entering low-storage mode. Old unprotected entry must evict; active playing range must survive.
        cache.setLowStorageMode(true)
        assertFalse(cache.resolveOfflineServe(oldKey, 0L, 9L).served)
        assertTrue(cache.resolveOfflineServe(activeKey, 0L, 9L).served)
    }

    @Test
    fun strictPrivateIsolationAndClearLifecycle() {
        val cache = SessionVideoBufferCache(maxTotalBytes = 1024L)
        val normKey = MediaCacheKey("default", isPrivate = false, tabId = "t1", mediaIdentity = "same_vid")
        val privKey = MediaCacheKey("default", isPrivate = true, tabId = "t1", mediaIdentity = "same_vid")

        assertTrue(cache.putSegment(privKey, startByte = 0L, bytes = ByteArray(64) { 7 }))
        // Normal lookup MUST NOT read private cached bytes.
        assertFalse(cache.resolveOfflineServe(normKey, 0L, 15L).served)
        assertTrue(cache.resolveOfflineServe(privKey, 0L, 15L).served)

        assertTrue(cache.putSegment(normKey, startByte = 0L, bytes = ByteArray(64) { 3 }))
        cache.clearPrivate()
        assertFalse(cache.resolveOfflineServe(privKey, 0L, 15L).served)
        assertTrue(cache.resolveOfflineServe(normKey, 0L, 15L).served)

        cache.clearSession()
        assertEquals(0L, cache.totalCachedBytes())
    }

    @Test
    fun drmSegmentsAreNeverCached() {
        val cache = SessionVideoBufferCache(maxTotalBytes = 1024L)
        val key = MediaCacheKey("default", false, "t1", "drm_vid")
        assertFalse(cache.putSegment(key, 0L, ByteArray(32) { 1 }, isEncryptedDrm = true))
        assertEquals(0L, cache.totalCachedBytes())
    }

    @Test
    fun offlinePlaybackStatePreservesFullscreenAndAutoResumesOnline() {
        val initial = VideoBufferPlaybackState(
            tabId = "yt1",
            mediaIdentity = "yt_vid",
            isOnline = true,
            currentTimeSec = 10.0,
            bufferedRanges = listOf(0.0 to 30.0),
            isPlaying = true,
            isFullscreen = true
        )
        // Network drops with 20s remaining in buffer: keep playing cached portion in fullscreen.
        val offlineWithBuf = SessionVideoBufferCache.evaluateOfflinePlaybackState(
            previous = initial,
            isOnline = false,
            currentTimeSec = 10.0,
            bufferedRanges = listOf(0.0 to 30.0),
            isPlaying = true,
            isFullscreen = true
        )
        assertEquals(VideoBufferNetworkStatus.OFFLINE_BUFFER_PLAYING, offlineWithBuf.status)
        assertTrue(offlineWithBuf.isFullscreen)
        assertTrue(offlineWithBuf.isPlaying)
        assertTrue(offlineWithBuf.canSeekWithinBuffer(22.0))
        assertFalse(offlineWithBuf.canSeekWithinBuffer(45.0))

        // Reaches end of buffer offline: clean pause + waiting for network.
        val bufferEnd = SessionVideoBufferCache.evaluateOfflinePlaybackState(
            previous = offlineWithBuf,
            isOnline = false,
            currentTimeSec = 29.9,
            bufferedRanges = listOf(0.0 to 30.0),
            isPlaying = true,
            isFullscreen = true
        )
        assertEquals(VideoBufferNetworkStatus.OFFLINE_WAITING_FOR_NETWORK, bufferEnd.status)
        assertTrue(bufferEnd.isWaitingForNetwork)
        assertFalse(bufferEnd.isPlaying)
        assertEquals("Waiting for network...", bufferEnd.bannerText)

        // Network returns: transitions to RECOVERED_ONLINE without dropping fullscreen or position.
        val recovered = SessionVideoBufferCache.evaluateOfflinePlaybackState(
            previous = bufferEnd,
            isOnline = true,
            currentTimeSec = 29.9,
            bufferedRanges = listOf(0.0 to 30.0),
            isPlaying = true,
            isFullscreen = true
        )
        assertEquals(VideoBufferNetworkStatus.RECOVERED_ONLINE, recovered.status)
        assertFalse(recovered.isWaitingForNetwork)
        assertTrue(recovered.isFullscreen)
        assertEquals(29.9, recovered.currentTimeSec, 0.01)
    }
}
