package com.xenoorigin.xelauncher.wallpaper

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Sunrise and sunset as minutes of the local day. */
data class SunTimes(val sunrise: Int, val sunset: Int) {
    companion object {
        /** Used when the sun doesn't rise or set (polar day/night) or nothing is known. */
        val FALLBACK = SunTimes(6 * 60, 18 * 60)
    }
}

/**
 * NOAA's simplified sunrise/sunset equation (accurate to a few minutes), for [date] at [lat]/[lon],
 * expressed in a local time [utcOffsetMin] minutes from UTC.
 */
fun sunTimes(date: LocalDate, lat: Double, lon: Double, utcOffsetMin: Int): SunTimes {
    val gamma = 2 * Math.PI / 365 * (date.dayOfYear - 1)
    val eqTime = 229.18 * (0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) - 0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma))
    val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) - 0.006758 * cos(2 * gamma) +
        0.000907 * sin(2 * gamma) - 0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)
    val latR = Math.toRadians(lat)
    val cosHa = cos(Math.toRadians(90.833)) / (cos(latR) * cos(decl)) - tan(latR) * tan(decl)
    if (cosHa.isNaN() || cosHa < -1 || cosHa > 1) return SunTimes.FALLBACK
    val ha = Math.toDegrees(acos(cosHa))
    val noonUtc = 720 - 4 * lon - eqTime
    val rise = (noonUtc - 4 * ha + utcOffsetMin).toInt()
    val set = (noonUtc + 4 * ha + utcOffsetMin).toInt()
    if (rise !in 0 until 24 * 60 || set !in 0 until 24 * 60 || set <= rise + 60) return SunTimes.FALLBACK
    return SunTimes(rise, set)
}

/** A city near the middle of each common time zone. No location permission: the zone is enough for a sky. */
internal val ZoneCentres = mapOf(
    // South-East Asia
    "Asia/Bangkok" to (13.75 to 100.5), "Asia/Ho_Chi_Minh" to (10.8 to 106.7), "Asia/Jakarta" to (-6.2 to 106.8),
    "Asia/Singapore" to (1.35 to 103.8), "Asia/Kuala_Lumpur" to (3.14 to 101.7), "Asia/Manila" to (14.6 to 121.0),
    "Asia/Yangon" to (16.8 to 96.2), "Asia/Vientiane" to (17.97 to 102.6), "Asia/Phnom_Penh" to (11.56 to 104.9),
    "Asia/Brunei" to (4.9 to 114.94), "Asia/Dili" to (-8.56 to 125.57), "Asia/Makassar" to (-5.14 to 119.42),
    "Asia/Jayapura" to (-2.53 to 140.72),
    // the rest of Asia
    "Asia/Tokyo" to (35.7 to 139.7), "Asia/Seoul" to (37.6 to 127.0), "Asia/Shanghai" to (31.2 to 121.5),
    "Asia/Hong_Kong" to (22.3 to 114.2), "Asia/Taipei" to (25.0 to 121.5), "Asia/Kolkata" to (22.6 to 88.4),
    "Asia/Dubai" to (25.2 to 55.3), "Asia/Dhaka" to (23.8 to 90.4), "Asia/Kathmandu" to (27.7 to 85.3),
    "Asia/Karachi" to (24.86 to 67.0), "Asia/Colombo" to (6.93 to 79.86), "Asia/Tehran" to (35.7 to 51.4),
    "Asia/Riyadh" to (24.7 to 46.7),
    // Europe and Africa
    "Europe/London" to (51.5 to -0.13), "Europe/Paris" to (48.86 to 2.35), "Europe/Berlin" to (52.5 to 13.4),
    "Europe/Madrid" to (40.4 to -3.7), "Europe/Rome" to (41.9 to 12.5), "Europe/Istanbul" to (41.0 to 28.98),
    "Europe/Moscow" to (55.75 to 37.6), "Africa/Cairo" to (30.04 to 31.24), "Africa/Lagos" to (6.5 to 3.4),
    "Africa/Nairobi" to (-1.29 to 36.8), "Africa/Johannesburg" to (-26.2 to 28.0),
    // the Americas
    "America/New_York" to (40.7 to -74.0), "America/Los_Angeles" to (34.05 to -118.2), "America/Chicago" to (41.9 to -87.6),
    "America/Denver" to (39.7 to -105.0), "America/Toronto" to (43.65 to -79.38), "America/Mexico_City" to (19.4 to -99.1),
    "America/Bogota" to (4.7 to -74.07), "America/Lima" to (-12.05 to -77.04), "America/Sao_Paulo" to (-23.55 to -46.6),
    "America/Argentina/Buenos_Aires" to (-34.6 to -58.4), "America/Anchorage" to (61.2 to -149.9),
    // Oceania
    "Pacific/Honolulu" to (21.3 to -157.9), "Australia/Sydney" to (-33.9 to 151.2), "Australia/Perth" to (-31.95 to 115.86),
    "Pacific/Auckland" to (-36.85 to 174.76),
)

/** Where the zone's clock is set for, or null for zones Xe doesn't know (then the sky uses 06:00/18:00). */
fun latLonFor(zone: ZoneId): Pair<Double, Double>? = ZoneCentres[zone.id]

/** Today's sun times where the phone is (by its time zone). */
fun sunToday(zone: ZoneId = ZoneId.systemDefault(), date: LocalDate = LocalDate.now(zone)): SunTimes {
    val (lat, lon) = latLonFor(zone) ?: return SunTimes.FALLBACK
    val offset = zone.rules.getOffset(date.atStartOfDay(zone).toInstant()).totalSeconds / 60
    return sunTimes(date, lat, lon, offset)
}
