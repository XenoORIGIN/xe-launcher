package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.home.AppCell
import com.xenoorigin.xelauncher.home.HomeLayout
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.LocalIconRepository
import com.xenoorigin.xelauncher.icons.sampleEntry
import com.xenoorigin.xelauncher.icons.sampleRepo
import com.xenoorigin.xelauncher.settings.XeSettings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class HomePreviewTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val layout = HomeLayout(
        listOf((0..3).map { AppCell(it.toLong(), it, 0, sampleEntry(it)) }),
        listOf(AppCell(10, 0, 0, sampleEntry(2)), AppCell(11, 1, 0, sampleEntry(3))),
    )

    private fun previewPixels(): IntArray {
        val r = rule.onNodeWithTag("home_preview").fetchSemanticsNode().boundsInWindow
        val v = rule.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        val w = r.width.toInt(); val h = r.height.toInt()
        return IntArray(w * h).also { bmp.getPixels(it, 0, w, r.left.toInt(), r.top.toInt(), w, h) }
    }

    @Test fun showsLabelAndIsAQuarterOfTheScreen() {
        rule.setContent { XeTheme { HomePreview(settingsHomeLook(XeSettings()), layout, { Box(Modifier.fillMaxSize().background(Color(0xFF3A5070))) }) } }
        rule.waitForIdle()
        rule.onNodeWithText("Live preview").assertExists()
        val h = rule.onNodeWithTag("home_preview").fetchSemanticsNode().size.height
        val screen = rule.activity.window.decorView.height
        assertThat(h.toFloat() / screen).isWithin(.06f).of(.25f)
    }

    @Test fun preview_followsIconShape_instantly() {
        var shape by mutableStateOf(IconShape.SQUARE)
        val repo = sampleRepo()
        // Render the icons up front: they load off the main thread, and a busy test run can outwait the clock.
        val px = Math.round((XeSettings().iconSizeDp * .78f).toInt() * androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density)
        kotlinx.coroutines.runBlocking { (0..3).forEach { repo.icon(sampleEntry(it).key, com.xenoorigin.xelauncher.icons.IconStyle.GLASS_DARK, px, 1.15f) } }
        rule.setContent {
            CompositionLocalProvider(LocalIconRepository provides repo) {
                XeTheme { HomePreview(settingsHomeLook(XeSettings(iconShape = shape)), layout, { Box(Modifier.fillMaxSize().background(Color(0xFF3A5070))) }) }
            }
        }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        val before = previewPixels()
        rule.mainClock.autoAdvance = false
        // The change lands as the settings flow would deliver it: on the main thread, then one frame.
        rule.runOnUiThread { shape = IconShape.CIRCLE; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame()
        val after = previewPixels()
        val changed = before.indices.count { before[it] != after[it] }
        assertThat(changed).isGreaterThan(200)
    }
}
