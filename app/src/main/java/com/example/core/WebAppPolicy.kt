package com.example.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URI
import java.util.Locale
import java.util.UUID

enum class WebAppDisplayMode(val id: String, val label: String) {
    STANDALONE("standalone", "Standalone"),
    FULLSCREEN("fullscreen", "Fullscreen"),
    MINIMAL_UI("minimal-ui", "Minimal UI"),
    BROWSER("browser", "Browser shortcut");

    val isAppMode: Boolean
        get() = this != BROWSER

    companion object {
        fun fromRaw(raw: String?): WebAppDisplayMode {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "standalone" -> STANDALONE
                "fullscreen" -> FULLSCREEN
                "minimal-ui", "minimal_ui" -> MINIMAL_UI
                "browser" -> BROWSER
                else -> STANDALONE
            }
        }
    }
}

data class WebAppIconCandidate(
    val src: String,
    val sizes: String = "",
    val type: String = "",
    val purpose: String = "any"
) {
    val maxSizePx: Int
        get() {
            if (sizes.isBlank()) return 0
            if (sizes.equals("any", ignoreCase = true)) return 512
            return sizes.split(Regex("\\s+"))
                .mapNotNull { token ->
                    val parts = token.lowercase(Locale.ROOT).split("x")
                    if (parts.size == 2) {
                        parts[0].toIntOrNull()?.coerceAtLeast(parts[1].toIntOrNull() ?: 0)
                    } else null
                }
                .maxOrNull() ?: 0
        }

    val isMaskable: Boolean
        get() = purpose.lowercase(Locale.ROOT).contains("maskable")

    val isRasterPreferred: Boolean
        get() {
            val lowerType = type.lowercase(Locale.ROOT)
            val lowerSrc = src.lowercase(Locale.ROOT)
            return lowerType.contains("png") || lowerType.contains("webp") ||
                lowerType.contains("jpeg") || lowerType.contains("jpg") ||
                lowerSrc.endsWith(".png") || lowerSrc.endsWith(".webp") ||
                lowerSrc.endsWith(".jpg") || lowerSrc.endsWith(".jpeg")
        }
}

data class WebAppManifestInfo(
    val pageUrl: String,
    val manifestUrl: String = "",
    val name: String = "",
    val shortName: String = "",
    val startUrl: String = "",
    val scope: String = "",
    val display: String = "standalone",
    val themeColor: String = "",
    val backgroundColor: String = "",
    val icons: List<WebAppIconCandidate> = emptyList(),
    val fallbackIconUrl: String = "",
    val hasServiceWorker: Boolean = false,
    val isSecureContext: Boolean = false,
    val detectedAtMs: Long = System.currentTimeMillis()
) {
    val bestDisplayName: String
        get() = shortName.trim().ifBlank { name.trim() }
            .ifBlank { UrlUtils.extractHost(pageUrl).ifBlank { "Web App" } }
            .take(30)
}

data class InstalledWebApp(
    val id: String,
    val name: String,
    val startUrl: String,
    val scope: String,
    val displayMode: WebAppDisplayMode,
    val themeColorHex: String = "",
    val backgroundColorHex: String = "",
    val iconUrl: String = "",
    val iconFilePath: String = "",
    val isMaskableIcon: Boolean = false,
    val isInstallablePwa: Boolean = false,
    val isYouTubeOptimized: Boolean = false,
    val hasServiceWorker: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastOpenedAtMs: Long = 0L
)

enum class ScopeNavigationDecision {
    STAY_IN_APP_MODE,
    ALLOW_AUTH_IN_APP_RETURN,
    OPEN_IN_BROWSER_TAB
}

object WebAppPolicy {
    const val YOUTUBE_APP_ID = "luma_pwa_youtube"
    const val YOUTUBE_MOBILE_START_URL = "https://m.youtube.com/"
    const val YOUTUBE_SCOPE = "https://m.youtube.com/"
    const val YOUTUBE_THEME_HEX = "#0F0F0F"
    const val YOUTUBE_BG_HEX = "#0F0F0F"
    const val YOUTUBE_MUSIC_APP_ID = "luma_pwa_youtube_music"
    const val YOUTUBE_MUSIC_START_URL = "https://music.youtube.com/"
    const val YOUTUBE_MUSIC_SCOPE = "https://music.youtube.com/"
    const val YOUTUBE_MUSIC_THEME_HEX = "#030303"
    const val YOUTUBE_MUSIC_BG_HEX = "#030303"
    private const val MAX_REGISTRY_SIZE = 100

    private val AUTH_RETURN_HOSTS = setOf(
        "accounts.google.com",
        "myaccount.google.com",
        "accounts.youtube.com",
        "oauth2.googleapis.com",
        "consent.youtube.com",
        "login.microsoftonline.com",
        "appleid.apple.com",
        "github.com",
        "auth0.com",
        "okta.com"
    )

    fun isInstallablePwa(info: WebAppManifestInfo): Boolean {
        val hasManifest = info.manifestUrl.isNotBlank()
        val hasName = info.name.isNotBlank() || info.shortName.isNotBlank()
        val hasStartUrl = info.startUrl.isNotBlank() && isSupportedShortcutUrl(info.startUrl)
        val hasIcon = info.icons.any { it.src.isNotBlank() && (it.maxSizePx >= 144 || it.sizes.equals("any", true) || it.sizes.isBlank()) }
        val appDisplay = WebAppDisplayMode.fromRaw(info.display).isAppMode
        val secure = info.isSecureContext || info.pageUrl.lowercase(Locale.ROOT).startsWith("https://")
        return secure && hasManifest && hasName && hasStartUrl && appDisplay && (hasIcon || info.hasServiceWorker)
    }

    fun isSupportedShortcutUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isBlank()) return false
        return true
    }

    fun canCreateShortcutDirectly(isPrivateTab: Boolean): Boolean = !isPrivateTab

    fun privateTabBlockMessage(): String {
        return "Private tabs cannot add Home screen shortcuts directly because the URL would be saved outside private browsing."
    }

    fun resolveShortcutIconCandidate(info: WebAppManifestInfo): WebAppIconCandidate? {
        if (info.icons.isEmpty()) {
            return info.fallbackIconUrl.trim().takeIf { it.isNotBlank() }?.let {
                WebAppIconCandidate(src = it, sizes = "64x64")
            }
        }
        val ranked = info.icons
            .filter { it.src.isNotBlank() && !it.src.trim().startsWith("javascript:", true) }
            .sortedWith(
                compareByDescending<WebAppIconCandidate> { it.isRasterPreferred }
                    .thenByDescending { it.isMaskable }
                    .thenByDescending { it.maxSizePx in 180..512 }
                    .thenByDescending { it.maxSizePx }
            )
        return ranked.firstOrNull() ?: info.fallbackIconUrl.trim().takeIf { it.isNotBlank() }?.let {
            WebAppIconCandidate(src = it, sizes = "64x64")
        }
    }

    fun resolveAbsoluteUrl(baseUrl: String, relativeOrAbsolute: String): String {
        val candidate = relativeOrAbsolute.trim()
        if (candidate.isBlank()) return ""
        return runCatching {
            val resolved = URI(baseUrl).resolve(candidate).toString()
            if (resolved.startsWith("https://", true) || resolved.startsWith("http://", true)) {
                resolved
            } else {
                ""
            }
        }.getOrDefault("")
    }

    fun deriveDefaultScope(startUrl: String): String {
        val uri = runCatching { URI(startUrl) }.getOrNull() ?: return startUrl
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return startUrl
        val authority = uri.rawAuthority ?: return startUrl
        return "$scheme://$authority/"
    }

    fun isInScope(scope: String, targetUrl: String, isYouTubeApp: Boolean = false): Boolean {
        val targetUri = runCatching { URI(targetUrl.trim()) }.getOrNull() ?: return false
        val targetScheme = targetUri.scheme?.lowercase(Locale.ROOT) ?: return false
        val targetHost = targetUri.host?.lowercase(Locale.ROOT)?.removeSuffix(".") ?: return false
        if (targetScheme != "https" && targetScheme != "http") return false

        if (isYouTubeApp && isYoutubeAppHost(targetHost)) {
            return true
        }

        val scopeUri = runCatching { URI(scope.trim()) }.getOrNull() ?: return false
        val scopeScheme = scopeUri.scheme?.lowercase(Locale.ROOT) ?: return false
        val scopeHost = scopeUri.host?.lowercase(Locale.ROOT)?.removeSuffix(".") ?: return false
        if (targetScheme != scopeScheme) return false
        if (targetHost != scopeHost) return false

        val scopePort = effectivePort(scopeUri)
        val targetPort = effectivePort(targetUri)
        if (scopePort != targetPort) return false

        val scopePath = scopeUri.rawPath.orEmpty().ifBlank { "/" }
        val targetPath = targetUri.rawPath.orEmpty().ifBlank { "/" }
        return targetPath.startsWith(scopePath)
    }

    fun isAuthHostForReturn(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT)?.removeSuffix(".") }.getOrNull().orEmpty()
        if (host.isBlank()) return false
        return AUTH_RETURN_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    fun evaluateNavigation(app: InstalledWebApp, targetUrl: String): ScopeNavigationDecision {
        if (!isSupportedShortcutUrl(targetUrl)) return ScopeNavigationDecision.OPEN_IN_BROWSER_TAB
        if (isInScope(app.scope, targetUrl, isYouTubeApp = app.isYouTubeOptimized)) {
            return ScopeNavigationDecision.STAY_IN_APP_MODE
        }
        if (isAuthHostForReturn(targetUrl)) {
            return ScopeNavigationDecision.ALLOW_AUTH_IN_APP_RETURN
        }
        return ScopeNavigationDecision.OPEN_IN_BROWSER_TAB
    }

    fun isYoutubeMusicHost(hostOrUrl: String): Boolean {
        val lower = hostOrUrl.trim().lowercase(Locale.ROOT)
        val host = if (lower.contains("://")) {
            runCatching { URI(lower).host?.lowercase(Locale.ROOT)?.removeSuffix(".") }.getOrNull().orEmpty()
        } else {
            lower.substringBefore('/').substringBefore(':').removeSuffix(".")
        }
        return host == "music.youtube.com"
    }

    fun isYoutubeAppHost(hostOrUrl: String): Boolean {
        val lower = hostOrUrl.trim().lowercase(Locale.ROOT)
        val host = if (lower.contains("://")) {
            runCatching { URI(lower).host?.lowercase(Locale.ROOT)?.removeSuffix(".") }.getOrNull().orEmpty()
        } else {
            lower.substringBefore('/').substringBefore(':').removeSuffix(".")
        }
        if (host == "ads.youtube.com" || host == "ad.youtube.com") return false
        return host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be"
    }

    fun buildYouTubeAppPreset(
        name: String = "YouTube",
        iconUrl: String = "",
        iconFilePath: String = ""
    ): InstalledWebApp {
        return InstalledWebApp(
            id = YOUTUBE_APP_ID,
            name = sanitizeAppName(name, "YouTube"),
            startUrl = YOUTUBE_MOBILE_START_URL,
            scope = YOUTUBE_SCOPE,
            displayMode = WebAppDisplayMode.STANDALONE,
            themeColorHex = YOUTUBE_THEME_HEX,
            backgroundColorHex = YOUTUBE_BG_HEX,
            iconUrl = iconUrl,
            iconFilePath = iconFilePath,
            isMaskableIcon = true,
            isInstallablePwa = true,
            isYouTubeOptimized = true,
            hasServiceWorker = true
        )
    }

    fun buildYouTubeMusicAppPreset(
        name: String = "YouTube Music",
        iconUrl: String = "",
        iconFilePath: String = ""
    ): InstalledWebApp {
        return InstalledWebApp(
            id = YOUTUBE_MUSIC_APP_ID,
            name = sanitizeAppName(name, "YouTube Music"),
            startUrl = YOUTUBE_MUSIC_START_URL,
            scope = YOUTUBE_MUSIC_SCOPE,
            displayMode = WebAppDisplayMode.STANDALONE,
            themeColorHex = YOUTUBE_MUSIC_THEME_HEX,
            backgroundColorHex = YOUTUBE_MUSIC_BG_HEX,
            iconUrl = iconUrl,
            iconFilePath = iconFilePath,
            isMaskableIcon = true,
            isInstallablePwa = true,
            isYouTubeOptimized = true,
            hasServiceWorker = true
        )
    }

    fun buildFromPage(
        pageUrl: String,
        pageTitle: String,
        customName: String,
        manifest: WebAppManifestInfo?,
        preferredIconUrl: String = "",
        preferredIconFilePath: String = ""
    ): InstalledWebApp {
        val cleanPageUrl = UrlUtils.stripUserinfo(pageUrl.trim())
        if (isYoutubeMusicHost(cleanPageUrl)) {
            return buildYouTubeMusicAppPreset(
                name = customName.ifBlank { "YouTube Music" },
                iconUrl = preferredIconUrl.ifBlank { manifest?.let { resolveShortcutIconCandidate(it)?.src }.orEmpty() },
                iconFilePath = preferredIconFilePath
            )
        }
        val isYt = isYoutubeAppHost(cleanPageUrl)
        if (isYt) {
            return buildYouTubeAppPreset(
                name = customName.ifBlank { "YouTube" },
                iconUrl = preferredIconUrl.ifBlank { manifest?.let { resolveShortcutIconCandidate(it)?.src }.orEmpty() },
                iconFilePath = preferredIconFilePath
            )
        }
        val resolvedStart = manifest?.startUrl?.takeIf { it.isNotBlank() }
            ?.let { resolveAbsoluteUrl(cleanPageUrl, it) }
            ?.takeIf { isSupportedShortcutUrl(it) }
            ?: cleanPageUrl
        val resolvedScope = manifest?.scope?.takeIf { it.isNotBlank() }
            ?.let { resolveAbsoluteUrl(resolvedStart, it) }
            ?.takeIf { isSupportedShortcutUrl(it) }
            ?: deriveDefaultScope(resolvedStart)
        val installable = manifest != null && isInstallablePwa(manifest)
        val displayMode = when {
            manifest != null -> WebAppDisplayMode.fromRaw(manifest.display)
            else -> WebAppDisplayMode.STANDALONE
        }
        val candidateIcon = manifest?.let { resolveShortcutIconCandidate(it) }
        val resolvedIconUrl = preferredIconUrl.ifBlank {
            candidateIcon?.src?.let { resolveAbsoluteUrl(manifest?.manifestUrl?.ifBlank { cleanPageUrl } ?: cleanPageUrl, it) }.orEmpty()
        }
        val fallbackTitle = pageTitle.ifBlank { manifest?.bestDisplayName.orEmpty() }
            .ifBlank { UrlUtils.extractHost(cleanPageUrl) }
        return InstalledWebApp(
            id = "luma_pwa_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            name = sanitizeAppName(customName, fallbackTitle),
            startUrl = resolvedStart,
            scope = resolvedScope,
            displayMode = displayMode,
            themeColorHex = sanitizeHexColor(manifest?.themeColor.orEmpty()),
            backgroundColorHex = sanitizeHexColor(manifest?.backgroundColor.orEmpty()),
            iconUrl = resolvedIconUrl,
            iconFilePath = preferredIconFilePath,
            isMaskableIcon = candidateIcon?.isMaskable == true,
            isInstallablePwa = installable,
            isYouTubeOptimized = false,
            hasServiceWorker = manifest?.hasServiceWorker == true
        )
    }

    fun sanitizeAppName(raw: String, fallback: String): String {
        val cleaned = raw.replace(Regex("[\\r\\n\\t]+"), " ").trim()
        val chosen = cleaned.ifBlank { fallback.trim() }.ifBlank { "Web App" }
        return chosen.take(30)
    }

    fun sanitizeHexColor(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val hex = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
        return when {
            Regex("^#[0-9A-Fa-f]{6}$").matches(hex) -> hex.uppercase(Locale.ROOT)
            Regex("^#[0-9A-Fa-f]{8}$").matches(hex) -> hex.uppercase(Locale.ROOT)
            Regex("^#[0-9A-Fa-f]{3}$").matches(hex) -> {
                val r = hex[1]
                val g = hex[2]
                val b = hex[3]
                "#$r$r$g$g$b$b".uppercase(Locale.ROOT)
            }
            else -> ""
        }
    }

    fun monogramForName(name: String): String {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return "W"
        val ch = cleaned.firstOrNull { it.isLetterOrDigit() } ?: cleaned.first()
        return ch.uppercaseChar().toString()
    }

    fun upsertRegistry(existing: List<InstalledWebApp>, app: InstalledWebApp): List<InstalledWebApp> {
        val withoutMatch = existing.filterNot { it.id == app.id || it.startUrl == app.startUrl }
        return (listOf(app) + withoutMatch).take(MAX_REGISTRY_SIZE)
    }

    fun renameInRegistry(existing: List<InstalledWebApp>, id: String, newName: String): List<InstalledWebApp> {
        return existing.map { app ->
            if (app.id == id) {
                app.copy(name = sanitizeAppName(newName, app.name))
            } else {
                app
            }
        }
    }

    fun removeFromRegistry(existing: List<InstalledWebApp>, id: String): List<InstalledWebApp> {
        return existing.filterNot { it.id == id }
    }

    fun encodeRegistryJson(apps: List<InstalledWebApp>): String {
        val array = buildJsonArray {
            apps.take(MAX_REGISTRY_SIZE).forEach { app ->
                add(
                    buildJsonObject {
                        put("id", app.id)
                        put("name", app.name)
                        put("startUrl", app.startUrl)
                        put("scope", app.scope)
                        put("displayMode", app.displayMode.id)
                        put("themeColorHex", app.themeColorHex)
                        put("backgroundColorHex", app.backgroundColorHex)
                        put("iconUrl", app.iconUrl)
                        put("iconFilePath", app.iconFilePath)
                        put("isMaskableIcon", app.isMaskableIcon)
                        put("isInstallablePwa", app.isInstallablePwa)
                        put("isYouTubeOptimized", app.isYouTubeOptimized)
                        put("hasServiceWorker", app.hasServiceWorker)
                        put("createdAtMs", app.createdAtMs)
                        put("lastOpenedAtMs", app.lastOpenedAtMs)
                    }
                )
            }
        }
        return array.toString()
    }

    fun decodeRegistryJson(raw: String): List<InstalledWebApp> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = Json.parseToJsonElement(raw).jsonArray
            val result = mutableListOf<InstalledWebApp>()
            for (element in array) {
                val obj = element as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val startUrl = obj["startUrl"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (id.isBlank() || !isSupportedShortcutUrl(startUrl)) continue
                result.add(
                    InstalledWebApp(
                        id = id,
                        name = sanitizeAppName(
                            obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            UrlUtils.extractHost(startUrl)
                        ),
                        startUrl = startUrl,
                        scope = obj["scope"]?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotBlank() } ?: deriveDefaultScope(startUrl),
                        displayMode = WebAppDisplayMode.fromRaw(
                            obj["displayMode"]?.jsonPrimitive?.contentOrNull ?: "standalone"
                        ),
                        themeColorHex = sanitizeHexColor(
                            obj["themeColorHex"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        ),
                        backgroundColorHex = sanitizeHexColor(
                            obj["backgroundColorHex"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        ),
                        iconUrl = obj["iconUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        iconFilePath = obj["iconFilePath"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        isMaskableIcon = obj["isMaskableIcon"]?.jsonPrimitive?.booleanOrNull ?: false,
                        isInstallablePwa = obj["isInstallablePwa"]?.jsonPrimitive?.booleanOrNull ?: false,
                        isYouTubeOptimized = obj["isYouTubeOptimized"]?.jsonPrimitive?.booleanOrNull ?: false,
                        hasServiceWorker = obj["hasServiceWorker"]?.jsonPrimitive?.booleanOrNull ?: false,
                        createdAtMs = obj["createdAtMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                        lastOpenedAtMs = obj["lastOpenedAtMs"]?.jsonPrimitive?.longOrNull ?: 0L
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun effectivePort(uri: URI): Int {
        if (uri.port != -1) return uri.port
        return if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
    }
}
