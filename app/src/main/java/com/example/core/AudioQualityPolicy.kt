package com.example.core

import java.util.Locale

enum class AudioEqPreset(
    val id: String,
    val label: String,
    /** Target 5-band gains in dB (~60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz). */
    val bandLevelsDb: List<Int>
) {
    FLAT("flat", "Flat", listOf(0, 0, 0, 0, 0)),
    BASS_BOOST("bass", "Bass Boost", listOf(5, 3, 0, 0, 1)),
    VOCAL_CLARITY("vocal", "Vocal", listOf(-2, 0, 4, 4, 1)),
    WARM("warm", "Warm", listOf(3, 2, 0, -1, -2)),
    TREBLE_AIR("treble", "Treble", listOf(0, 0, 1, 3, 5)),
    CUSTOM("custom", "Custom", listOf(0, 0, 0, 0, 0));

    companion object {
        fun fromId(id: String?): AudioEqPreset =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: FLAT
    }
}

enum class AudioOutputRoute(val label: String) {
    SPEAKER("Device speaker"),
    WIRED_HEADPHONES("Wired headphones / USB audio"),
    BLUETOOTH("Bluetooth audio"),
    OTHER("External audio output")
}

data class AudioCapabilities(
    val eqAvailable: Boolean = false,
    val loudnessAvailable: Boolean = false,
    val spatialSupported: Boolean = false,
    val activeRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    val activeRouteName: String = "",
    val statusNote: String = ""
)

object AudioQualityPolicy {
    const val BAND_COUNT = 5
    const val MIN_BAND_DB = -12
    const val MAX_BAND_DB = 12
    const val MIN_LOUDNESS_MB = 0
    const val MAX_LOUDNESS_MB = 900
    const val DEFAULT_LOUDNESS_MB = 350

    val BAND_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

    const val HONEST_SOURCE_DISCLOSURE =
        "Requests the website's highest available audio stream without unnecessary downgrading. " +
            "YouTube and most web streams are lossy (Opus/AAC), not lossless. " +
            "EQ and loudness apply through Android audio effects when allowed by your device; " +
            "GeckoView controls the internal web mixer."

    fun clampBandDb(db: Int): Int = db.coerceIn(MIN_BAND_DB, MAX_BAND_DB)

    fun clampLoudnessMb(mb: Int): Int = mb.coerceIn(MIN_LOUDNESS_MB, MAX_LOUDNESS_MB)

    fun normalizeBands(raw: List<Int>): List<Int> =
        List(BAND_COUNT) { idx -> clampBandDb(raw.getOrNull(idx) ?: 0) }

    fun encodeBands(bands: List<Int>): String =
        normalizeBands(bands).joinToString(",")

    fun decodeBands(encoded: String?): List<Int> {
        if (encoded.isNullOrBlank()) return AudioEqPreset.FLAT.bandLevelsDb
        val parsed = encoded.split(',').mapNotNull { it.trim().toIntOrNull() }
        return if (parsed.isEmpty()) AudioEqPreset.FLAT.bandLevelsDb else normalizeBands(parsed)
    }

    /** Maps a dB gain into an Android Equalizer's milliBel band range safely without clipping. */
    fun dbToMilliBels(db: Int, minMb: Short, maxMb: Short): Short {
        val requested = clampBandDb(db) * 100
        return requested.coerceIn(minMb.toInt(), maxMb.toInt()).toShort()
    }

    /** Detects whether a preset matches the given band values; otherwise returns CUSTOM. */
    fun inferPresetForBands(bands: List<Int>): AudioEqPreset {
        val normalized = normalizeBands(bands)
        return AudioEqPreset.entries.firstOrNull { preset ->
            preset != AudioEqPreset.CUSTOM && preset.bandLevelsDb == normalized
        } ?: AudioEqPreset.CUSTOM
    }

    /** Spatial audio is effective only when the device actually supports it AND the user enables it. */
    fun isSpatialAudioEffective(userEnabled: Boolean, deviceSupported: Boolean): Boolean =
        userEnabled && deviceSupported

    /** Formats a safe EQ summary for settings UI. */
    fun formatDb(db: Int): String = when {
        db > 0 -> "+${db} dB"
        else -> "$db dB"
    }

    fun formatLoudnessDb(mb: Int): String {
        val clamped = clampLoudnessMb(mb)
        val tenths = (clamped + 50) / 100
        return String.format(Locale.US, "+%.1f dB", tenths.toFloat() / 1f)
    }
}
