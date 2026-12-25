package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.core.BrowserSettings
import com.example.core.DohProvider
import com.example.core.LumaThemeMode
import com.example.core.PermissionDefaultMode
import com.example.core.PrivacyLevel
import com.example.core.SafeUtils
import com.example.core.SearchEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

class SettingsStore(context: Context) {

    private val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler {
            SafeUtils.safeLog("SettingsStore", "Corrupted settings recovered with defaults")
            emptyPreferences()
        },
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        produceFile = { context.applicationContext.preferencesDataStoreFile("luma_settings") }
    )

    private object Keys {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val PRIVACY_LEVEL = stringPreferencesKey("privacy_level")
        val WEBRTC_ENABLED = booleanPreferencesKey("webrtc_enabled")
        val DOH_PROVIDER = stringPreferencesKey("doh_provider")
        val CUSTOM_DOH_URI = stringPreferencesKey("custom_doh_uri")
        val HTTPS_ONLY = booleanPreferencesKey("https_only")
        val BLOCK_POPUPS = booleanPreferencesKey("block_popups")
        val POPUP_ALLOWED_SITES = stringSetPreferencesKey("popup_allowed_sites")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TEXT_ZOOM = intPreferencesKey("default_text_zoom")
        val SHORTCUTS_SEEDED_ONCE = booleanPreferencesKey("shortcuts_seeded_once")
        val SHORTCUTS_SEEDED_V119_BD_TRAVEL = booleanPreferencesKey("shortcuts_seeded_v119_bd_travel")
        val SHORTCUTS_MIGRATED_REMOVE_BD_RAILWAY = booleanPreferencesKey("shortcuts_migrated_v121_remove_bd_railway")
        val SHORTCUTS_MIGRATED_HEAVENS_TO_NEWSTODAY = booleanPreferencesKey("shortcuts_migrated_v132_heavens_to_newstoday")
        val SITE_SETTINGS_SEEDED_ONCE = booleanPreferencesKey("site_settings_seeded_once")
        val ACTIVE_TAB_ID = stringPreferencesKey("active_tab_id")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val UPDATE_CACHE_ETAG = stringPreferencesKey("update_cache_etag")
        val UPDATE_CACHE_JSON = stringPreferencesKey("update_cache_json")
        val ENTRY_UPDATE_PROMPTS_ENABLED = booleanPreferencesKey("entry_update_prompts_enabled")
        val LAST_UPDATE_PROMPT_DISMISSED_MS = longPreferencesKey("last_update_prompt_dismissed_ms")
        val REMEMBERED_REDIRECT_AD_DOMAINS = stringSetPreferencesKey("remembered_redirect_ad_domains")
        val REMEMBERED_DOH_PROVIDERS = stringSetPreferencesKey("remembered_doh_providers")
        val FORCE_DARK_DISABLED_HOSTS = stringSetPreferencesKey("force_dark_disabled_hosts")
        val SITE_DARK_MODES = stringSetPreferencesKey("site_dark_modes")
        val LEARNED_DARK_FALLBACK_HOSTS = stringSetPreferencesKey("learned_dark_fallback_hosts")
        val PERM_DEFAULT_LOCATION = stringPreferencesKey("perm_default_location")
        val PERM_DEFAULT_CAMERA = stringPreferencesKey("perm_default_camera")
        val PERM_DEFAULT_MICROPHONE = stringPreferencesKey("perm_default_microphone")
        val PERM_DEFAULT_NOTIFICATIONS = stringPreferencesKey("perm_default_notifications")
        val BACKGROUND_PLAY_ENABLED = booleanPreferencesKey("background_play_enabled")
        val BACKGROUND_CROSSFADE_ENABLED = booleanPreferencesKey("background_crossfade_enabled")
        val BACKGROUND_CROSSFADE_SECONDS = intPreferencesKey("background_crossfade_seconds")
        val CONFIRM_BEFORE_EXIT = booleanPreferencesKey("confirm_before_exit")
        val PREFER_MAX_AUDIO_QUALITY = booleanPreferencesKey("prefer_max_audio_quality")
        val AUDIO_EQ_ENABLED = booleanPreferencesKey("audio_eq_enabled")
        val AUDIO_EQ_PRESET = stringPreferencesKey("audio_eq_preset")
        val AUDIO_EQ_BANDS = stringPreferencesKey("audio_eq_bands")
        val AUDIO_LOUDNESS_ENABLED = booleanPreferencesKey("audio_loudness_enabled")
        val AUDIO_LOUDNESS_GAIN_MB = intPreferencesKey("audio_loudness_gain_mb")
        val SPATIAL_AUDIO_ENABLED = booleanPreferencesKey("spatial_audio_enabled")
        val AOD_AUDIO_VISUAL_ENABLED = booleanPreferencesKey("aod_audio_visual_enabled")
        val LOCK_SCREEN_VFX_ENABLED = booleanPreferencesKey("lock_screen_vfx_enabled")
        val ENHANCED_VIDEO_PLAYER_ENABLED = booleanPreferencesKey("enhanced_video_player_enabled")
        val LAST_SEEN_TIP_INDEX = intPreferencesKey("last_seen_tip_index")
    }

    val settingsFlow: Flow<BrowserSettings> = dataStore.data
        .catch { e ->
            if (e is IOException) {
                SafeUtils.safeLog("SettingsStore", "IOException reading settings", e)
                emit(emptyPreferences())
            } else {
                SafeUtils.safeLog("SettingsStore", "Unexpected settings error", e)
                emit(emptyPreferences())
            }
        }
        .map { prefs ->
            BrowserSettings(
                searchEngine = SearchEngine.fromId(prefs[Keys.SEARCH_ENGINE]),
                privacyLevel = PrivacyLevel.fromId(prefs[Keys.PRIVACY_LEVEL]),
                webRtcEnabled = prefs[Keys.WEBRTC_ENABLED] ?: false,
                dohProvider = DohProvider.fromId(prefs[Keys.DOH_PROVIDER]),
                customDohUri = prefs[Keys.CUSTOM_DOH_URI] ?: "",
                httpsOnlyEnabled = prefs[Keys.HTTPS_ONLY] ?: true,
                blockPopupsEnabled = prefs[Keys.BLOCK_POPUPS] ?: true,
                popupAllowedSites = prefs[Keys.POPUP_ALLOWED_SITES] ?: emptySet(),
                themeMode = LumaThemeMode.fromId(prefs[Keys.THEME_MODE]),
                defaultTextZoomPercent = (prefs[Keys.TEXT_ZOOM] ?: 100).coerceIn(50, 200),
                entryUpdatePromptsEnabled = prefs[Keys.ENTRY_UPDATE_PROMPTS_ENABLED] ?: true,
                forceDarkDisabledHosts = prefs[Keys.FORCE_DARK_DISABLED_HOSTS] ?: emptySet(),
                siteDarkModes = com.example.core.DarkWebsitePolicy.decodeSiteDarkModes(
                    prefs[Keys.SITE_DARK_MODES] ?: emptySet()
                ),
                learnedDarkFallbackHosts = prefs[Keys.LEARNED_DARK_FALLBACK_HOSTS] ?: emptySet(),
                locationPermissionDefault = PermissionDefaultMode.fromId(prefs[Keys.PERM_DEFAULT_LOCATION]),
                cameraPermissionDefault = PermissionDefaultMode.fromId(prefs[Keys.PERM_DEFAULT_CAMERA]),
                microphonePermissionDefault = PermissionDefaultMode.fromId(prefs[Keys.PERM_DEFAULT_MICROPHONE]),
                notificationsPermissionDefault = PermissionDefaultMode.fromId(prefs[Keys.PERM_DEFAULT_NOTIFICATIONS]),
                backgroundPlayEnabled = prefs[Keys.BACKGROUND_PLAY_ENABLED] ?: true,
                backgroundCrossfadeEnabled = prefs[Keys.BACKGROUND_CROSSFADE_ENABLED] ?: true,
                backgroundCrossfadeSeconds = (prefs[Keys.BACKGROUND_CROSSFADE_SECONDS]
                    ?: com.example.core.CrossfadeConfig.DEFAULT_LEAD_SECONDS)
                    .coerceIn(
                        com.example.core.CrossfadeConfig.MIN_LEAD_SECONDS,
                        com.example.core.CrossfadeConfig.MAX_LEAD_SECONDS
                    ),
                confirmBeforeExit = prefs[Keys.CONFIRM_BEFORE_EXIT] ?: true,
                preferMaxAudioQuality = prefs[Keys.PREFER_MAX_AUDIO_QUALITY] ?: true,
                audioEqEnabled = prefs[Keys.AUDIO_EQ_ENABLED] ?: false,
                audioEqPreset = com.example.core.AudioEqPreset.fromId(prefs[Keys.AUDIO_EQ_PRESET]),
                audioEqBandLevelsDb = com.example.core.AudioQualityPolicy.decodeBands(prefs[Keys.AUDIO_EQ_BANDS]),
                audioLoudnessEnabled = prefs[Keys.AUDIO_LOUDNESS_ENABLED] ?: false,
                audioLoudnessGainMb = com.example.core.AudioQualityPolicy.clampLoudnessMb(
                    prefs[Keys.AUDIO_LOUDNESS_GAIN_MB] ?: com.example.core.AudioQualityPolicy.DEFAULT_LOUDNESS_MB
                ),
                spatialAudioEnabled = prefs[Keys.SPATIAL_AUDIO_ENABLED] ?: false,
                aodAudioVisualEnabled = prefs[Keys.AOD_AUDIO_VISUAL_ENABLED] ?: true,
                lockScreenVfxEnabled = prefs[Keys.LOCK_SCREEN_VFX_ENABLED] ?: true,
                enhancedVideoPlayerEnabled = prefs[Keys.ENHANCED_VIDEO_PLAYER_ENABLED] ?: false,
                lastSeenTipIndex = (prefs[Keys.LAST_SEEN_TIP_INDEX] ?: 0).coerceAtLeast(0)
            )
        }

    suspend fun getSnapshot(): BrowserSettings = SafeUtils.safeCall("SettingsStore", BrowserSettings()) {
        settingsFlow.first()
    }

    suspend fun isShortcutsSeeded(): Boolean = SafeUtils.safeCall("SettingsStore", false) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.SHORTCUTS_SEEDED_ONCE] == true
    }

    suspend fun markShortcutsSeeded() = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.SHORTCUTS_SEEDED_ONCE] = true }
    }

    suspend fun isBdTravelShortcutsSeeded(): Boolean = SafeUtils.safeCall("SettingsStore", false) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.SHORTCUTS_SEEDED_V119_BD_TRAVEL] == true
    }

    suspend fun markBdTravelShortcutsSeeded() = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.SHORTCUTS_SEEDED_V119_BD_TRAVEL] = true }
    }

    suspend fun isBdRailwayShortcutRemoved(): Boolean = SafeUtils.safeCall("SettingsStore", false) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.SHORTCUTS_MIGRATED_REMOVE_BD_RAILWAY] == true
    }

    suspend fun markBdRailwayShortcutRemoved() = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.SHORTCUTS_MIGRATED_REMOVE_BD_RAILWAY] = true }
    }

    suspend fun isHeavensAboveReplacedWithNewsToday(): Boolean = SafeUtils.safeCall("SettingsStore", false) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.SHORTCUTS_MIGRATED_HEAVENS_TO_NEWSTODAY] == true
    }

    suspend fun markHeavensAboveReplacedWithNewsToday() = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.SHORTCUTS_MIGRATED_HEAVENS_TO_NEWSTODAY] = true }
    }

    suspend fun isSiteSettingsSeeded(): Boolean = SafeUtils.safeCall("SettingsStore", false) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.SITE_SETTINGS_SEEDED_ONCE] == true
    }

    suspend fun markSiteSettingsSeeded() = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.SITE_SETTINGS_SEEDED_ONCE] = true }
    }

    suspend fun getSavedActiveTabId(): String? = SafeUtils.safeCall("SettingsStore", null) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.ACTIVE_TAB_ID]
    }

    suspend fun saveActiveTabId(tabId: String?) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit {
            if (tabId != null) it[Keys.ACTIVE_TAB_ID] = tabId else it.remove(Keys.ACTIVE_TAB_ID)
        }
    }

    suspend fun getLastUpdateCheckMs(): Long = SafeUtils.safeCall("SettingsStore", 0L) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
    }

    suspend fun setLastUpdateCheckMs(timestampMs: Long) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setSearchEngine(engine: SearchEngine) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.SEARCH_ENGINE] = engine.id }
    }

    suspend fun setPrivacyLevel(level: PrivacyLevel) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.PRIVACY_LEVEL] = level.id }
    }

    suspend fun setWebRtcEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.WEBRTC_ENABLED] = enabled }
    }

    suspend fun setDohProvider(provider: DohProvider, customUri: String? = null) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit {
            it[Keys.DOH_PROVIDER] = provider.id
            if (customUri != null) {
                it[Keys.CUSTOM_DOH_URI] = customUri
            }
        }
    }

    suspend fun getUpdateCache(): Pair<String?, String?> = SafeUtils.safeCall("SettingsStore", null to null) {
        val prefs = dataStore.data.catch { emit(emptyPreferences()) }.first()
        prefs[Keys.UPDATE_CACHE_ETAG] to prefs[Keys.UPDATE_CACHE_JSON]
    }

    suspend fun saveUpdateCache(etag: String?, json: String?) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit {
            if (!etag.isNullOrBlank()) it[Keys.UPDATE_CACHE_ETAG] = etag else it.remove(Keys.UPDATE_CACHE_ETAG)
            if (!json.isNullOrBlank()) it[Keys.UPDATE_CACHE_JSON] = json else it.remove(Keys.UPDATE_CACHE_JSON)
        }
    }

    suspend fun setBlockPopupsEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.BLOCK_POPUPS] = enabled }
    }

    suspend fun allowPopupsForSite(canonicalHost: String) = SafeUtils.safeRun("SettingsStore") {
        val clean = com.example.core.PopupBlockerPolicy.canonicalSiteHost(canonicalHost)
        if (clean.isBlank()) return@safeRun
        dataStore.edit { prefs ->
            val current = prefs[Keys.POPUP_ALLOWED_SITES] ?: emptySet()
            prefs[Keys.POPUP_ALLOWED_SITES] = current + clean
        }
    }

    suspend fun disallowPopupsForSite(canonicalHost: String) = SafeUtils.safeRun("SettingsStore") {
        val clean = com.example.core.PopupBlockerPolicy.canonicalSiteHost(canonicalHost)
        if (clean.isBlank()) return@safeRun
        dataStore.edit { prefs ->
            val current = prefs[Keys.POPUP_ALLOWED_SITES] ?: emptySet()
            prefs[Keys.POPUP_ALLOWED_SITES] = current.filterNot {
                com.example.core.PopupBlockerPolicy.canonicalSiteHost(it) == clean
            }.toSet()
        }
    }

    suspend fun setHttpsOnlyEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.HTTPS_ONLY] = enabled }
    }

    suspend fun setThemeMode(mode: LumaThemeMode) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setDefaultTextZoom(percent: Int) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.TEXT_ZOOM] = percent.coerceIn(50, 200) }
    }

    suspend fun setEntryUpdatePromptsEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.ENTRY_UPDATE_PROMPTS_ENABLED] = enabled }
    }

    suspend fun getLastUpdatePromptDismissedMs(): Long = SafeUtils.safeCall("SettingsStore", 0L) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.LAST_UPDATE_PROMPT_DISMISSED_MS] ?: 0L
    }

    suspend fun setLastUpdatePromptDismissedMs(timestampMs: Long) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.LAST_UPDATE_PROMPT_DISMISSED_MS] = timestampMs }
    }

    suspend fun getRememberedRedirectAdDomains(): Set<String> = SafeUtils.safeCall("SettingsStore", emptySet()) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.REMEMBERED_REDIRECT_AD_DOMAINS] ?: emptySet()
    }

    suspend fun saveRememberedRedirectAdDomains(entries: Set<String>) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.REMEMBERED_REDIRECT_AD_DOMAINS] = entries.take(200).toSet() }
    }

    suspend fun getRememberedDohProviders(): Set<String> = SafeUtils.safeCall("SettingsStore", emptySet()) {
        dataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.REMEMBERED_DOH_PROVIDERS] ?: emptySet()
    }

    suspend fun saveRememberedDohProviders(entries: Set<String>) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.REMEMBERED_DOH_PROVIDERS] = entries.take(120).toSet() }
    }

    suspend fun setForceDarkDisabledForSite(urlOrHost: String, disabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        setSiteDarkMode(
            urlOrHost = urlOrHost,
            mode = if (disabled) com.example.core.SiteDarkMode.OFF else com.example.core.SiteDarkMode.AUTO
        )
    }

    suspend fun setLearnedDarkFallbackHosts(hosts: Set<String>) = SafeUtils.safeRun("SettingsStore") {
        val clean = hosts.map { com.example.core.DarkWebsitePolicy.canonicalHostKey(it) }
            .filter { it.isNotBlank() }
            .takeLast(200)
            .toSet()
        dataStore.edit { it[Keys.LEARNED_DARK_FALLBACK_HOSTS] = clean }
    }

    suspend fun setSiteDarkMode(
        urlOrHost: String,
        mode: com.example.core.SiteDarkMode
    ) = SafeUtils.safeRun("SettingsStore") {
        val canonical = com.example.core.DarkWebsitePolicy.canonicalHostKey(urlOrHost)
        if (canonical.isBlank()) return@safeRun
        dataStore.edit { prefs ->
            val currentModes = com.example.core.DarkWebsitePolicy.decodeSiteDarkModes(
                prefs[Keys.SITE_DARK_MODES] ?: emptySet()
            )
            val nextModes = com.example.core.DarkWebsitePolicy.withSiteDarkMode(currentModes, canonical, mode)
            prefs[Keys.SITE_DARK_MODES] = com.example.core.DarkWebsitePolicy.encodeSiteDarkModes(nextModes)
            val currentLearned = prefs[Keys.LEARNED_DARK_FALLBACK_HOSTS] ?: emptySet()
            prefs[Keys.LEARNED_DARK_FALLBACK_HOSTS] = com.example.core.DarkWebsitePolicy.withLearnedFallbackHost(
                currentLearned,
                canonical,
                add = false
            )
            val currentDisabled = prefs[Keys.FORCE_DARK_DISABLED_HOSTS] ?: emptySet()
            prefs[Keys.FORCE_DARK_DISABLED_HOSTS] = com.example.core.DarkWebsitePolicy
                .withHostForceDarkDisabled(currentDisabled, canonical, mode == com.example.core.SiteDarkMode.OFF)
        }
    }

    suspend fun setPermissionDefault(
        type: SitePermissionType,
        mode: PermissionDefaultMode
    ) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { prefs ->
            when (type) {
                SitePermissionType.LOCATION -> prefs[Keys.PERM_DEFAULT_LOCATION] = mode.id
                SitePermissionType.CAMERA -> prefs[Keys.PERM_DEFAULT_CAMERA] = mode.id
                SitePermissionType.MICROPHONE -> prefs[Keys.PERM_DEFAULT_MICROPHONE] = mode.id
                SitePermissionType.NOTIFICATIONS -> prefs[Keys.PERM_DEFAULT_NOTIFICATIONS] = mode.id
            }
        }
    }

    suspend fun setBackgroundPlayEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.BACKGROUND_PLAY_ENABLED] = enabled }
    }

    suspend fun setBackgroundCrossfadeEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.BACKGROUND_CROSSFADE_ENABLED] = enabled }
    }

    suspend fun setBackgroundCrossfadeSeconds(seconds: Int) = SafeUtils.safeRun("SettingsStore") {
        val clamped = seconds.coerceIn(
            com.example.core.CrossfadeConfig.MIN_LEAD_SECONDS,
            com.example.core.CrossfadeConfig.MAX_LEAD_SECONDS
        )
        dataStore.edit { it[Keys.BACKGROUND_CROSSFADE_SECONDS] = clamped }
    }

    suspend fun setConfirmBeforeExit(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.CONFIRM_BEFORE_EXIT] = enabled }
    }

    suspend fun setPreferMaxAudioQuality(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.PREFER_MAX_AUDIO_QUALITY] = enabled }
    }

    suspend fun setAudioEqEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.AUDIO_EQ_ENABLED] = enabled }
    }

    suspend fun setAudioEqPreset(preset: com.example.core.AudioEqPreset) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { prefs ->
            prefs[Keys.AUDIO_EQ_PRESET] = preset.id
            if (preset != com.example.core.AudioEqPreset.CUSTOM) {
                prefs[Keys.AUDIO_EQ_BANDS] = com.example.core.AudioQualityPolicy.encodeBands(preset.bandLevelsDb)
            }
        }
    }

    suspend fun setAudioEqBands(bands: List<Int>) = SafeUtils.safeRun("SettingsStore") {
        val normalized = com.example.core.AudioQualityPolicy.normalizeBands(bands)
        val inferred = com.example.core.AudioQualityPolicy.inferPresetForBands(normalized)
        dataStore.edit { prefs ->
            prefs[Keys.AUDIO_EQ_BANDS] = com.example.core.AudioQualityPolicy.encodeBands(normalized)
            prefs[Keys.AUDIO_EQ_PRESET] = inferred.id
        }
    }

    suspend fun setAudioLoudnessEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.AUDIO_LOUDNESS_ENABLED] = enabled }
    }

    suspend fun setAudioLoudnessGainMb(mb: Int) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit {
            it[Keys.AUDIO_LOUDNESS_GAIN_MB] = com.example.core.AudioQualityPolicy.clampLoudnessMb(mb)
        }
    }

    suspend fun setSpatialAudioEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.SPATIAL_AUDIO_ENABLED] = enabled }
    }

    suspend fun setAodAudioVisualEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.AOD_AUDIO_VISUAL_ENABLED] = enabled }
    }

    suspend fun setLockScreenVfxEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.LOCK_SCREEN_VFX_ENABLED] = enabled }
    }

    suspend fun setEnhancedVideoPlayerEnabled(enabled: Boolean) = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { it[Keys.ENHANCED_VIDEO_PLAYER_ENABLED] = enabled }
    }

    suspend fun setLastSeenTipIndex(index: Int) = SafeUtils.safeRun("SettingsStore") {
        val safeIdx = index.coerceAtLeast(0)
        dataStore.edit { it[Keys.LAST_SEEN_TIP_INDEX] = safeIdx }
    }

    /** Cleans up any legacy `"host=forced"` entries stored by v1.0.13 without altering other settings. */
    suspend fun migrateLegacyForcedDarkIfNeeded() = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { prefs ->
            val current = prefs[Keys.SITE_DARK_MODES] ?: return@edit
            if (com.example.core.DarkWebsitePolicy.hasLegacyForcedEntries(current)) {
                prefs[Keys.SITE_DARK_MODES] = com.example.core.DarkWebsitePolicy.migrateLegacyForcedEntries(current)
            }
        }
    }

    /** Resets theme & display defaults to v1.0.14 baseline (Nebula theme, no site dark overrides). */
    suspend fun resetThemeDefaults() = SafeUtils.safeRun("SettingsStore") {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = LumaThemeMode.NEBULA.id
            prefs.remove(Keys.SITE_DARK_MODES)
            prefs.remove(Keys.FORCE_DARK_DISABLED_HOSTS)
            prefs[Keys.TEXT_ZOOM] = 100
        }
    }
}
