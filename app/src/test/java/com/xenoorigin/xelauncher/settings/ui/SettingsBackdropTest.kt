package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeColors
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.design.contrastRatio
import com.xenoorigin.xelauncher.design.settingsGlassTint
import com.xenoorigin.xelauncher.design.xeScheme
import com.xenoorigin.xelauncher.di.AppGraph
import com.xenoorigin.xelauncher.xeGraph
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class SettingsBackdropTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    // The app's own graph (made by XeApplication): a second one would open the same settings file twice.
    private val graph: AppGraph by lazy { ApplicationProvider.getApplicationContext<android.app.Application>().xeGraph }

    private fun host(dark: Boolean) {
        rule.setContent {
            XeTheme(dark = dark) {
                SettingsHost(graph, "root", onClose = {}, backdrop = { Box(Modifier.fillMaxSize().testTag("fake_wall")) })
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("settings_backdrop"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    // (the live preview on the main page shows the wallpaper too)
    private val wallBehindSettings = androidx.compose.ui.test.hasTestTag("fake_wall") and androidx.compose.ui.test.hasParent(androidx.compose.ui.test.hasTestTag("settings_backdrop"))

    @Test fun lightTheme_drawsTheWallpaperNotPaper() {
        host(dark = false)
        rule.onNode(wallBehindSettings, useUnmergedTree = true).assertExists()
    }

    @Test fun darkTheme_drawsTheWallpaper() {
        host(dark = true)
        rule.onNode(wallBehindSettings, useUnmergedTree = true).assertExists()
    }

    // The Dusk Sea's extremes, as SeaPainter paints them (DUSK palette): its brightest cloud and its deepest water.
    private val duskBrightest = Color(240, 224, 196)
    private val duskDarkest = Color(0xFF2A2F3C)

    private fun over(top: Color, bottom: Color): Color {
        val a = top.alpha
        return Color(top.red * a + bottom.red * (1 - a), top.green * a + bottom.green * (1 - a), top.blue * a + bottom.blue * (1 - a))
    }

    @Test fun contrastRatioOfBlackOnWhiteIs21() {
        assertThat(contrastRatio(Color.Black, Color.White)).isWithin(.01).of(21.0)
        assertThat(contrastRatio(Color.White, Color.White)).isWithin(.01).of(1.0)
    }

    /** Dark text on the light glass stays readable even where the glass floats over the darkest water. */
    @Test fun lightGlassTextIsReadableOverDusk() {
        val text = xeScheme(false, XeColors.Sea).text
        listOf(duskBrightest, duskDarkest).forEach { wall ->
            assertThat(contrastRatio(text, over(settingsGlassTint(dark = false), wall))).isAtLeast(4.5)
        }
    }

    /** White text on the dark glass stays readable even over the brightest cloud of the dusk sky. */
    @Test fun darkGlassTextIsReadableOverDusk() {
        val text = xeScheme(true, XeColors.Sea).text
        listOf(duskBrightest, duskDarkest).forEach { wall ->
            assertThat(contrastRatio(text, over(settingsGlassTint(dark = true), wall))).isAtLeast(4.5)
        }
    }

    /** The page title and search sit on the bare wallpaper: the shade over the top of Settings keeps them readable. */
    @Test fun titleOverTheTopShadeIsReadable() {
        listOf(true, false).forEach { dark ->
            val text = xeScheme(dark, XeColors.Sea).text
            listOf(duskBrightest, duskDarkest).forEach { wall ->
                assertThat(contrastRatio(text, over(com.xenoorigin.xelauncher.design.settingsTopShade(dark), wall))).isAtLeast(4.5)
            }
        }
    }

    /** The mirror shows what was recorded elsewhere (Home's wallpaper), without drawing it a second time. */
    @Test fun mirrorShowsTheRecordedLayer() {
        rule.setContent {
            val layer = rememberGraphicsLayer()
            androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                Box(Modifier.size(40.dp).drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }.background(Color.Red))
                WallpaperMirror(layer, Modifier.size(40.dp).testTag("mirror"))
            }
        }
        rule.waitForIdle()
        val r = rule.onNodeWithTag("mirror").fetchSemanticsNode().boundsInWindow
        val v = rule.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        val px = bmp.getPixel(r.center.x.toInt(), r.center.y.toInt())
        assertThat(px).isEqualTo(android.graphics.Color.RED)
    }
}
