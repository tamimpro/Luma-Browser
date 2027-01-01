package com.example.watchmovie.model

import java.util.Locale

enum class WatchMediaType(val id: String, val label: String) {
    MOVIE("movie", "Movie"),
    SERIES("series", "Series");

    companion object {
        fun fromId(id: String?): WatchMediaType =
            if (id.equals("series", ignoreCase = true)) SERIES else MOVIE
    }
}

/**
 * All 13 requested streaming categories ordered with Bangla-original and Bangla-dubbed
 * content prioritized first.
 */
enum class WatchCategory(
    val id: String,
    val title: String,
    val shortChipLabel: String,
    val pathHints: List<String>,
    val isBanglaPriority: Boolean = false
) {
    POPULAR_BANGLA_MOVIES(
        id = "popular_bangla_movies",
        title = "Popular Bangla Movies",
        shortChipLabel = "Bangla Movies",
        pathHints = listOf("language/bangla", "category/bangla-movies/", "category/bangla/", "category/bengali/", "genre/bangla/"),
        isBanglaPriority = true
    ),
    BANGLA_DUBBED(
        id = "bangla_dubbed",
        title = "Bangla Dubbed Movies",
        shortChipLabel = "Bangla Dubbed",
        pathHints = listOf("language/bangla-dubbed", "category/bangla-dubbed/", "category/bengali-dubbed/", "tag/bangla-dubbed/"),
        isBanglaPriority = true
    ),
    BANGLA_SERIES(
        id = "bangla_series",
        title = "Bangla Series",
        shortChipLabel = "Bangla Series",
        pathHints = listOf("type/series", "category/bangla-web-series/", "category/bangla-series/", "category/natok/"),
        isBanglaPriority = true
    ),
    OTT(
        id = "ott",
        title = "OTT Originals",
        shortChipLabel = "OTT",
        pathHints = listOf("ott/hoichoi", "ott/chorki", "ott/bongo", "category/hoichoi/", "category/chorki/", "category/ott/", "category/netflix/", "category/web-series/")
    ),
    HINDI_MOVIES(
        id = "hindi_movies",
        title = "Hindi Movies",
        shortChipLabel = "Hindi",
        pathHints = listOf("language/hindi", "category/hindi-movies/", "category/bollywood/", "category/hindi/")
    ),
    SOUTH_INDIAN(
        id = "south_indian",
        title = "South Indian Movies",
        shortChipLabel = "South Indian",
        pathHints = listOf("southIndian", "category/south-indian/", "category/south-hindi-dubbed/", "category/tamil/", "category/telugu/")
    ),
    ENGLISH_MOVIES(
        id = "english_movies",
        title = "English Movies",
        shortChipLabel = "English",
        pathHints = listOf("language/english", "type/movies", "category/hollywood/", "category/english-movies/", "category/english/")
    ),
    DUAL_AUDIO(
        id = "dual_audio",
        title = "Dual Audio",
        shortChipLabel = "Dual Audio",
        pathHints = listOf("language/dual-audio", "category/dual-audio/", "tag/dual-audio/")
    ),
    KOREAN_DRAMAS(
        id = "korean_dramas",
        title = "Korean Dramas",
        shortChipLabel = "K-Drama",
        pathHints = listOf("drama", "category/korean-drama/", "category/k-drama/", "category/korean/")
    ),
    ANIME(
        id = "anime",
        title = "Anime",
        shortChipLabel = "Anime",
        pathHints = listOf("anime", "genre/animation", "category/anime/", "category/cartoon/", "genre/anime/")
    ),
    TRENDING(
        id = "trending",
        title = "Trending",
        shortChipLabel = "Trending",
        pathHints = listOf("", "ongoing", "trending/", "category/trending/")
    ),
    RECENTLY_ADDED(
        id = "recently_added",
        title = "Recently Added",
        shortChipLabel = "Recent",
        pathHints = listOf("new", "", "page/1/")
    ),
    TOP_RATED(
        id = "top_rated",
        title = "Top Rated",
        shortChipLabel = "Top Rated",
        pathHints = listOf("type/movies", "category/imdb-top/", "top-rated/", "category/popular/")
    );

    companion object {
        fun fromId(id: String?): WatchCategory? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
    }
}

enum class StreamKind {
    /** Direct HTTPS media stream playable natively in ExoPlayer (.mp4, .m3u8, .mpd, .webm, .mkv). */
    DIRECT_PLAYABLE,
    /** App-private offline video file saved via Watch Movie Offline Downloads. */
    LOCAL_FILE,
    /** External host or countdown/embed page that must be resolved or opened in the browser. */
    WEB_HOST_PAGE
}

data class WatchStreamSource(
    val id: String,
    val label: String,
    val url: String,
    val kind: StreamKind,
    val qualityLabel: String = "",
    val languageHint: String = "",
    val formatHint: String = "",
    val sizeLabel: String = "",
    val headers: Map<String, String> = emptyMap()
)

data class WatchSubtitleSource(
    val label: String,
    val language: String,
    val url: String,
    val mimeType: String = "text/vtt"
)

enum class SkipSegmentType(val buttonLabel: String) {
    INTRO("Skip Intro"),
    RECAP("Skip Recap")
}

data class WatchSkipSegment(
    val type: SkipSegmentType,
    val startMs: Long,
    val endMs: Long
) {
    fun isActiveAt(positionMs: Long): Boolean =
        endMs > startMs && positionMs in startMs until endMs
}

data class WatchMediaItem(
    val id: String,
    val title: String,
    val detailUrl: String,
    val sourceHost: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val mediaType: WatchMediaType = WatchMediaType.MOVIE,
    val year: String = "",
    val quality: String = "",
    val language: String = "",
    val rating: String = "",
    val ottPlatform: String = "",
    val genres: List<String> = emptyList(),
    val categories: Set<WatchCategory> = emptySet(),
    val synopsisPreview: String = ""
) {
    val isBanglaContent: Boolean
        get() = categories.any { it.isBanglaPriority } ||
            language.contains("bangla", ignoreCase = true) ||
            language.contains("bengali", ignoreCase = true) ||
            title.contains("bangla", ignoreCase = true) ||
            title.contains("bengali", ignoreCase = true)
}

data class WatchEpisode(
    val id: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val thumbnailUrl: String = "",
    val episodeUrl: String = "",
    val durationMs: Long = 0L,
    val streams: List<WatchStreamSource> = emptyList(),
    val subtitles: List<WatchSubtitleSource> = emptyList(),
    val skipSegments: List<WatchSkipSegment> = emptyList()
) {
    val codeLabel: String get() = "S${seasonNumber}:E${episodeNumber}"
}

data class WatchSeason(
    val seasonNumber: Int,
    val title: String = "Season $seasonNumber",
    val episodes: List<WatchEpisode> = emptyList()
)

data class WatchMediaDetail(
    val item: WatchMediaItem,
    val synopsis: String = "",
    val runtime: String = "",
    val cast: List<String> = emptyList(),
    val director: String = "",
    val releaseDate: String = "",
    val trailerUrl: String = "",
    val streams: List<WatchStreamSource> = emptyList(),
    val subtitles: List<WatchSubtitleSource> = emptyList(),
    val seasons: List<WatchSeason> = emptyList(),
    val skipSegments: List<WatchSkipSegment> = emptyList(),
    val relatedItems: List<WatchMediaItem> = emptyList()
) {
    val directPlayableStreams: List<WatchStreamSource>
        get() = streams.filter { it.kind == StreamKind.DIRECT_PLAYABLE }

    val externalHostLinks: List<WatchStreamSource>
        get() = streams.filter { it.kind == StreamKind.WEB_HOST_PAGE }
}

sealed interface DomainResolutionStatus {
    data object Idle : DomainResolutionStatus
    data object Resolving : DomainResolutionStatus
    data class Resolved(
        val baseUrl: String,
        val host: String,
        val verifiedAtMs: Long,
        val redirectedFromEntry: Boolean
    ) : DomainResolutionStatus
    data class ChallengeRequired(
        val targetUrl: String,
        val reason: String,
        val cachedBaseUrl: String? = null
    ) : DomainResolutionStatus
    data class Unavailable(
        val entryUrl: String,
        val reason: String,
        val cachedBaseUrl: String? = null
    ) : DomainResolutionStatus
}

data class WatchCatalogSnapshot(
    val sourceBaseUrl: String,
    val sourceHost: String,
    val heroItem: WatchMediaItem? = null,
    val categories: Map<WatchCategory, List<WatchMediaItem>> = emptyMap(),
    val allItems: List<WatchMediaItem> = emptyList(),
    val fetchedAtMs: Long = System.currentTimeMillis()
)

data class WatchPlaybackRequest(
    val item: WatchMediaItem,
    val stream: WatchStreamSource,
    val subtitles: List<WatchSubtitleSource> = emptyList(),
    val season: WatchSeason? = null,
    val episode: WatchEpisode? = null,
    val startPositionMs: Long = 0L,
    val skipSegments: List<WatchSkipSegment> = emptyList(),
    val allSeasons: List<WatchSeason> = emptyList(),
    val fallbackStreams: List<WatchStreamSource> = emptyList(),
    val isOfflineLocal: Boolean = false,
    val fallbackDurationMs: Long = 0L
) {
    val progressKey: String
        get() = if (episode != null) {
            buildEpisodeProgressKey(item.id, episode.seasonNumber, episode.episodeNumber)
        } else {
            item.id
        }

    companion object {
        fun buildEpisodeProgressKey(itemId: String, seasonNumber: Int, episodeNumber: Int): String =
            "${itemId}::s${seasonNumber}e${episodeNumber}"
    }
}

data class WatchPlayerTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val languageCode: String = "",
    val detail: String = "",
    val heightPx: Int = 0,
    val bitrateBps: Int = 0,
    val isSelected: Boolean = false,
    val isSupported: Boolean = true,
    val isHdr: Boolean = false,
    val dynamicRangeLabel: String = "",
    val optionKey: String = ""
)

object WatchLanguageUtils {
    fun normalizeCode(raw: String?): String {
        val clean = raw?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            clean.isBlank() -> ""
            clean == "bn" || clean == "ben" || clean.startsWith("bn-") || clean.contains("bangla") || clean.contains("bengali") -> "bn"
            clean == "hi" || clean == "hin" || clean.startsWith("hi-") || clean.contains("hindi") -> "hi"
            clean == "en" || clean == "eng" || clean.startsWith("en-") || clean.contains("english") -> "en"
            clean == "ta" || clean == "tam" || clean.contains("tamil") -> "ta"
            clean == "te" || clean == "tel" || clean.contains("telugu") -> "te"
            clean == "ml" || clean == "mal" || clean.contains("malayalam") -> "ml"
            clean == "ko" || clean == "kor" || clean.contains("korean") -> "ko"
            clean == "ja" || clean == "jpn" || clean.contains("japanese") -> "ja"
            else -> clean.take(2)
        }
    }

    fun displayName(raw: String?): String = when (normalizeCode(raw)) {
        "bn" -> "Bangla"
        "hi" -> "Hindi"
        "en" -> "English"
        "ta" -> "Tamil"
        "te" -> "Telugu"
        "ml" -> "Malayalam"
        "ko" -> "Korean"
        "ja" -> "Japanese"
        "" -> "Unknown"
        else -> raw?.uppercase(Locale.US).orEmpty()
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSec = ms / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun progressFraction(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L || positionMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun isCompleted(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        return positionMs >= (durationMs * 0.92).toLong() || (durationMs - positionMs) <= 15_000L
    }
}
