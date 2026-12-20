package com.example.core

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class SkyEvent(
    val title: String,
    val subtitle: String,
    val date: LocalDate,
    val daysAway: Long
)

data class AstronomySnapshot(
    val moonPhaseName: String,
    val illuminationPercent: Int,
    val moonAgeDays: Double,
    val phaseFraction: Double,
    val sunriseTime: String,
    val sunsetTime: String,
    val nextEvent: SkyEvent,
    val locationLabel: String,
    val usingGpsLocation: Boolean = false,
    val sourceLabel: String = "Local astronomical estimate (not live weather)",
    val timezoneId: String = AstronomyCalculator.DEFAULT_TIMEZONE_ID,
    val calculatedAtLabel: String = ""
)

/**
 * Local astronomical calculations based on Jean Meeus / USNO solar and lunar formulas.
 * Produces real-time moon phase, illumination, sunrise/sunset, and upcoming sky events with zero fake data.
 */
object AstronomyCalculator {

    private const val SYNODIC_MONTH = 29.530588853
    // Known New Moon epoch: 2000-01-06 18:14 UTC (JD 2451550.259722)
    private const val NEW_MOON_EPOCH_JD = 2451550.259722

    private data class TimezonePreset(val lat: Double, val lon: Double, val place: String)

    const val DEFAULT_TIMEZONE_ID = "Asia/Dhaka"
    private val DEFAULT_PRESET = TimezonePreset(24.2513, 89.9167, "Tangail, Dhaka")

    private val timezonePresets: Map<String, TimezonePreset> = mapOf(
        "Asia/Dhaka" to DEFAULT_PRESET,
        "Asia/Kolkata" to TimezonePreset(28.6139, 77.2090, "New Delhi"),
        "Asia/Calcutta" to TimezonePreset(22.5726, 88.3639, "Kolkata"),
        "Asia/Kathmandu" to TimezonePreset(27.7172, 85.3240, "Kathmandu"),
        "Asia/Colombo" to TimezonePreset(6.9271, 79.8612, "Colombo"),
        "Asia/Karachi" to TimezonePreset(24.8607, 67.0011, "Karachi"),
        "Asia/Bangkok" to TimezonePreset(13.7563, 100.5018, "Bangkok"),
        "Asia/Jakarta" to TimezonePreset(-6.2088, 106.8456, "Jakarta"),
        "Asia/Manila" to TimezonePreset(14.5995, 120.9842, "Manila"),
        "Asia/Hong_Kong" to TimezonePreset(22.3193, 114.1694, "Hong Kong"),
        "Asia/Taipei" to TimezonePreset(25.0330, 121.5654, "Taipei"),
        "Asia/Tokyo" to TimezonePreset(35.6762, 139.6503, "Tokyo"),
        "Asia/Seoul" to TimezonePreset(37.5665, 126.9780, "Seoul"),
        "Asia/Singapore" to TimezonePreset(1.3521, 103.8198, "Singapore"),
        "Asia/Shanghai" to TimezonePreset(31.2304, 121.4737, "Shanghai"),
        "Asia/Dubai" to TimezonePreset(25.2048, 55.2708, "Dubai"),
        "Asia/Riyadh" to TimezonePreset(24.7136, 46.6753, "Riyadh"),
        "Asia/Tehran" to TimezonePreset(35.6892, 51.3890, "Tehran"),
        "Europe/London" to TimezonePreset(51.5074, -0.1278, "London"),
        "Europe/Paris" to TimezonePreset(48.8566, 2.3522, "Paris"),
        "Europe/Berlin" to TimezonePreset(52.5200, 13.4050, "Berlin"),
        "Europe/Rome" to TimezonePreset(41.9028, 12.4964, "Rome"),
        "Europe/Madrid" to TimezonePreset(40.4168, -3.7038, "Madrid"),
        "Europe/Amsterdam" to TimezonePreset(52.3676, 4.9041, "Amsterdam"),
        "Europe/Warsaw" to TimezonePreset(52.2297, 21.0122, "Warsaw"),
        "Europe/Istanbul" to TimezonePreset(41.0082, 28.9784, "Istanbul"),
        "America/New_York" to TimezonePreset(40.7128, -74.0060, "New York"),
        "America/Chicago" to TimezonePreset(41.8781, -87.6298, "Chicago"),
        "America/Denver" to TimezonePreset(39.7392, -104.9903, "Denver"),
        "America/Los_Angeles" to TimezonePreset(34.0522, -118.2437, "Los Angeles"),
        "America/Vancouver" to TimezonePreset(49.2827, -123.1207, "Vancouver"),
        "America/Toronto" to TimezonePreset(43.6532, -79.3832, "Toronto"),
        "America/Mexico_City" to TimezonePreset(19.4326, -99.1332, "Mexico City"),
        "America/Sao_Paulo" to TimezonePreset(-23.5505, -46.6333, "Sao Paulo"),
        "America/Argentina/Buenos_Aires" to TimezonePreset(-34.6037, -58.3816, "Buenos Aires"),
        "Africa/Cairo" to TimezonePreset(30.0444, 31.2357, "Cairo"),
        "Africa/Lagos" to TimezonePreset(6.5244, 3.3792, "Lagos"),
        "Africa/Nairobi" to TimezonePreset(-1.2921, 36.8219, "Nairobi"),
        "Africa/Johannesburg" to TimezonePreset(-26.2041, 28.0473, "Johannesburg"),
        "Australia/Sydney" to TimezonePreset(-33.8688, 151.2093, "Sydney"),
        "Australia/Melbourne" to TimezonePreset(-37.8136, 144.9631, "Melbourne"),
        "Pacific/Auckland" to TimezonePreset(-36.8485, 174.7633, "Auckland"),
        "UTC" to TimezonePreset(51.4769, 0.0005, "Greenwich"),
        "Etc/UTC" to TimezonePreset(51.4769, 0.0005, "Greenwich")
    )

    private fun estimateTimezoneLocation(now: ZonedDateTime): TimezonePreset {
        timezonePresets[now.zone.id]?.let { return it }
        val offsetHours = now.offset.totalSeconds / 3600.0
        val estimatedLon = (offsetHours * 15.0).coerceIn(-180.0, 180.0)
        val southernRegion = now.zone.id.startsWith("Australia/") ||
            now.zone.id.startsWith("Pacific/Auckland") ||
            now.zone.id.startsWith("Antarctica/")
        val estimatedLat = if (southernRegion) -30.0 else 25.0
        val rawCity = now.zone.id.substringAfterLast('/').replace('_', ' ')
            .takeIf { it.isNotBlank() && !it.startsWith("GMT") && !it.startsWith("UTC") }
            ?: "Local timezone"
        return TimezonePreset(lat = estimatedLat, lon = estimatedLon, place = rawCity)
    }

    /**
     * Default startup calculation: uses Tangail, Dhaka (Asia/Dhaka) unless the user grants
     * approximate location. Never defaults silently to Los Angeles or labels an estimate as live GPS.
     */
    fun computeDefault(
        deviceZone: ZoneId = ZoneId.systemDefault(),
        nowInstant: java.time.Instant = java.time.Instant.now(),
        latitude: Double? = null,
        longitude: Double? = null,
        locationName: String? = null
    ): AstronomySnapshot {
        val usingDeviceLocation = latitude != null && longitude != null
        return if (usingDeviceLocation) {
            compute(
                now = ZonedDateTime.ofInstant(nowInstant, deviceZone),
                latitude = latitude,
                longitude = longitude,
                locationName = locationName
            )
        } else {
            val defaultZone = ZoneId.of(DEFAULT_TIMEZONE_ID)
            val zdt = ZonedDateTime.ofInstant(nowInstant, defaultZone)
            val base = compute(now = zdt)
            val deviceSuffix = if (deviceZone.id != DEFAULT_TIMEZONE_ID) {
                " · Device TZ: ${deviceZone.id}"
            } else {
                ""
            }
            base.copy(
                locationLabel = "Tangail, Dhaka (default estimate$deviceSuffix). Tap Update for approximate location.",
                timezoneId = DEFAULT_TIMEZONE_ID,
                sourceLabel = "Offline solar/lunar estimate (not live weather)"
            )
        }
    }

    fun compute(
        now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault()),
        latitude: Double? = null,
        longitude: Double? = null,
        locationName: String? = null
    ): AstronomySnapshot {
        val usingDeviceLocation = latitude != null && longitude != null
        val fallbackPreset = if (!usingDeviceLocation) estimateTimezoneLocation(now) else null
        val lat = latitude ?: fallbackPreset!!.lat
        val lon = longitude ?: fallbackPreset!!.lon
        val label = when {
            usingDeviceLocation && !locationName.isNullOrBlank() -> locationName
            usingDeviceLocation -> String.format(Locale.US, "Approximate location (%.2f, %.2f)", lat, lon)
            else -> "${fallbackPreset!!.place} (local timezone). Tap Update for approximate location."
        }
        val sourceLabel = if (usingDeviceLocation) {
            "Offline solar/lunar calc · user-granted location (not live weather)"
        } else {
            "Offline solar/lunar estimate (not live weather)"
        }
        val calcTime = now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))

        val jd = toJulianDate(now)
        val moonAge = normalizeSynodic(jd - NEW_MOON_EPOCH_JD)
        val phaseFraction = moonAge / SYNODIC_MONTH
        val phaseAngleRad = phaseFraction * 2.0 * PI
        val illumination = ((1.0 - cos(phaseAngleRad)) / 2.0 * 100.0).roundToInt().coerceIn(0, 100)
        val phaseName = moonPhaseLabel(phaseFraction)

        val (sunrise, sunset) = calculateSunriseSunset(now.toLocalDate(), now.zone, lat, lon)
        val nextEvent = findNextNotableEvent(now.toLocalDate(), jd)

        return AstronomySnapshot(
            moonPhaseName = phaseName,
            illuminationPercent = illumination,
            moonAgeDays = moonAge,
            phaseFraction = phaseFraction,
            sunriseTime = sunrise,
            sunsetTime = sunset,
            nextEvent = nextEvent,
            locationLabel = label,
            usingGpsLocation = usingDeviceLocation,
            sourceLabel = sourceLabel,
            timezoneId = now.zone.id,
            calculatedAtLabel = calcTime
        )
    }

    fun toJulianDate(zdt: ZonedDateTime): Double {
        val utc = zdt.withZoneSameInstant(ZoneId.of("UTC"))
        var year = utc.year
        var month = utc.monthValue
        val dayFraction = utc.dayOfMonth +
            (utc.hour + (utc.minute + utc.second / 60.0) / 60.0) / 24.0
        if (month <= 2) {
            year -= 1
            month += 12
        }
        val a = floor(year / 100.0)
        val b = 2.0 - a + floor(a / 4.0)
        return floor(365.25 * (year + 4716)) + floor(30.6001 * (month + 1)) + dayFraction + b - 1524.5
    }

    private fun normalizeSynodic(days: Double): Double {
        val mod = days % SYNODIC_MONTH
        return if (mod < 0) mod + SYNODIC_MONTH else mod
    }

    fun moonPhaseLabel(phaseFraction: Double): String {
        val p = ((phaseFraction % 1.0) + 1.0) % 1.0
        return when {
            p < 0.03 || p >= 0.97 -> "New Moon"
            p < 0.22 -> "Waxing Crescent"
            p < 0.28 -> "First Quarter"
            p < 0.47 -> "Waxing Gibbous"
            p < 0.53 -> "Full Moon"
            p < 0.72 -> "Waning Gibbous"
            p < 0.78 -> "Last Quarter"
            else -> "Waning Crescent"
        }
    }

    fun calculateSunriseSunset(
        date: LocalDate,
        zone: ZoneId,
        latitude: Double,
        longitude: Double
    ): Pair<String, String> {
        val dayOfYear = date.dayOfYear
        val gamma = 2.0 * PI / 365.0 * (dayOfYear - 1)
        val eqTimeMinutes = 229.18 * (
            0.000075 +
                0.001868 * cos(gamma) -
                0.032077 * sin(gamma) -
                0.014615 * cos(2 * gamma) -
                0.040849 * sin(2 * gamma)
            )
        val decl = 0.006918 -
            0.399912 * cos(gamma) +
            0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) +
            0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) +
            0.00148 * sin(3 * gamma)

        val latRad = Math.toRadians(latitude.coerceIn(-89.9, 89.9))
        val zenithRad = Math.toRadians(90.833)
        val cosHa = (cos(zenithRad) / (cos(latRad) * cos(decl))) - tan(latRad) * tan(decl)

        if (cosHa > 1.0) return "Polar night" to "Polar night"
        if (cosHa < -1.0) return "Midnight sun" to "Midnight sun"

        val haDeg = Math.toDegrees(acos(cosHa))
        val sunriseUtcMin = 720.0 - 4.0 * (longitude + haDeg) - eqTimeMinutes
        val sunsetUtcMin = 720.0 - 4.0 * (longitude - haDeg) - eqTimeMinutes

        // Use solar noon offset so DST transitions on that calendar date remain accurate
        val offsetSeconds = date.atTime(12, 0).atZone(zone).offset.totalSeconds
        val offsetMinutes = offsetSeconds / 60.0

        val riseLocalMin = ((sunriseUtcMin + offsetMinutes) % 1440.0 + 1440.0) % 1440.0
        val setLocalMin = ((sunsetUtcMin + offsetMinutes) % 1440.0 + 1440.0) % 1440.0

        return formatMinutes(riseLocalMin) to formatMinutes(setLocalMin)
    }

    private fun formatMinutes(minutes: Double): String {
        val total = minutes.roundToInt() % 1440
        val h = total / 60
        val m = total % 60
        val time = java.time.LocalTime.of(h, m)
        return time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
    }

    fun findNextNotableEvent(today: LocalDate, jdToday: Double): SkyEvent {
        val candidates = mutableListOf<SkyEvent>()

        val fixedEvents = listOf(
            Triple(1, 4, "Quadrantids Meteor Shower Peak" to "Up to 80 meteors per hour before dawn"),
            Triple(3, 20, "March Equinox" to "Equal day and night across Earth"),
            Triple(4, 22, "Lyrids Meteor Shower Peak" to "Medium shower from Comet Thatcher"),
            Triple(5, 6, "Eta Aquariids Peak" to "Fast meteors from Halley's Comet debris"),
            Triple(6, 21, "June Solstice" to "Sun reaches its northernmost declination"),
            Triple(8, 13, "Perseids Meteor Shower Peak" to "Bright summer meteors from Comet Swift-Tuttle"),
            Triple(9, 22, "September Equinox" to "Autumnal or vernal balance point"),
            Triple(10, 21, "Orionids Meteor Shower Peak" to "Fast streaks radiating near Orion"),
            Triple(11, 17, "Leonids Meteor Shower Peak" to "Swift meteors from Comet Tempel-Tuttle"),
            Triple(12, 14, "Geminids Meteor Shower Peak" to "Richest annual shower, up to 120 per hour"),
            Triple(12, 21, "December Solstice" to "Sun reaches its southernmost declination")
        )
        for (year in listOf(today.year, today.year + 1)) {
            for ((month, day, info) in fixedEvents) {
                val date = LocalDate.of(year, month, day)
                val diff = ChronoUnit.DAYS.between(today, date)
                if (diff >= 0) {
                    candidates.add(SkyEvent(info.first, info.second, date, diff))
                }
            }
        }

        val age = normalizeSynodic(jdToday - NEW_MOON_EPOCH_JD)
        val daysToFull = if (age <= SYNODIC_MONTH / 2.0) (SYNODIC_MONTH / 2.0 - age) else (SYNODIC_MONTH * 1.5 - age)
        val fullDate = today.plusDays(daysToFull.roundToInt().toLong().coerceAtLeast(0L))
        candidates.add(
            SkyEvent(
                title = "Full Moon",
                subtitle = "100% lunar disc illumination",
                date = fullDate,
                daysAway = ChronoUnit.DAYS.between(today, fullDate)
            )
        )

        val planets = listOf(
            "Venus" to PlanetElements(181.9798, 1.6021303, 0.723332),
            "Mars" to PlanetElements(355.433, 0.5240207, 1.523679),
            "Jupiter" to PlanetElements(34.3515, 0.0830912, 5.20260),
            "Saturn" to PlanetElements(50.0774, 0.0334441, 9.55491)
        )
        // Find each planet's tightest conjunction within the next 30 days
        for ((name, elem) in planets) {
            var bestDay = -1
            var bestSep = Double.MAX_VALUE
            for (dayOffset in 0..30) {
                val jd = jdToday + dayOffset
                val moonLon = moonEclipticLongitudeDeg(jd)
                val planetLon = geocentricPlanetLongitudeDeg(jd, elem)
                val sep = angularSeparationDeg(moonLon, planetLon)
                if (sep <= 6.0 && sep < bestSep) {
                    bestSep = sep
                    bestDay = dayOffset
                }
            }
            if (bestDay >= 0) {
                val eventDate = today.plusDays(bestDay.toLong())
                candidates.add(
                    SkyEvent(
                        title = "Moon near $name",
                        subtitle = String.format(Locale.US, "Conjunction within %.1f degrees", bestSep),
                        date = eventDate,
                        daysAway = bestDay.toLong()
                    )
                )
            }
        }

        return candidates.minByOrNull { it.daysAway }
            ?: SkyEvent("Full Moon", "100% lunar illumination", today, 0)
    }

    private data class PlanetElements(val l0: Double, val n: Double, val a: Double)

    private fun moonEclipticLongitudeDeg(jd: Double): Double {
        val d = jd - 2451545.0
        val l = (218.316 + 13.176396 * d) % 360.0
        val m = Math.toRadians((134.963 + 13.064993 * d) % 360.0)
        return ((l + 6.289 * sin(m)) % 360.0 + 360.0) % 360.0
    }

    private fun geocentricPlanetLongitudeDeg(jd: Double, p: PlanetElements): Double {
        val d = jd - 2451545.0
        val earthL = Math.toRadians((100.464 + 0.985607 * d) % 360.0)
        val planetL = Math.toRadians((p.l0 + p.n * d) % 360.0)
        val x = p.a * cos(planetL) - cos(earthL)
        val y = p.a * sin(planetL) - sin(earthL)
        return ((Math.toDegrees(atan2(y, x))) % 360.0 + 360.0) % 360.0
    }

    private fun angularSeparationDeg(a: Double, b: Double): Double {
        val diff = kotlin.math.abs(a - b) % 360.0
        return if (diff > 180.0) 360.0 - diff else diff
    }
}
