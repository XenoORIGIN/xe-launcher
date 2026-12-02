package com.xenoorigin.xelauncher.wallpaper.gpu

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.testutil.HostShader
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import com.xenoorigin.xelauncher.wallpaper.sea.SeaLayer
import com.xenoorigin.xelauncher.wallpaper.sea.SeaScene
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MotionAgslTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyKindHasSourceWithItsUniforms() = MotionKind.entries.forEach { k ->
        MotionAgsl.uniforms(k).forEach { u -> assertThat(MotionAgsl.source(k)).contains(u) }
        val declared = Regex("""uniform\s+float[234]?\s+(\w+)""").findAll(MotionAgsl.source(k)).map { it.groupValues[1] }.toSet()
        assertThat(MotionAgsl.uniforms(k).toSet()).isEqualTo(declared)
    }

    @Test fun sourcesUseOnlyAgslSafeConstructs() = MotionKind.entries.forEach { k ->
        val s = MotionAgsl.source(k)
        assertThat(s).doesNotContain("#version")
        assertThat(s).doesNotContain("texture(")
        assertThat(s).contains("half4 main(float2")
        assertThat(s).contains("uniform shader layer;")
    }

    // ---- the shaders really compile and do their job (rendered on the host GPU pipeline) ----

    private val stripes = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until 200) for (y in 0 until 100) setPixel(x, y, if ((x / 10) % 2 == 0) Color.WHITE else Color.BLACK)
    }

    private fun render(k: MotionKind, u: Map<String, FloatArray>, layer: Bitmap = stripes, w: Int = 200, h: Int = 100) =
        HostShader.render(MotionAgsl.source(k), u, mapOf("layer" to layer), w, h)

    private fun base(extra: Map<String, FloatArray>, layer: Bitmap = stripes) = mapOf(
        "iTime" to floatArrayOf(3f), "iResolution" to floatArrayOf(layer.width.toFloat(), layer.height.toFloat()),
        "iRect" to floatArrayOf(0f, 0f, 200f, 100f),
    ) + extra

    @Test fun seaWaves_noAmplitude_isThePaintedRow() {
        val b = render(MotionKind.SEA_WAVES, base(mapOf("iWave" to floatArrayOf(0f, 40f, 1f), "iGlint" to floatArrayOf(0f))))
        assertThat(Color.red(b.getPixel(5, 50))).isGreaterThan(240)
        assertThat(Color.red(b.getPixel(15, 50))).isLessThan(15)
    }

    @Test fun seaWaves_liftAndDropThePaint() {
        // a row painted only in its lower half: waves move its top edge up and down along the row
        val half = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { for (x in 0 until 200) for (y in 50 until 100) setPixel(x, y, Color.WHITE) }
        val b = render(MotionKind.SEA_WAVES, base(mapOf("iWave" to floatArrayOf(8f, 80f, 1f), "iGlint" to floatArrayOf(0f)), half), half)
        val edges = (0 until 200 step 10).map { x -> (0 until 100).first { y -> Color.alpha(b.getPixel(x, y)) > 128 } }
        assertThat(edges.max() - edges.min()).isAtLeast(8)
    }

    @Test fun cloudDrift_scrollsTheBank() {
        val wide = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888).apply { for (x in 0 until 400) for (y in 0 until 100) setPixel(x, y, if (x < 100 || x in 200 until 300) Color.WHITE else Color.TRANSPARENT) }
        val still = render(MotionKind.CLOUD_DRIFT, base(mapOf("iDrift" to floatArrayOf(0f, 0f)), wide), wide)
        val moved = render(MotionKind.CLOUD_DRIFT, base(mapOf("iDrift" to floatArrayOf(.5f, 0f)), wide), wide)
        assertThat(Color.alpha(still.getPixel(50, 50))).isGreaterThan(200)
        assertThat(Color.alpha(moved.getPixel(50, 50))).isLessThan(30)
        assertThat(Color.alpha(moved.getPixel(150, 50))).isGreaterThan(200)
    }

    @Test fun starTwinkle_inksAndDims() {
        val star = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { for (x in 40 until 48) for (y in 40 until 48) setPixel(x, y, Color.argb(200, 100, 200, 0)) }
        val b = render(MotionKind.STAR_TWINKLE, base(mapOf("iInk" to floatArrayOf(1f, .5f, 0f)), star), star)
        val c = b.getPixel(44, 44)
        assertThat(Color.alpha(c)).isIn(com.google.common.collect.Range.closed(40, 200))
        assertThat(Color.red(c)).isGreaterThan(Color.blue(c) + 100)
        assertThat(Color.alpha(b.getPixel(10, 10))).isEqualTo(0)
    }

    @Test fun earthClouds_noDrift_isTheLayer_driftMovesIt() {
        val disc = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { for (x in 95 until 105) for (y in 0 until 100) setPixel(x, y, Color.WHITE) }
        val u = base(mapOf("iGlobe" to floatArrayOf(100f, 50f, 50f), "iDrift" to floatArrayOf(0f)), disc)
        val still = render(MotionKind.EARTH_CLOUDS, u, disc)
        assertThat(Color.alpha(still.getPixel(100, 50))).isGreaterThan(200)
        val moved = render(MotionKind.EARTH_CLOUDS, u + ("iDrift" to floatArrayOf(.3f)), disc)
        assertThat(Color.alpha(moved.getPixel(100, 50))).isLessThan(30)
        assertThat((80 until 120).count { x -> Color.alpha(moved.getPixel(x, 50)) > 200 }).isAtLeast(4)
        assertThat(Color.alpha(still.getPixel(100, 2))).isLessThan(255) // outside the globe's rim fades
    }

    @Test @Config(sdk = [29], application = android.app.Application::class) fun belowApi33_noShader_andNoApi33ClassLoaded() {
        assertThat(MotionShaders.available()).isFalse()
        assertThat(MotionShaders.create(MotionKind.SEA_WAVES)).isNull()
        assertThat(MotionShaders.draw()).isNull()
        assertThat(MotionShaders.api33Touched).isFalse()
    }

    @Test @Config(sdk = [29], application = android.app.Application::class) fun seaStillMovesOnCpuBelowApi33() {
        var frames = 0
        rule.setContent { SeaLayer(SeaScene.DUSK, { Offset.Zero }, true, AsciiTint(AsciiColor.SKY, 0), Modifier.size(120.dp, 260.dp), onFrame = { frames++ }) }
        rule.waitUntil(20_000) { frames > 0 }
        rule.mainClock.autoAdvance = false
        val start = frames
        repeat(60) { rule.mainClock.advanceTimeByFrame() }
        assertThat(frames - start).isAtLeast(20)
    }
}

/** The painters hand their moving parts to the GPU when it is there, and draw them themselves when it says no. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MotionHandOffTest {
    private val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private val tint = AsciiTint(AsciiColor.SKY, 0)

    private class Fake(val accept: Boolean) : MotionDraw {
        val calls = mutableListOf<String>()
        override fun seaRow(c: android.graphics.Canvas, bmp: Bitmap, dst: android.graphics.RectF, t: Float, amp: Float, wavelength: Float, speed: Float, glint: Float) = accept.also { calls += "row" }
        override fun cloudBank(c: android.graphics.Canvas, bmp: Bitmap, dst: android.graphics.RectF, t: Float, scroll: Float, billow: Float) = accept.also { calls += "bank" }
        override fun stars(c: android.graphics.Canvas, bmp: Bitmap, dst: android.graphics.RectF, t: Float, ink: Int) = accept.also { calls += "stars" }
        override fun globeClouds(c: android.graphics.Canvas, bmp: Bitmap, dst: android.graphics.RectF, t: Float, cx: Float, cy: Float, r: Float, drift: Float) = accept.also { calls += "globe" }
    }

    private fun lumSum(b: Bitmap): Long { var s = 0L; for (y in 0 until b.height step 3) for (x in 0 until b.width step 3) s += Color.red(b.getPixel(x, y)); return s }

    @Test fun sea_rowsAndBankGoToTheGpu() {
        val l = com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.layers(ctx, SeaScene.DUSK, 180, 390)
        val f = Fake(true)
        val gpu = Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888).also { com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.drawFrame(android.graphics.Canvas(it), l, 2f, tint, f) }
        assertThat(f.calls.count { it == "row" }).isEqualTo(12)
        assertThat(f.calls.count { it == "bank" }).isAtLeast(1)
        // refused: drawn by the CPU exactly as without the GPU
        val no = Fake(false)
        val cpu = Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888).also { com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.drawFrame(android.graphics.Canvas(it), l, 2f, tint, no) }
        val plain = Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888).also { com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.drawFrame(android.graphics.Canvas(it), l, 2f, tint) }
        assertThat(lumSum(cpu)).isEqualTo(lumSum(plain))
        assertThat(lumSum(gpu)).isNotEqualTo(lumSum(plain))
        l.recycle()
    }

    @Test fun space_starsAndCloudsGoToTheGpu() {
        val l = com.xenoorigin.xelauncher.wallpaper.space.SpacePainter.layers(ctx, com.xenoorigin.xelauncher.wallpaper.space.SpaceScene.EARTH, 180, 390, java.time.Instant.parse("2026-12-01T05:00:00Z"), java.time.ZoneId.of("Asia/Bangkok"), gpu = true)
        val f = Fake(true)
        com.xenoorigin.xelauncher.wallpaper.space.SpacePainter.drawFrame(android.graphics.Canvas(Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888)), l, 2f, tint, f)
        assertThat(f.calls).containsAtLeast("stars", "globe")
        l.recycle()
    }

    @Test fun space_withoutGpu_hasNoStarGlyphLayer() {
        val l = com.xenoorigin.xelauncher.wallpaper.space.SpacePainter.layers(ctx, com.xenoorigin.xelauncher.wallpaper.space.SpaceScene.ORBIT, 180, 390, java.time.Instant.parse("2026-12-01T05:00:00Z"), java.time.ZoneId.of("Asia/Bangkok"), gpu = false)
        val f = Fake(true)
        com.xenoorigin.xelauncher.wallpaper.space.SpacePainter.drawFrame(android.graphics.Canvas(Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888)), l, 2f, tint, f)
        assertThat(f.calls).doesNotContain("stars")
        l.recycle()
    }
}

/** 4: each painted bitmap gets its shader once; later frames only change uniforms. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MotionShaderCacheTest {
    private val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private val tint = AsciiTint(AsciiColor.SKY, 0)

    private class FakeOps : ShaderOps<String> {
        var made = 0
        var draws = 0
        override fun make(kind: MotionKind, bmp: Bitmap): String { made++; return "$kind@${System.identityHashCode(bmp)}" }
        override fun uniform(s: String, name: String, vararg v: Float) {}
        override fun draw(c: android.graphics.Canvas, s: String, l: Float, t: Float, r: Float, b: Float) { draws++ }
    }

    @Test fun twoFramesOfTheSea_makeNoNewShaders() {
        val l = com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.layers(ctx, SeaScene.STORM, 180, 390)
        val ops = FakeOps()
        val motion = CachedMotionDraw(ops)
        val c = android.graphics.Canvas(Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888))
        com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.drawFrame(c, l, 1f, tint, motion)
        val first = ops.made
        assertThat(first).isEqualTo(15) // 12 rows and 3 cloud banks
        com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.drawFrame(c, l, 1.016f, tint, motion)
        assertThat(ops.made).isEqualTo(first)
        assertThat(ops.draws).isEqualTo(30)
        l.recycle()
    }

    @Test fun recycledBitmapsAreForgotten() {
        val ops = FakeOps()
        val motion = CachedMotionDraw(ops)
        val c = android.graphics.Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888))
        repeat(5) {
            val b = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            motion.stars(c, b, android.graphics.RectF(0f, 0f, 4f, 4f), 0f, Color.WHITE)
            b.recycle()
        }
        assertThat(motion.cached).isAtMost(1)
    }
}

/** 9: the shaders are compiled at start, off the main thread. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MotionWarmUpTest {
    @Test fun appStartWarmsTheShadersUp() {
        val graph = (androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>() as com.xenoorigin.xelauncher.XeApplication).graph
        val deadline = System.currentTimeMillis() + 10_000
        while (!MotionShaders.tried && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertThat(graph).isNotNull()
        assertThat(MotionShaders.tried).isTrue()
    }
}
