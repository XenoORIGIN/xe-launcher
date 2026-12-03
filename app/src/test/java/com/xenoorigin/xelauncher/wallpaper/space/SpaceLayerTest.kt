package com.xenoorigin.xelauncher.wallpaper.space

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import com.xenoorigin.xelauncher.wallpaper.sea.frameMsFor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.setValue

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SpaceLayerTest {
    @get:Rule val rule = createComposeRule()
    private val tint = AsciiTint(AsciiColor.SKY, 0)
    private val bkk = ZoneId.of("Asia/Bangkok")

    @Test fun frameMs() {
        assertThat(frameMsFor(30)).isEqualTo(33)
        assertThat(frameMsFor(60)).isEqualTo(16)
        assertThat(frameMsFor(45)).isEqualTo(16)
    }

    private fun framesIn1s(moving: Boolean, fps: Int): Int {
        var frames = 0
        rule.setContent {
            SpaceLayer(SpaceScene.EARTH, bkk, { Offset.Zero }, moving, tint, fps, Modifier.size(120.dp, 260.dp), onFrame = { frames++ })
        }
        rule.waitUntil(20_000) { frames > 0 }
        rule.mainClock.autoAdvance = false
        val start = frames
        repeat(60) { rule.mainClock.advanceTimeByFrame() }
        return frames - start
    }

    @Test fun spaceLayer_framesWhileMoving() = assertThat(framesIn1s(moving = true, fps = 60)).isAtLeast(20)

    @Test fun spaceLayer_stopsWhenNotMoving() = assertThat(framesIn1s(moving = false, fps = 60)).isEqualTo(0)

    @Test fun spaceLayer_sixtyFps_drawsAboutTwiceAsOftenAsThirty() {
        var frames = 0
        var fps by androidx.compose.runtime.mutableIntStateOf(60)
        rule.setContent {
            SpaceLayer(SpaceScene.EARTH, bkk, { Offset.Zero }, true, tint, fps, Modifier.size(120.dp, 260.dp), onFrame = { frames++ })
        }
        rule.waitUntil(20_000) { frames > 0 }
        rule.mainClock.autoAdvance = false
        var start = frames
        repeat(60) { rule.mainClock.advanceTimeByFrame() }
        val sixty = frames - start
        fps = 30
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        start = frames
        repeat(60) { rule.mainClock.advanceTimeByFrame() }
        val thirty = frames - start
        assertThat(sixty).isAtLeast(45)
        assertThat(sixty.toDouble() / thirty).isWithin(.5).of(2.0)
    }

    @Test fun nextQuarter() {
        assertThat(msToNextQuarter(Instant.parse("2026-12-01T05:01:00Z"))).isEqualTo(14 * 60_000L)
        assertThat(msToNextQuarter(Instant.parse("2026-12-01T05:15:00Z"))).isEqualTo(15 * 60_000L)
    }

    @Test fun spaceLayer_repaintsWhenTheSkyBucketChanges() {
        var now = Instant.parse("2026-12-01T05:01:00Z")
        var painted = 0
        rule.setContent {
            SpaceLayer(SpaceScene.ORBIT, bkk, { Offset.Zero }, false, tint, 60, Modifier.size(120.dp, 260.dp), onFrame = { painted++ }, now = { now })
        }
        rule.waitUntil(20_000) { painted >= 1 }
        val first = painted
        rule.mainClock.autoAdvance = false
        // same quarter hour: nothing new
        now = now.plus(Duration.ofMinutes(5))
        rule.mainClock.advanceTimeBy(9 * 60_000L)
        rule.waitForIdle()
        assertThat(painted).isEqualTo(first)
        // past the quarter hour: painted again for the new sky
        now = Instant.parse("2026-12-01T05:16:00Z")
        rule.mainClock.advanceTimeBy(6 * 60_000L)
        rule.mainClock.autoAdvance = true
        rule.waitUntil(20_000) { painted > first }
    }

    @Test fun movingSpaceHandsGlassItsFrames() {
        val frames = mutableListOf<androidx.compose.ui.graphics.ImageBitmap?>()
        rule.setContent {
            SpaceLayer(SpaceScene.MOON, bkk, { Offset.Zero }, true, tint, 60, Modifier.size(120.dp, 260.dp), onGlassFrame = { frames += it })
        }
        rule.waitUntil(20_000) { frames.count { it != null } >= 3 }
        assertThat(frames.filterNotNull().first().width).isEqualTo(720)
    }

    // B (beta1): battery saver stops the motion; the glass must still show the scene Home shows, also after a switch
    @Test fun stillSpace_handsGlassTheSceneShown_andFollowsASwitch() {
        val pictures = mutableListOf<androidx.compose.ui.graphics.ImageBitmap>()
        var scene by androidx.compose.runtime.mutableStateOf(SpaceScene.MOON)
        rule.setContent {
            val v = scene
            SpaceLayer(v, bkk, { Offset.Zero }, false, tint, 60, Modifier.size(120.dp, 260.dp), onGlassFrame = { if (it != null) pictures += it })
        }
        rule.waitUntil(20_000) { pictures.size == 1 }
        rule.runOnIdle { scene = SpaceScene.ORBIT }
        // the layer lives in a BoxWithConstraints: it takes the new scene at the next layout, so ask for one
        rule.waitUntil(20_000) { rule.onRoot().fetchSemanticsNode(); rule.mainClock.advanceTimeByFrame(); pictures.size == 2 }
        val m = pictures[0].asAndroidBitmap(); val o = pictures[1].asAndroidBitmap()
        var diff = 0
        for (y in 0 until o.height step 9) for (x in 0 until o.width step 9) if (o.getPixel(x, y) != m.getPixel(x, y)) diff++
        assertThat(diff).isGreaterThan(100)
    }
}
