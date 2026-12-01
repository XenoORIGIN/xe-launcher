package com.xenoorigin.xelauncher.wallpaper.space

import java.time.Instant
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** How much of the moon is lit (0 = new, 1 = full) and whether it is growing. */
data class MoonPhase(val illumination: Double, val waxing: Boolean)

/**
 * Where the sun and the moon are, worked out on the phone from the time alone (no network, no location).
 * Low-precision formulas, good to about a degree: the Astronomical Almanac's sun and the main terms of Meeus'
 * lunar theory.
 */
object Astro {
    private const val RAD = Math.PI / 180

    private fun norm(d: Double): Double = ((d % 360) + 360) % 360

    /** Days since J2000.0 (2000-01-01 12:00 TT, close enough to UTC here). */
    private fun days(t: Instant): Double = (t.epochSecond + t.nano / 1e9) / 86400.0 - 10957.5

    /** Greenwich mean sidereal time in degrees. */
    private fun gmst(n: Double): Double = norm(280.46061837 + 360.98564736629 * n)

    private fun obliquity(n: Double): Double = 23.439 - 0.0000004 * n

    /** The sun's ecliptic longitude in degrees. */
    private fun sunLongitude(n: Double): Double {
        val g = norm(357.528 + 0.9856003 * n) * RAD
        return norm(280.460 + 0.9856474 * n + 1.915 * sin(g) + 0.020 * sin(2 * g))
    }

    /** The moon's ecliptic longitude and latitude in degrees (geocentric). */
    private fun moonEcliptic(n: Double): Pair<Double, Double> {
        val tc = n / 36525.0
        val l = 218.3164477 + 481267.88123421 * tc
        val d = norm(297.8501921 + 445267.1114034 * tc) * RAD
        val m = norm(357.5291092 + 35999.0502909 * tc) * RAD
        val mp = norm(134.9633964 + 477198.8675055 * tc) * RAD
        val f = norm(93.2720950 + 483202.0175233 * tc) * RAD
        val lon = l + 6.289 * sin(mp) + 1.274 * sin(2 * d - mp) + 0.658 * sin(2 * d) + 0.214 * sin(2 * mp) -
            0.186 * sin(m) - 0.114 * sin(2 * f) + 0.059 * sin(2 * d - 2 * mp) + 0.057 * sin(2 * d - m - mp) +
            0.053 * sin(2 * d + mp) + 0.046 * sin(2 * d - m) + 0.041 * sin(mp - m) - 0.035 * sin(d) - 0.031 * sin(mp + m)
        val lat = 5.128 * sin(f) + 0.281 * sin(mp + f) + 0.278 * sin(mp - f) + 0.173 * sin(2 * d - f) +
            0.055 * sin(2 * d - mp + f) + 0.046 * sin(2 * d - mp - f)
        return norm(lon) to lat
    }

    /** Right ascension and declination (degrees) of a point at ecliptic [lon]/[lat]. */
    private fun equatorial(lon: Double, lat: Double, n: Double): Pair<Double, Double> {
        val e = obliquity(n) * RAD
        val l = lon * RAD; val b = lat * RAD
        val ra = atan2(sin(l) * cos(e) - kotlin.math.tan(b) * sin(e), cos(l))
        val dec = asin(sin(b) * cos(e) + cos(b) * sin(e) * sin(l))
        return norm(ra / RAD) to dec / RAD
    }

    private fun overhead(ra: Double, dec: Double, n: Double): GeoPoint {
        var lon = norm(ra - gmst(n))
        if (lon > 180) lon -= 360
        return GeoPoint(dec, lon)
    }

    /** The place on Earth where the sun is straight overhead at [t]. */
    fun subsolar(t: Instant): GeoPoint {
        val n = days(t)
        val (ra, dec) = equatorial(sunLongitude(n), 0.0, n)
        return overhead(ra, dec, n)
    }

    /** The place on Earth where the moon is straight overhead at [t]. */
    fun sublunar(t: Instant): GeoPoint {
        val n = days(t)
        val (lon, lat) = moonEcliptic(n)
        val (ra, dec) = equatorial(lon, lat, n)
        return overhead(ra, dec, n)
    }

    /** How far the moon is east of the sun along the ecliptic: 0 = new, 90 = first quarter, 180 = full; 0..360. */
    fun moonElongationDeg(t: Instant): Double {
        val n = days(t)
        return norm(moonEcliptic(n).first - sunLongitude(n))
    }

    fun moonPhase(t: Instant): MoonPhase {
        val e = moonElongationDeg(t)
        return MoonPhase((1 - cos(e * RAD)) / 2, e < 180)
    }

    /**
     * Position angle of the moon's bright limb (the side facing the sun), degrees from north toward east, 0..360.
     * With north up and east on the left (the sky as seen from the ground), the lit side points to
     * (-sin, -cos) in screen coordinates.
     */
    fun moonBrightLimbDeg(t: Instant): Double {
        val n = days(t)
        val (sa, sd) = equatorial(sunLongitude(n), 0.0, n)
        val (ml, mb) = moonEcliptic(n)
        val (ma, md) = equatorial(ml, mb, n)
        val da = (sa - ma) * RAD
        val chi = atan2(cos(sd * RAD) * sin(da), sin(sd * RAD) * cos(md * RAD) - cos(sd * RAD) * sin(md * RAD) * cos(da))
        return norm(chi / RAD)
    }

    /** The sun's hour angle at [place]: 0 = local solar noon, ±180 = midnight, negative in the morning. */
    fun localSunAngleDeg(t: Instant, place: GeoPoint): Double {
        val s = subsolar(t)
        var a = norm(place.lon - s.lon)
        if (a >= 180) a -= 360
        return a
    }
}
