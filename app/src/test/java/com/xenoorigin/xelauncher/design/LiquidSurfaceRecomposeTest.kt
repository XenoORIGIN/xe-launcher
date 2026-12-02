package com.xenoorigin.xelauncher.design

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Home's dock and folders sit on LiquidSurface while the sea hands glass a new picture every frame. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LiquidSurfaceRecomposeTest {
    @get:Rule val rule = createComposeRule()

    @After fun clear() { liquidSurfaceSpy = null }

    @Test fun doesNotRecomposeForEveryLiveSeaFrame() {
        val gb = GlassBackdrop({ ImageBitmap(8, 8) }, { Offset.Zero }, { Size(1f, 1f) })
        var n = 0
        liquidSurfaceSpy = { n++ }
        rule.setContent { CompositionLocalProvider(LocalGlassBackdrop provides gb) { XeTheme { LiquidSurface(RoundedCornerShape(10.dp), Modifier.size(50.dp)) {} } } }
        rule.waitForIdle()
        val before = n
        repeat(5) { rule.runOnUiThread { gb.live = ImageBitmap(8, 8) }; rule.waitForIdle() }
        assertThat(n).isEqualTo(before)
    }

    @Test fun stillSwitchesToClearGlassWhenTheCopyArrives() {
        val holder = androidx.compose.runtime.mutableStateOf<ImageBitmap?>(null)
        val gb = GlassBackdrop({ holder.value }, { Offset.Zero }, { Size(1f, 1f) })
        var n = 0
        liquidSurfaceSpy = { n++ }
        rule.setContent { CompositionLocalProvider(LocalGlassBackdrop provides gb) { XeTheme { LiquidSurface(RoundedCornerShape(10.dp), Modifier.size(50.dp)) {} } } }
        rule.waitForIdle()
        val before = n
        rule.runOnUiThread { holder.value = ImageBitmap(8, 8) }
        rule.waitForIdle()
        // the copy appearing changes which glass is drawn, so it does recompose (once)
        assertThat(n).isEqualTo(before + 1)
    }
}
