package com.xenoorigin.xelauncher.design

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.setFrom
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.home.WallMapping
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class GlassNodeTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val frames = mutableListOf<Triple<Offset, Float, Boolean>>()
    private val moves = mutableListOf<Offset>()
    private val defaultFactory = glassShaderFactory

    @Before fun spy() {
        glassDrawSpy = { o, s, shader -> frames += Triple(o, s, shader) }
        glassInvalidateSpy = { o -> moves += o }
    }

    @After fun reset() { glassDrawSpy = null; glassInvalidateSpy = null; glassShaderFactory = defaultFactory; resetGlassShader() }

    /** The window as drawn (captureToImage stalls under Robolectric). Drawing also dispatches layout-rect callbacks. */
    private fun windowBitmap(): Bitmap { val v = rule.activity.window.decorView; return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) } }

    /** Where Compose content starts in the window (below any decor). */
    private fun statusTop(): Int { val l = IntArray(2); rule.activity.findViewById<android.view.View>(android.R.id.content).getLocationInWindow(l); return l[1] }

    private val copy: ImageBitmap = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4060A0.toInt()) }.asImageBitmap()
    private fun backdrop(img: ImageBitmap? = copy) = GlassBackdrop({ img }, { Offset.Zero }, { Size(720f, 1280f) })

    /** Applies a column-major 3×3 homography to (x, y). */
    private fun apply(h: FloatArray, x: Float, y: Float): Offset {
        val qx = h[0] * x + h[3] * y + h[6]; val qy = h[1] * x + h[4] * y + h[7]; val qz = h[2] * x + h[5] * y + h[8]
        return Offset(qx / qz, qy / qz)
    }

    @Test fun homography_followsTranslationAndScale() {
        val m = WallMapping(2f, Offset(-50f, -30f))
        val local = androidx.compose.ui.graphics.Matrix().apply { translate(100f, 200f) }
        val h = FloatArray(9); glassHomography(local, m, h)
        assertThat(apply(h, 0f, 0f).x).isWithin(1e-3f).of(75f); assertThat(apply(h, 0f, 0f).y).isWithin(1e-3f).of(115f)
        assertThat(apply(h, 10f, 0f).x).isWithin(1e-3f).of(80f)
    }

    @Test fun homography_followsA3dPageTurn() {
        val m = WallMapping(1.5f, Offset(-20f, -40f))
        // A page turned 16° around Y with a camera, like the Home pager's page effect.
        val cam = android.graphics.Camera().apply { setLocation(0f, 0f, -14f); rotateY(16f) }
        val am = android.graphics.Matrix(); cam.getMatrix(am); am.preTranslate(-200f, -300f); am.postTranslate(260f, 330f)
        val local = androidx.compose.ui.graphics.Matrix().apply { setFrom(am) }
        val h = FloatArray(9); glassHomography(local, m, h)
        for ((x, y) in listOf(0f to 0f, 300f to 0f, 300f to 500f, 120f to 260f)) {
            val pts = floatArrayOf(x, y); am.mapPoints(pts)
            val want = Offset((pts[0] - m.offset.x) / m.scale, (pts[1] - m.offset.y) / m.scale)
            val got = apply(h, x, y)
            assertThat(got.x).isWithin(.05f).of(want.x); assertThat(got.y).isWithin(.05f).of(want.y)
        }
    }

    @Test fun outlineIsBuiltOncePerSize() {
        var built = 0
        val counting = object : androidx.compose.ui.graphics.Shape {
            override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) =
                RoundedCornerShape(20.dp).createOutline(size, layoutDirection, density).also { built++ }
        }
        rule.setContent { CompositionLocalProvider(LocalGlassBackdrop provides backdrop()) { Box(Modifier.size(80.dp).liquidGlass(counting)) } }
        rule.waitForIdle(); built = 0
        repeat(3) { windowBitmap() }
        assertThat(built).isAtMost(1)
    }

    @Test fun shaderIsMadeOnce_andAFailureIsRemembered() {
        var made = 0
        glassShaderFactory = { made++; null }
        resetGlassShader()
        glassShader(); glassShader()
        assertThat(made).isEqualTo(1)
    }

    @Test fun aBrokenShaderStaysOff() {
        resetGlassShader()
        markGlassShaderBroken()
        var made = 0
        glassShaderFactory = { made++; null }
        assertThat(glassShader()).isNull()
        assertThat(made).isEqualTo(0)
    }

    @Test fun onlyFreeFormOutlinesAreClipped() {
        val d = androidx.compose.ui.unit.Density(2f); val ld = androidx.compose.ui.unit.LayoutDirection.Ltr; val sz = Size(100f, 100f)
        assertThat(glassClipsToOutline(RoundedCornerShape(20.dp).createOutline(sz, ld, d))).isFalse()
        assertThat(glassClipsToOutline(RoundedCornerShape(50, 50, 12, 50).createOutline(sz, ld, d))).isFalse()
        assertThat(glassClipsToOutline(androidx.compose.ui.graphics.Outline.Generic(androidx.compose.ui.graphics.Path()))).isTrue()
    }

    @Test fun light_comesFromTopLeft_andTurnsWithTilt() {
        val l = glassLight(Offset.Zero)
        assertThat(l.x).isWithin(1e-4f).of(-.6f); assertThat(l.y).isWithin(1e-4f).of(-.8f)
        assertThat(glassLight(Offset(1f, 0f)).x).isGreaterThan(-.6f)
        assertThat(glassLight(Offset(1f, 0f)).getDistance()).isWithin(1e-4f).of(1f)
    }

    @Test fun shaderOnlyWhereItCanRun() {
        assertThat(glassUsesShader(sdk = 34, hardware = true, lite = false, hasCopy = true)).isTrue()
        assertThat(glassUsesShader(sdk = 32, hardware = true, lite = false, hasCopy = true)).isFalse()
        assertThat(glassUsesShader(sdk = 34, hardware = false, lite = false, hasCopy = true)).isFalse()
        assertThat(glassUsesShader(sdk = 34, hardware = true, lite = true, hasCopy = true)).isFalse()
        assertThat(glassUsesShader(sdk = 34, hardware = true, lite = false, hasCopy = false)).isFalse()
    }

    @Test fun placementMove_redrawsWithNewOrigin() {
        var x by mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop()) {
                Box(Modifier.offset { IntOffset(x, 0) }) { Box(Modifier.size(80.dp).liquidGlass(RoundedCornerShape(20.dp))) }
            }
        }
        rule.waitForIdle()
        val before = moves.last().x
        x = 300; rule.waitForIdle()
        assertThat(moves.last().x - before).isWithin(.5f).of(300f)
        windowBitmap()
        assertThat(frames.last().first.x - before).isWithin(.5f).of(300f)
    }

    @Test fun layerMove_redrawsWithNewOrigin() {
        var y by mutableFloatStateOf(0f)
        rule.setContent {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop()) {
                Box(Modifier.graphicsLayer { translationY = y }) { Box(Modifier.size(80.dp).liquidGlass(RoundedCornerShape(20.dp))) }
            }
        }
        rule.waitForIdle()
        val before = moves.last().y
        y = 500f; rule.waitForIdle()
        // The layer move is reported after the frame that moved it is drawn; that draw also reads the new spot.
        windowBitmap()
        assertThat(moves.last().y - before).isWithin(.5f).of(500f)
        assertThat(frames.last().first.y - before).isWithin(.5f).of(500f)
    }

    @Test fun noShader_drawsFallback_withoutCrash() {
        glassShaderFactory = { null }
        rule.setContent {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop()) { Box(Modifier.size(80.dp).liquidGlass(RoundedCornerShape(20.dp))) }
        }
        rule.waitForIdle()
        val b = windowBitmap()
        assertThat(frames.last().third).isFalse()
        assertThat(android.graphics.Color.alpha(b.getPixel(20, 20 + statusTop()))).isGreaterThan(0)
    }

    @Test fun noWallpaperCopy_drawsFilm_withoutCrash() {
        rule.setContent {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop(null)) { Box(Modifier.size(80.dp).liquidGlass(RoundedCornerShape(20.dp))) }
        }
        rule.waitForIdle()
        val b = windowBitmap()
        assertThat(frames).isNotEmpty()
        assertThat(android.graphics.Color.alpha(b.getPixel(20, 20 + statusTop()))).isGreaterThan(0)
    }

    @Test fun zeroSize_drawsNothing() {
        rule.setContent {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop()) { Box(Modifier.size(0.dp).liquidGlass(RoundedCornerShape(20.dp))) }
        }
        rule.waitForIdle(); windowBitmap()
        assertThat(frames).isEmpty()
    }

    @Test fun glassReadsTheMotionWhileDrawing() {
        var reads = 0
        rule.setContent {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop(), LocalGlassMotion provides { reads++ }) {
                Box(Modifier.size(80.dp).liquidGlass(RoundedCornerShape(20.dp)))
            }
        }
        rule.waitForIdle(); reads = 0; windowBitmap()
        assertThat(reads).isAtLeast(1)
    }
}
