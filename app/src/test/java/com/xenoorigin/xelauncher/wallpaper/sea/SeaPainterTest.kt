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

    // ---- 2.4: richer seas ----

    @Test fun duskAndStormHaveThreeCloudBanks_atDifferentSpeeds() = listOf(SeaScene.DUSK, SeaScene.STORM).forEach { s ->
        val l = SeaPainter.layers(ctx, s, 1080, 2400)
        assertThat(l.banks).hasSize(3)
        assertThat(l.banks.map { it.speed }.distinct()).hasSize(3)
        // nearer (higher on screen here: over our heads) clouds drift faster than the far ones at the horizon
        assertThat(l.banks.maxBy { it.top }.speed).isLessThan(l.banks.minBy { it.top }.speed)
        l.recycle()
    }

    @Test fun nightHasNoCloudBanks() = assertThat(SeaPainter.layers(ctx, SeaScene.NIGHT, 360, 780).banks).isEmpty()

    /** Bytes of every painted bitmap of a sea. */
    private fun bytes(l: SeaLayers) = listOfNotNull(l.sky, l.ship?.bmp).sumOf { it.byteCount.toLong() } +
        l.rows.sumOf { it.bmp.byteCount.toLong() } + l.banks.sumOf { it.bitmap.byteCount.toLong() }

    // 2.4 beta1 paints at the screen's own density (one painted pixel per screen pixel), so the old budget (1.5x the
    // 2.3 seas: dusk 12 165 240, storm 13 723 260 bytes at 1210x2690) no longer holds. Measured with real density, one
    // width per row and bank, a 16-bit sky: dusk 28 674 580, storm 32 302 480 (+ 3.8 MB of cached water text).
    // Kept within 10 % of that.
    @Test fun memoryStaysWithinBudget() {
        val dusk = SeaPainter.layers(ctx, SeaScene.DUSK, 1210, 2690)
        assertThat(bytes(dusk)).isAtMost(28_674_580L * 11 / 10)
        dusk.recycle()
        val storm = SeaPainter.layers(ctx, SeaScene.STORM, 1210, 2690)
        assertThat(bytes(storm)).isAtMost(32_302_480L * 11 / 10)
        storm.recycle()
    }

    @Test fun banksDriftAtTheirOwnPace() {
        val l = SeaPainter.layers(ctx, SeaScene.DUSK, 360, 780)
        // the sky band of each bank changes between two moments
        val a = frame(l, 0f); val b = frame(l, 30f)
        l.banks.forEach { bank ->
            val y = ((bank.top + bank.height * .6f) * l.unit).toInt().coerceIn(0, 779)
            assertThat((0 until 360).count { x -> a.getPixel(x, y) != b.getPixel(x, y) }).isGreaterThan(10)
        }
        l.recycle()
    }

    @Test fun asciiFollowsTheLight_waterUnderTheBrightSkyIsHeavier() {
        // the same row of water is inked more where the light falls on it than in the shade
        assertThat(SeaPainter.waterLight(SeaScene.DUSK, .62f, .3f)).isGreaterThan(SeaPainter.waterLight(SeaScene.DUSK, .05f, .3f) + .2f)
    }

    // ---- 3: 60 fps on the main thread without ~1,200 characters a frame ----

    private class CountingCanvas(b: Bitmap) : Canvas(b) {
        var texts = 0
        override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) { texts++; super.drawText(text, x, y, paint) }
        override fun drawText(text: String, start: Int, end: Int, x: Float, y: Float, paint: android.graphics.Paint) { texts++; super.drawText(text, start, end, x, y, paint) }
        override fun drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: android.graphics.Paint) { texts++; super.drawText(text, index, count, x, y, paint) }
        override fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: android.graphics.Paint) { texts++; super.drawText(text, start, end, x, y, paint) }
    }

    /** Characters drawn on the screen's canvas per frame, over one second at 60 frames. */
    private fun textsPerFrame(scene: SeaScene, cache: Boolean): Double {
        val l = SeaPainter.layers(ctx, scene, 360, 780)
        val c = CountingCanvas(Bitmap.createBitmap(360, 780, Bitmap.Config.ARGB_8888))
        for (i in 0 until 60) SeaPainter.drawFrame(c, l, 10f + i / 60f, tint, null, cacheText = cache)
        l.recycle()
        return c.texts / 60.0
    }

    @Test fun sixtyFps_waterCharactersComeFromACachedLayer() = SeaScene.entries.forEach { s ->
        val plain = textsPerFrame(s, cache = false)
        val cached = textsPerFrame(s, cache = true)
        assertThat(plain).isGreaterThan(500.0) // the water alone is hundreds of characters
        assertThat(cached).isLessThan(250.0) // rain and stars only; the water is one picture
    }

    @Test fun cachedWater_isRedrawnAboutFifteenTimesASecond() {
        val l = SeaPainter.layers(ctx, SeaScene.DUSK, 360, 780)
        val c = Canvas(Bitmap.createBitmap(360, 780, Bitmap.Config.ARGB_8888))
        val before = l.waterRedraws
        for (i in 0 until 60) SeaPainter.drawFrame(c, l, 10f + i / 60f, tint, null, cacheText = true)
        assertThat(l.waterRedraws - before).isIn(com.google.common.collect.Range.closed(12, 17))
        l.recycle()
    }

    @Test fun cachedWater_looksLikeTheWaterDrawnDirectly() {
        val l = SeaPainter.layers(ctx, SeaScene.DUSK, 360, 780)
        val a = Bitmap.createBitmap(360, 780, Bitmap.Config.ARGB_8888).also { SeaPainter.drawFrame(Canvas(it), l, 3f, tint, null, cacheText = true) }
        val b = Bitmap.createBitmap(360, 780, Bitmap.Config.ARGB_8888).also { SeaPainter.drawFrame(Canvas(it), l, 3f, tint) }
        var far = 0
        for (y in 300 until 780 step 7) for (x in 0 until 360 step 5) if (Math.abs(luma(a.getPixel(x, y)) - luma(b.getPixel(x, y))) > 60) far++
        assertThat(far).isLessThan(120)
        l.recycle()
    }
}
