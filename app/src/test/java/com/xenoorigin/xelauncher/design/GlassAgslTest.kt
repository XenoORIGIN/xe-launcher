package com.xenoorigin.xelauncher.design

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.testutil.HostShader
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class GlassAgslTest {
    private val dp = 2.75f
    private val grey = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF808080.toInt()) }

    private fun uniforms(
        strength: Float? = null, bubble: Offset = Offset.Zero, bubbleR: Float = 0f, melt: Float = 0f,
    ): GlassUniforms {
        val (band, s, chroma) = glassLens(dp, 80f)
        return GlassUniforms(
            rect = Rect(Offset(100f, 60f) - Offset(80f, 40f), Offset(100f, 60f) + Offset(80f, 40f)), corner = 24f,
            bubble = bubble, bubbleR = bubbleR, melt = melt,
            toImg = glassAffine(Offset.Zero, 1f),
            band = band, strength = strength ?: s, chroma = chroma,
            light = Offset(-.6f, -.8f), film = .06f, dim = 0f, vibrancy = 1.2f, dp = dp,
        )
    }

    private fun render(u: GlassUniforms, wall: Bitmap = grey, w: Int = 200, h: Int = 120) =
        HostShader.render(GlassAgsl.SOURCE, u.toMap(), mapOf("img" to wall), w, h)

    private fun lum(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    @Test fun outsideTheShape_isClear() {
        assertThat(Color.alpha(render(uniforms()).getPixel(5, 5))).isEqualTo(0)
    }

    @Test fun centre_isOpaqueWallpaper() {
        val c = render(uniforms()).getPixel(100, 60)
        assertThat(Color.alpha(c)).isEqualTo(255)
        assertThat(abs(Color.red(c) - 128)).isAtMost(12)
    }

    @Test fun topRim_isBrighterThanCentre_andThanBottomRim() {
        val b = render(uniforms())
        assertThat(lum(b.getPixel(100, 21))).isGreaterThan(lum(b.getPixel(100, 60)))
        assertThat(lum(b.getPixel(100, 21))).isGreaterThan(lum(b.getPixel(100, 98)))
    }

    @Test fun edgeBand_bendsStripes_centreDoesNot() {
        val stripes = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
        for (x in 0 until 200) for (y in 0 until 400) stripes.setPixel(x, y, if ((x / 5) % 2 == 0) Color.BLACK else Color.WHITE)
        val flat = render(uniforms(strength = 0f), stripes)
        val bent = render(uniforms(), stripes)
        // Somewhere in the band just inside the left edge the bend lands on another stripe.
        assertThat((21..30).maxOf { x -> abs(Color.green(bent.getPixel(x, 60)) - Color.green(flat.getPixel(x, 60))) }).isGreaterThan(40)
        assertThat(abs(Color.green(bent.getPixel(102, 60)) - Color.green(flat.getPixel(102, 60)))).isAtMost(2)
    }

    @Test fun bubbleMeltsIntoBar() {
        val melted = render(uniforms(bubble = Offset(230f, 60f), bubbleR = 30f, melt = 48f), w = 280)
        val apart = render(uniforms(bubble = Offset(230f, 60f), bubbleR = 30f, melt = 0f), w = 280)
        assertThat(Color.alpha(melted.getPixel(190, 60))).isGreaterThan(0)
        assertThat(Color.alpha(apart.getPixel(190, 60))).isEqualTo(0)
    }

    @Test fun uniformMap_hasEveryUniformOfTheSource() {
        val names = Regex("""uniform\s+float[234]?(?:x[234])?\s+(\w+)""").findAll(GlassAgsl.SOURCE).map { it.groupValues[1] }.toSet()
        assertThat(uniforms().toMap().keys).isEqualTo(names)
    }

    @Test fun lens_staysThinOnBigPanels() {
        assertThat(glassLens(2.75f, 600f).first).isEqualTo(24 * 2.75f)
        assertThat(glassLens(2.75f, 40f).first).isEqualTo(12f)
    }

    @Test fun teardrop_roundsEachCornerOnItsOwn() {
        val u = uniforms().copy(corner = 40f, tr = 40f, br = 6f, bl = 40f)
        val b = render(u)
        assertThat(Color.alpha(b.getPixel(176, 96))).isGreaterThan(0) // the sharp bottom-right corner is filled
        assertThat(Color.alpha(b.getPixel(24, 24))).isEqualTo(0)       // the round top-left corner is not
    }

    @Test fun meltedNeck_hasNoSeam() {
        val b = render(uniforms(bubble = Offset(230f, 60f), bubbleR = 30f, melt = 48f), w = 280)
        for (y in listOf(56, 60, 64)) {
            val step = (176 until 206).maxOf { x -> abs(lum(b.getPixel(x + 1, y)) - lum(b.getPixel(x, y))) }
            assertThat(step).isLessThan(30)
        }
    }

    @Test fun affineMap_isColumnMajor() {
        assertThat(glassAffine(Offset(75f, 115f), .5f).toList()).containsExactly(.5f, 0f, 0f, 0f, .5f, 0f, 75f, 115f, 1f).inOrder()
    }
}
