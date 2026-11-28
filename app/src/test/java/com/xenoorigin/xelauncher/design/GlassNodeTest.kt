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

    @After fun reset() { glassDrawSpy = null; glassInvalidateSpy = null; glassShaderFactory = defaultFactory }

    /** The window as drawn (captureToImage stalls under Robolectric). Drawing also dispatches layout-rect callbacks. */
    private fun windowBitmap(): Bitmap { val v = rule.activity.window.decorView; return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) } }

    /** Where Compose content starts in the window (below any decor). */
    private fun statusTop(): Int { val l = IntArray(2); rule.activity.findViewById<android.view.View>(android.R.id.content).getLocationInWindow(l); return l[1] }

    private val copy: ImageBitmap = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4060A0.toInt()) }.asImageBitmap()
    private fun backdrop(img: ImageBitmap? = copy) = GlassBackdrop({ img }, { Offset.Zero }, { Size(720f, 1280f) })

    @Test fun imageMap_followsOriginAndScale() {
        val m = WallMapping(2f, Offset(-50f, -30f))
        assertThat(glassImageMap(Offset(100f, 200f), 1f, m)).isEqualTo(Offset(75f, 115f) to .5f)
        assertThat(glassImageMap(Offset(100f, 200f), .5f, m).second).isEqualTo(.25f)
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
