package com.example.core

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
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
    val locationLabel: String
)

/**
 * Local astronomical calculations based on Jean Meeus / USNO solar and lunar formulas.
 * Produces real-time moon phase, illumination, sunrise/sunset, and upcoming sky events with zero fake data.
 */
object AstronomyCalculator {

    private const val SYNODIC_MONTH = 29.530588853
    // Known New Moon epoch: 2000-01-06 18:14 UTC (JD 2451550.259722)
    private const val NEW_MOON_EPOCH_JD = 2451550.259722

    // Default location used only when OS location permission is not granted (Greenwich Observatory).
    const val DEFAULT_LAT = 51.4769
    const val DEFAULT_LON = 0.0005

    fun compute(
        now: ZonedDateTime = ZonedDateTime.now(),
        latitude: Double? = null,
        longitude: Double? = null,
        locationName: String? = null
    ): AstronomySnapshot {
        val lat = latitude ?: DEFAULT_LAT
        val lon = longitude ?: DEFAULT_LON
        val usingDefault = latitude == null || longitude == null
        val label = when {
            !usingDefault && !locationName.isNullOrBlank() -> locationName
            !usingDefault -> String.format("%.2f, %.2f", lat, lon)
            else -> "Using default sky coordinates (51.48, 0.00). Grant location for your horizon."
        }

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
            locationLabel = label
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

        val latRad = Math.toRadians(latitude)
        val zenithRad = Math.toRadians(90.833)
        val cosHa = (cos(zenithRad) / (cos(latRad) * cos(decl))) - tan(latRad) * tan(decl)

        if (cosHa > 1.0) return "Polar night" to "Polar night"
        if (cosHa < -1.0) return "Midnight sun" to "Midnight sun"

        val haDeg = Math.toDegrees(acos(cosHa))
        val sunriseUtcMin = 720.0 - 4.0 * (longitude + haDeg) - eqTimeMinutes
        val sunsetUtcMin = 720.0 - 4.0 * (longitude - haDeg) - eqTimeMinutes

        val offsetSeconds = date.atStartOfDay(zone).offset.totalSeconds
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
        return time.format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    fun findNextNotableEvent(today: LocalDate, jdToday: Double): SkyEvent {
        val candidates = mutableListOf<SkyEvent>()

        // 1. Annual major meteor showers and solstices/equinoxes across this year and next year.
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

        // 2. Next Full Moon & New Moon from synodic cycle.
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

        // 3. Real Moon-Planet close approaches over the next 30 days using simplified ecliptic longitudes.
        val planets = listOf(
            "Venus" to PlanetElements(181.9798, 1.6021303, 0.723332),
            "Mars" to PlanetElements(355.433, 0.5240207, 1.523679),
            "Jupiter" to PlanetElements(34.3515, 0.0830912, 5.20260),
            "Saturn" to PlanetElements(50.0774, 0.0334441, 9.55491)
        )
        for (dayOffset in 0..30) {
            val jd = jdToday + dayOffset
            val moonLon = moonEclipticLongitudeDeg(jd)
            for ((name, elem) in planets) {
                val planetLon = geocentricPlanetLongitudeDeg(jd, elem)
                val sep = angularSeparationDeg(moonLon, planetLon)
                if (sep <= 5.5) {
                    val eventDate = today.plusDays(dayOffset.toLong())
                    candidates.add(
                        SkyEvent(
                            title = "Moon near $name",
                            subtitle = String.format("Conjunction within %.1f degrees", sep),
                            date = eventDate,
                            daysAway = dayOffset.toLong()
                        )
                    )
                    break
                }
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
