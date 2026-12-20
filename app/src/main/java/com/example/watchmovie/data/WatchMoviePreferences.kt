package com.example.watchmovie.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WatchMoviePrefsState(
    val autoplayNextEpisode: Boolean = true,
    val preferredAudioLanguage: String = "bn",
    val preferredSubtitleLanguage: String = "bn",
    val subtitlesEnabledByDefault: Boolean = false,
    val subtitleFontSizeSp: Float = 17f,
    val subtitleBgOpacity: Float = 0.55f,
    val subtitleTextColorArgb: Long = 0xFFFFFFFFL,
    val preferredQualityHeight: Int = 0, // 0 = Auto/Adaptive
    val rememberedPlaybackSpeed: Float = 1.0f,
    val recentSearches: List<String> = emptyList()
)

class WatchMoviePreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<WatchMoviePrefsState> = _state.asStateFlow()

    private fun readState(): WatchMoviePrefsState {
        val rawSearches = prefs.getString(KEY_RECENT_SEARCHES, "").orEmpty()
        val searches = rawSearches.split(SEARCH_SEP).map { it.trim() }.filter { it.isNotBlank() }
        return WatchMoviePrefsState(
            autoplayNextEpisode = prefs.getBoolean(KEY_AUTOPLAY, true),
            preferredAudioLanguage = prefs.getString(KEY_AUDIO_LANG, "bn").orEmpty().ifBlank { "bn" },
            preferredSubtitleLanguage = prefs.getString(KEY_SUB_LANG, "bn").orEmpty().ifBlank { "bn" },
            subtitlesEnabledByDefault = prefs.getBoolean(KEY_SUB_ENABLED, false),
            subtitleFontSizeSp = prefs.getFloat(KEY_SUB_SIZE, 17f).coerceIn(12f, 28f),
            subtitleBgOpacity = prefs.getFloat(KEY_SUB_OPACITY, 0.55f).coerceIn(0f, 1f),
            subtitleTextColorArgb = prefs.getLong(KEY_SUB_COLOR, 0xFFFFFFFFL),
            preferredQualityHeight = prefs.getInt(KEY_QUALITY_HEIGHT, 0),
            rememberedPlaybackSpeed = prefs.getFloat(KEY_SPEED, 1.0f).coerceIn(0.5f, 2.0f),
            recentSearches = searches
        )
    }

    fun setAutoplayNextEpisode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOPLAY, enabled).apply()
        _state.value = _state.value.copy(autoplayNextEpisode = enabled)
    }

    fun setPreferredAudioLanguage(code: String) {
        val clean = code.trim().lowercase().ifBlank { "bn" }
        prefs.edit().putString(KEY_AUDIO_LANG, clean).apply()
        _state.value = _state.value.copy(preferredAudioLanguage = clean)
    }

    fun setPreferredSubtitleLanguage(code: String) {
        val clean = code.trim().lowercase()
        prefs.edit().putString(KEY_SUB_LANG, clean).apply()
        _state.value = _state.value.copy(preferredSubtitleLanguage = clean)
    }

    fun setSubtitlesEnabledByDefault(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SUB_ENABLED, enabled).apply()
        _state.value = _state.value.copy(subtitlesEnabledByDefault = enabled)
    }

    fun setSubtitleFontSizeSp(sizeSp: Float) {
        val clamped = sizeSp.coerceIn(12f, 28f)
        prefs.edit().putFloat(KEY_SUB_SIZE, clamped).apply()
        _state.value = _state.value.copy(subtitleFontSizeSp = clamped)
    }

    fun setSubtitleBgOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        prefs.edit().putFloat(KEY_SUB_OPACITY, clamped).apply()
        _state.value = _state.value.copy(subtitleBgOpacity = clamped)
    }

    fun setSubtitleTextColorArgb(argb: Long) {
        prefs.edit().putLong(KEY_SUB_COLOR, argb).apply()
        _state.value = _state.value.copy(subtitleTextColorArgb = argb)
    }

    fun setPreferredQualityHeight(height: Int) {
        val clamped = height.coerceAtLeast(0)
        prefs.edit().putInt(KEY_QUALITY_HEIGHT, clamped).apply()
        _state.value = _state.value.copy(preferredQualityHeight = clamped)
    }

    fun setRememberedPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(KEY_SPEED, clamped).apply()
        _state.value = _state.value.copy(rememberedPlaybackSpeed = clamped)
    }

    fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val updated = (listOf(clean) + _state.value.recentSearches.filterNot { it.equals(clean, ignoreCase = true) })
            .take(12)
        prefs.edit().putString(KEY_RECENT_SEARCHES, updated.joinToString(SEARCH_SEP)).apply()
        _state.value = _state.value.copy(recentSearches = updated)
    }

    fun clearRecentSearches() {
        prefs.edit().remove(KEY_RECENT_SEARCHES).apply()
        _state.value = _state.value.copy(recentSearches = emptyList())
    }

    companion object {
        private const val PREFS_NAME = "watch_movie_prefs"
        private const val KEY_AUTOPLAY = "autoplay_next_episode"
        private const val KEY_AUDIO_LANG = "preferred_audio_lang"
        private const val KEY_SUB_LANG = "preferred_sub_lang"
        private const val KEY_SUB_ENABLED = "sub_enabled_default"
        private const val KEY_SUB_SIZE = "sub_font_size_sp"
        private const val KEY_SUB_OPACITY = "sub_bg_opacity"
        private const val KEY_SUB_COLOR = "sub_text_color_argb"
        private const val KEY_QUALITY_HEIGHT = "preferred_quality_height"
        private const val KEY_SPEED = "remembered_speed"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val SEARCH_SEP = "\u001F"
    }
}
