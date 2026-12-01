package com.xenoorigin.xelauncher.wallpaper.space

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

class AstroTest {
    @Test fun juneSolstice_sunOverTropicOfCancer() = assertThat(Astro.subsolar(Instant.parse("2026-06-21T08:24:00Z")).lat).isWithin(.3).of(23.44)

    @Test fun marchEquinoxNoonUtc_sunNearGreenwich() {
        val p = Astro.subsolar(Instant.parse("2026-03-20T12:00:00Z"))
        assertThat(p.lat).isWithin(.5).of(0.0)
        assertThat(p.lon).isWithin(1.5).of(1.9)
    }

    @Test fun fullMoon_jan2026() {
        val m = Astro.moonPhase(Instant.parse("2026-01-03T10:03:00Z"))
        assertThat(m.illumination).isGreaterThan(.98)
    }

    @Test fun newMoon_jan2026() = assertThat(Astro.moonPhase(Instant.parse("2026-01-18T19:52:00Z")).illumination).isLessThan(.02)

    @Test fun waxingCrescentAfterNewMoon() {
        val m = Astro.moonPhase(Instant.parse("2026-01-22T12:00:00Z"))
        assertThat(m.waxing).isTrue()
        assertThat(m.illumination).isIn(Range.closed(.05, .45))
    }

    @Test fun waningAfterFullMoon() = assertThat(Astro.moonPhase(Instant.parse("2026-01-07T12:00:00Z")).waxing).isFalse()

    @Test fun elongation_fullIsOpposite() = assertThat(Astro.moonElongationDeg(Instant.parse("2026-01-03T10:03:00Z"))).isWithin(4.0).of(180.0)

    @Test fun elongation_isIn0to360() = repeat(60) { d ->
        assertThat(Astro.moonElongationDeg(Instant.parse("2026-01-01T00:00:00Z").plus(Duration.ofHours(d * 13L)))).isIn(Range.closedOpen(0.0, 360.0))
    }

    @Test fun bangkokLocalNoon() = assertThat(Astro.localSunAngleDeg(Instant.parse("2026-12-01T05:10:00Z"), GeoPoint(13.75, 100.5))).isWithin(3.0).of(0.0)

    @Test fun bangkokMidnight() = assertThat(abs(Astro.localSunAngleDeg(Instant.parse("2026-12-01T17:10:00Z"), GeoPoint(13.75, 100.5)))).isWithin(3.0).of(180.0)

    @Test fun londonSummer_usesInstantNotLocalClock() = assertThat(Astro.localSunAngleDeg(Instant.parse("2026-07-01T12:04:00Z"), GeoPoint(51.5, -0.13))).isWithin(3.0).of(0.0)

    @Test fun sublunar_latWithinMoonRange() = repeat(30) { d ->
        assertThat(abs(Astro.sublunar(Instant.parse("2026-01-01T00:00:00Z").plus(Duration.ofDays(d.toLong()))).lat)).isAtMost(29.0)
    }

    @Test fun fullMoon_sublunarOppositeSubsolar() {
        val t = Instant.parse("2026-01-03T10:03:00Z")
        val d = abs(((Astro.sublunar(t).lon - Astro.subsolar(t).lon) % 360 + 540) % 360 - 180)
        assertThat(d).isWithin(8.0).of(180.0)
    }

    @Test fun waxingMoon_brightLimbFacesWest() =
        assertThat(Astro.moonBrightLimbDeg(Instant.parse("2026-01-22T12:00:00Z"))).isIn(Range.open(200.0, 340.0))

    @Test fun waningMoon_brightLimbFacesEast() =
        assertThat(Astro.moonBrightLimbDeg(Instant.parse("2026-01-10T00:00:00Z"))).isIn(Range.open(20.0, 160.0))
}
