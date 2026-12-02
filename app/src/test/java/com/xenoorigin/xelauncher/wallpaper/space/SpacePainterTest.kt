package com.xenoorigin.xelauncher.wallpaper.space

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.atan2

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SpacePainterTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val tint = AsciiTint(AsciiColor.SKY, 0)
    private val bkk = ZoneId.of("Asia/Bangkok")

    private fun still(s: SpaceScene, iso: String, w: Int = 360, h: Int = 780) = SpacePainter.still(ctx, s, w, h, tint, Instant.parse(iso), bkk)
    private fun lumaOf(c: Int) = .299 * Color.red(c) + .587 * Color.green(c) + .114 * Color.blue(c)

    /** Mean brightness of a small patch around ([fx], [fy]) (fractions of the picture). */
    private fun luma(b: Bitmap, fx: Float, fy: Float): Double {
        val x0 = (fx * b.width).toInt(); val y0 = (fy * b.height).toInt()
        var t = 0.0; var n = 0
        for (y in y0 - 6..y0 + 6) for (x in x0 - 6..x0 + 6) { t += lumaOf(b.getPixel(x, y)); n++ }
        return t / n
    }

    private fun meanLuma(b: Bitmap, r: RectF): Double {
        var t = 0.0; var n = 0
        val cx = r.centerX(); val cy = r.centerY(); val rad = r.width() / 2 * .85f
        for (y in r.top.toInt() until r.bottom.toInt() step 2) for (x in r.left.toInt() until r.right.toInt() step 2) {
            if ((x - cx) * (x - cx) + (y - cy) * (y - cy) > rad * rad) continue
            t += lumaOf(b.getPixel(x, y)); n++
        }
        return t / n
    }

    private fun warmPixels(b: Bitmap): Int {
        var n = 0
        for (y in 0 until b.height) for (x in 0 until b.width) {
            val c = b.getPixel(x, y)
            if (Color.red(c) > 140 && Color.red(c) > Color.blue(c) + 110) n++ // town-light orange, not desert tan
        }
        return n
    }

    private fun angleBetween(a: PointF, b: PointF, c: PointF): Double {
        val d = Math.toDegrees(atan2((a.y - c.y).toDouble(), (a.x - c.x).toDouble()) - atan2((b.y - c.y).toDouble(), (b.x - c.x).toDouble()))
        return abs(((d % 360) + 540) % 360 - 180)
    }

    private val earthCentreY get() = SpacePainter.EARTH_CY

    // Bangkok noon vs midnight: the middle of Earth is lit at noon, dark at midnight.
    @Test fun earth_noonLit_midnightDark() {
        val noon = still(SpaceScene.EARTH, "2026-12-01T05:10:00Z")
        val night = still(SpaceScene.EARTH, "2026-12-01T17:10:00Z")
        assertThat(luma(noon, .5f, earthCentreY)).isGreaterThan(luma(night, .5f, earthCentreY) + 40)
    }

    @Test fun earth_nightSideHasCityLights() = assertThat(warmPixels(still(SpaceScene.EARTH, "2026-12-01T17:10:00Z"))).isGreaterThan(30)

    @Test fun earth_noonHasFewerLightsThanMidnight() =
        assertThat(warmPixels(still(SpaceScene.EARTH, "2026-12-01T05:10:00Z"))).isLessThan(warmPixels(still(SpaceScene.EARTH, "2026-12-01T17:10:00Z")))

    @Test fun moon_fullBrighterThanNew() {
        val r = SpacePainter.moonDisc(360, 780)
        assertThat(meanLuma(still(SpaceScene.MOON, "2026-01-03T10:03:00Z"), r)).isGreaterThan(meanLuma(still(SpaceScene.MOON, "2026-01-18T19:52:00Z"), r) + 50)
    }

    @Test fun moon_waxingCrescentLitOnTheSunSide() {
        // a waxing moon in the evening: the sun has set in the west, so the lit edge faces west (right, north up)
        val b = still(SpaceScene.MOON, "2026-01-22T12:00:00Z")
        val r = SpacePainter.moonDisc(360, 780)
        // a 15 % crescent: lit from 0.71 to 1.0 of the radius, so look in its middle (0.88)
        val right = luma(b, (r.centerX() + r.width() * .44f) / 360f, r.centerY() / 780f)
        val left = luma(b, (r.centerX() - r.width() * .44f) / 360f, r.centerY() / 780f)
        assertThat(right).isGreaterThan(left + 30)
    }

    @Test fun orbit_fullMoonOppositeTheSun() {
        val l = SpacePainter.layers(ctx, SpaceScene.ORBIT, 360, 780, Instant.parse("2026-01-03T10:03:00Z"), bkk)
        val (sun, moon) = SpacePainter.markerPositions(l)
        assertThat(angleBetween(sun, moon, SpacePainter.orbitCentre(l))).isWithin(15.0).of(180.0)
        l.recycle()
    }

    @Test fun orbit_newMoonNextToTheSun_andNoonAtTheTop() {
        val l = SpacePainter.layers(ctx, SpaceScene.ORBIT, 360, 780, Instant.parse("2026-01-18T05:00:00Z"), bkk)
        val (sun, moon) = SpacePainter.markerPositions(l)
        val c = SpacePainter.orbitCentre(l)
        assertThat(angleBetween(sun, moon, c)).isLessThan(20.0)
        assertThat(sun.y).isLessThan(c.y) // Bangkok noon-ish: the sun is on the top half of the dial
        assertThat(abs(sun.x - c.x)).isLessThan(abs(sun.y - c.y) * .3f)
        l.recycle()
    }

    @Test fun drawFrameMovesTheClouds() {
        val l = SpacePainter.layers(ctx, SpaceScene.EARTH, 360, 780, Instant.parse("2026-12-01T05:10:00Z"), bkk)
        fun frame(t: Float) = Bitmap.createBitmap(360, 780, Bitmap.Config.ARGB_8888).also { SpacePainter.drawFrame(Canvas(it), l, t, tint) }
        val a = frame(0f); val b = frame(20f)
        var diff = 0
        for (y in 0 until 780 step 3) for (x in 0 until 360 step 3) if (a.getPixel(x, y) != b.getPixel(x, y)) diff++
        assertThat(diff).isGreaterThan(200)
        l.recycle()
    }

    @Test fun everySceneDrawsAtPhoneSize() = SpaceScene.entries.forEach { s ->
        val b = still(s, "2026-12-01T00:00:00Z", 1080, 2400)
        assertThat(b.width).isEqualTo(1080)
        assertThat(b.getPixel(3, 3) ushr 24).isEqualTo(255)
    }

    @Test fun unknownZoneStillDraws() = SpaceScene.entries.forEach { s ->
        assertThat(SpacePainter.still(ctx, s, 200, 420, tint, Instant.parse("2026-07-01T12:00:00Z"), ZoneId.of("Pacific/Chatham")).height).isEqualTo(420)
    }

    /** Each scene at Bangkok 07:00, 12:00, 19:00 and 00:00, side by side (record mode only). */
    @Test fun screenshots() {
        if (System.getProperty("roborazzi.test.record") != "true") return
        val w = 540; val h = 1200
        val times = listOf("07" to "2026-12-01T00:00:00Z", "12" to "2026-12-01T05:00:00Z", "19" to "2026-12-01T12:00:00Z", "00" to "2026-12-01T17:00:00Z")
        File("src/test/screenshots").mkdirs()
        SpaceScene.entries.forEach { s ->
            val out = Bitmap.createBitmap(w * 4 + 60, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            times.forEachIndexed { i, (_, iso) -> c.drawBitmap(still(s, iso, w, h), i * (w + 20f), 0f, null) }
            File("src/test/screenshots/space_${s.name.lowercase()}.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    // the phone's still copy never needs the GPU's star layer
    @Test fun stillPicture_buildsNoGpuStarLayer() {
        val was = SpacePainter.gpuDefault
        SpacePainter.gpuDefault = { true }
        try {
            val before = SpacePainter.starLayersMade
            still(SpaceScene.ORBIT, "2026-12-01T05:00:00Z", 120, 260)
            assertThat(SpacePainter.starLayersMade).isEqualTo(before)
        } finally { SpacePainter.gpuDefault = was }
    }
}
