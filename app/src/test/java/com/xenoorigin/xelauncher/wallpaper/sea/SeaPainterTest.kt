package com.xenoorigin.xelauncher.wallpaper.sea

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.AsciiColor
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SeaPainterTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val tint = AsciiTint(AsciiColor.SKY, 0)

    private fun luma(c: Int) = .299 * Color.red(c) + .587 * Color.green(c) + .114 * Color.blue(c)
    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    private fun avgLuma(b: Bitmap) = pixels(b).map { luma(it) }.average()
    private fun transparent(b: Bitmap) = pixels(b).count { Color.alpha(it) < 255 }
    private fun frame(l: SeaLayers, t: Float) = Bitmap.createBitmap(l.w, l.h, Bitmap.Config.ARGB_8888).also { SeaPainter.drawFrame(Canvas(it), l, t, tint) }

    @Test fun duskTopIsLavenderAndSeaDarkerBelow() {
        val b = SeaPainter.still(ctx, SeaScene.DUSK, 360, 780, tint)
        val top = b.getPixel(180, 4); val low = b.getPixel(180, 770)
        assertThat(Color.blue(top)).isGreaterThan(Color.red(top))
        assertThat(luma(low)).isLessThan(luma(top) - 60)
    }

    @Test fun nightIsDark() {
        assertThat(luma(SeaPainter.still(ctx, SeaScene.NIGHT, 360, 780, tint).getPixel(180, 40))).isLessThan(70.0)
    }

    @Test fun stormSitsBetween() {
        assertThat(avgLuma(SeaPainter.still(ctx, SeaScene.STORM, 360, 780, tint))).isIn(com.google.common.collect.Range.closed(60.0, 170.0))
    }

    @Test fun sameSizeSamePicture() {
        assertThat(pixels(SeaPainter.still(ctx, SeaScene.DUSK, 200, 400, tint))).isEqualTo(pixels(SeaPainter.still(ctx, SeaScene.DUSK, 200, 400, tint)))
    }

    @Test fun fillsEveryPixelAtOddSizes() {
        listOf(1080 to 2400, 2400 to 1080, 1600 to 2560, 320 to 1200).forEach { (w, h) ->
            SeaScene.entries.forEach { s -> assertThat(transparent(SeaPainter.still(ctx, s, w / 3, h / 3, tint))).isEqualTo(0) }
        }
    }

    @Test fun motionMovesTheWater() {
        SeaScene.entries.forEach { s ->
            val l = SeaPainter.layers(ctx, s, 360, 780)
            assertThat(pixels(frame(l, 0f))).isNotEqualTo(pixels(frame(l, 1f)))
        }
    }

    // Liquid Glass bends a small copy of the moving sea; it must line up with the still picture it replaces.
    @Test fun glassFrameLinesUpWithTheStillPicture() {
        val l = SeaPainter.layers(ctx, SeaScene.DUSK, 404, 874) // the moving sea is drawn 1.12x the screen
        val glass = Bitmap.createBitmap(180, 389, Bitmap.Config.ARGB_8888)
        SeaPainter.drawGlassFrame(glass, l, 0f, tint)
        val still = Bitmap.createScaledBitmap(SeaPainter.still(ctx, SeaScene.DUSK, 404, 874, tint), 180, 389, true)
        var far = 0
        for (y in 0 until 389 step 13) for (x in 0 until 180 step 11) {
            val a = glass.getPixel(x, y); val b = still.getPixel(x, y)
            if (Math.abs(luma(a) - luma(b)) > 40) far++
        }
        assertThat(far).isLessThan(30) // a few ASCII glyphs land differently at small sizes; the scene must match
    }

    @Test fun glassFrameMovesWithTheSea() {
        val l = SeaPainter.layers(ctx, SeaScene.DUSK, 404, 874)
        val a = Bitmap.createBitmap(180, 389, Bitmap.Config.ARGB_8888); SeaPainter.drawGlassFrame(a, l, 0f, tint)
        val b = Bitmap.createBitmap(180, 389, Bitmap.Config.ARGB_8888); SeaPainter.drawGlassFrame(b, l, 2f, tint)
        assertThat(pixels(a)).isNotEqualTo(pixels(b))
    }

    // The glass copy is drawn off the main thread; the sea may be put away meanwhile. That must not crash Home.
    @Test fun aGlassFrameAfterTheSeaIsPutAwayDrawsNothing() {
        val l = SeaPainter.layers(ctx, SeaScene.DUSK, 360, 780)
        val twin = l.twin()
        l.recycle()
        val b = Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888)
        SeaPainter.drawGlassFrame(b, twin, 1f, tint)
        assertThat(b.getPixel(90, 200)).isEqualTo(0)
    }
}
