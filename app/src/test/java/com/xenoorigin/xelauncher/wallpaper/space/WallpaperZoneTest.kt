package com.xenoorigin.xelauncher.wallpaper.space

import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.XeSettings
import org.junit.Test
import kotlinx.coroutines.flow.toList
import java.time.Instant
import java.time.ZoneId

class WallpaperZoneTest {
    @Test fun followPhone_whenUnset() = assertThat(wallpaperZone(XeSettings(), ZoneId.of("Asia/Bangkok")).id).isEqualTo("Asia/Bangkok")

    @Test fun chosenZoneWins() = assertThat(wallpaperZone(XeSettings(wallpaperZone = "Europe/London"), ZoneId.of("Asia/Bangkok")).id).isEqualTo("Europe/London")

    @Test fun badZoneId_fallsBackToPhone() = assertThat(wallpaperZone(XeSettings(wallpaperZone = "Nowhere/Land"), ZoneId.of("Asia/Tokyo")).id).isEqualTo("Asia/Tokyo")

    @Test fun knownCity() {
        val p = placeFor(ZoneId.of("Asia/Bangkok"), Instant.parse("2026-12-01T00:00:00Z"))
        assertThat(p.lat).isWithin(.1).of(13.75)
        assertThat(p.lon).isWithin(.1).of(100.5)
    }

    @Test fun unknownZone_usesOffsetLongitude() {
        val p = placeFor(ZoneId.of("Etc/GMT+5"), Instant.parse("2026-12-01T00:00:00Z"))
        assertThat(p.lon).isWithin(.1).of(-75.0)
        assertThat(p.lat).isWithin(.1).of(15.0)
    }

    @Test fun unknownZone_oddOffset_stillOnTheMap() {
        val p = placeFor(ZoneId.of("Pacific/Chatham"), Instant.parse("2026-12-01T00:00:00Z"))
        assertThat(p.lon).isIn(com.google.common.collect.Range.closed(-180.0, 180.0))
    }

    @Test fun choices_includeSoutheastAsia_andAreValid() {
        assertThat(WALLPAPER_ZONE_CHOICES).containsAtLeast("Asia/Bangkok", "Asia/Jakarta", "Asia/Manila", "Asia/Yangon")
        WALLPAPER_ZONE_CHOICES.forEach { ZoneId.of(it) }
        assertThat(WALLPAPER_ZONE_CHOICES.size).isAtLeast(40)
        val now = Instant.parse("2026-12-01T00:00:00Z")
        val offsets = WALLPAPER_ZONE_CHOICES.map { ZoneId.of(it).rules.getOffset(now).totalSeconds }
        assertThat(offsets).isInOrder()
        WALLPAPER_ZONE_CHOICES.forEach { assertThat(com.xenoorigin.xelauncher.wallpaper.latLonFor(ZoneId.of(it))).isNotNull() }
    }

    @Test fun defaults() {
        assertThat(XeSettings().wallpaperZone).isNull()
        assertThat(XeSettings().wallpaperFps).isEqualTo(60)
    }
}

/** Changing the wallpaper time zone redraws the sky at once (the first value is the saved one, not a change). */
class WallpaperZoneChangeTest {
    @Test fun onlyRealZoneChangesCount() = kotlinx.coroutines.runBlocking {
        val seen = zoneChanges(kotlinx.coroutines.flow.flowOf(
            XeSettings(), XeSettings(wallpaperFps = 30), XeSettings(wallpaperZone = "Asia/Tokyo"), XeSettings(wallpaperZone = "Asia/Tokyo", wallpaperMotion = false), XeSettings(),
        )).toList()
        assertThat(seen).containsExactly("Asia/Tokyo", null).inOrder()
    }
}
