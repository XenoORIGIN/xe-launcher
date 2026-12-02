package com.xenoorigin.xelauncher.wallpaper.space

import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.ZoneCentres
import com.xenoorigin.xelauncher.wallpaper.latLonFor
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map

/** A place on Earth in degrees: north and east are positive. */
data class GeoPoint(val lat: Double, val lon: Double)

/** The zone whose sky the space wallpapers show: the chosen one, or the phone's (also when the saved id is unknown). */
fun wallpaperZone(s: XeSettings, phone: ZoneId = ZoneId.systemDefault()): ZoneId =
    s.wallpaperZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: phone

/**
 * Where the sky is seen from: the zone's city, or, for a zone Xe doesn't know, the longitude its clock is set for
 * (15° an hour, at [at]) at latitude 15°.
 */
fun placeFor(zone: ZoneId, at: Instant): GeoPoint {
    latLonFor(zone)?.let { (lat, lon) -> return GeoPoint(lat, lon) }
    val hours = zone.rules.getOffset(at).totalSeconds / 3600.0
    var lon = hours * 15.0
    while (lon > 180) lon -= 360
    while (lon < -180) lon += 360
    return GeoPoint(15.0, lon)
}

/** The cities offered for the wallpaper time zone, west to east (by their winter offset). */
val WALLPAPER_ZONE_CHOICES: List<String> = run {
    val ref = Instant.parse("2026-01-15T00:00:00Z")
    ZoneCentres.keys.sortedWith(compareBy<String> { ZoneId.of(it).rules.getOffset(ref).totalSeconds }.thenBy { it })
}

/** The wallpaper time zone each time it is changed (null = back to following the phone); not the saved value at start. */
fun zoneChanges(settings: kotlinx.coroutines.flow.Flow<XeSettings>): kotlinx.coroutines.flow.Flow<String?> =
    settings.map { it.wallpaperZone }.distinctUntilChanged().drop(1)
