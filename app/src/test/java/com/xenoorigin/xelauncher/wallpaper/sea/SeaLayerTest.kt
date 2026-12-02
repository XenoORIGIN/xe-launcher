package com.xenoorigin.xelauncher.wallpaper.sea

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.AsciiColor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SeaLayerTest {
    @get:Rule val rule = createComposeRule()

    @Test fun loopOnlyWhenAllowed() {
        assertThat(seaLoopRuns(moving = true, visible = true, powerSave = false)).isTrue()
        assertThat(seaLoopRuns(moving = false, visible = true, powerSave = false)).isFalse()
        assertThat(seaLoopRuns(moving = true, visible = false, powerSave = false)).isFalse()
        assertThat(seaLoopRuns(moving = true, visible = true, powerSave = true)).isFalse()
    }

    private fun framesIn2s(moving: Boolean): Int {
        var frames = 0
        rule.setContent {
            SeaLayer(SeaScene.DUSK, { Offset.Zero }, moving, AsciiTint(AsciiColor.SKY, 0), Modifier.size(120.dp, 260.dp), onFrame = { frames++ })
        }
        // let the layers be painted, then watch two seconds
        rule.waitUntil(20_000) { frames > 0 }
        rule.mainClock.autoAdvance = false
        val start = frames
        repeat(120) { rule.mainClock.advanceTimeByFrame() }
        return frames - start
    }

    @Test fun stillWhenMotionOff() = assertThat(framesIn2s(moving = false)).isEqualTo(0)

    @Test fun movesWhenMotionOn() = assertThat(framesIn2s(moving = true)).isAtLeast(10)

    @Test fun movingSeaHandsGlassItsFrames() {
        val frames = mutableListOf<androidx.compose.ui.graphics.ImageBitmap?>()
        rule.setContent {
            SeaLayer(SeaScene.DUSK, { Offset.Zero }, true, AsciiTint(AsciiColor.SKY, 0), Modifier.size(120.dp, 260.dp), onGlassFrame = { frames += it })
        }
        rule.waitUntil(20_000) { frames.count { it != null } >= 3 }
        assertThat(frames.filterNotNull().first().width).isEqualTo(720)
    }

    // B (beta1): a still sea (motion off, battery saver) hands glass one picture of itself, not the old still copy
    @Test fun stillSeaHandsGlassOnePictureOfItself() {
        val frames = mutableListOf<androidx.compose.ui.graphics.ImageBitmap?>()
        rule.setContent {
            SeaLayer(SeaScene.DUSK, { Offset.Zero }, false, AsciiTint(AsciiColor.SKY, 0), Modifier.size(120.dp, 260.dp), onGlassFrame = { frames += it })
        }
        rule.waitUntil(20_000) { frames.lastOrNull() != null }
        rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle()
        assertThat(frames.filterNotNull()).hasSize(1)
        assertThat(frames.last()!!.width).isEqualTo(720)
    }
}
