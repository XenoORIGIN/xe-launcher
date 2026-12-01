package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.design.pressSquishSpy
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "th-w390dp-h844dp-xxhdpi")
class SettingsTileTest {
    @get:Rule val rule = createComposeRule()

    @After fun clearSpy() { pressSquishSpy = null; seaGlassSpy = null }

    /** A group's title sits on its glass (readable over any wallpaper), not on the bare sea above it. */
    @Test fun groupTitle_sitsOnTheGlass() {
        rule.setContent { XeTheme { androidx.compose.foundation.layout.Column { SettingsGroup("Accent") { androidx.compose.material3.Text("row") } } } }
        val glass = rule.onNodeWithTag("settings_group").fetchSemanticsNode().boundsInRoot
        val title = rule.onNodeWithText("ACCENT", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertThat(glass.contains(title.topLeft) && glass.contains(title.bottomRight)).isTrue()
    }

    /** Home's moving sea hands glass a new picture every frame; the glass redraws, but must not recompose for it. */
    @Test fun seaGlass_doesNotRecomposeForEveryLiveSeaFrame() {
        val still = androidx.compose.ui.graphics.ImageBitmap(8, 8)
        val gb = com.xenoorigin.xelauncher.design.GlassBackdrop({ still }, { androidx.compose.ui.geometry.Offset.Zero }, { androidx.compose.ui.geometry.Size(1f, 1f) })
        var n = 0
        seaGlassSpy = { n++ }
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.xenoorigin.xelauncher.design.LocalGlassBackdrop provides gb) {
                XeTheme { SeaGlass(androidx.compose.foundation.shape.RoundedCornerShape(10.dp), Modifier.width(50.dp)) {} }
            }
        }
        rule.waitForIdle()
        val before = n
        repeat(5) { rule.runOnUiThread { gb.live = androidx.compose.ui.graphics.ImageBitmap(8, 8) }; rule.waitForIdle() }
        assertThat(n).isEqualTo(before)
    }

    /** Two tiles side by side, as on the main page (18 dp margins, 12 dp gap). */
    private fun grid(title: String, fontScale: Float = 1f, onClick: (Rect) -> Unit = {}) = rule.setContent {
        XeTheme(fontScale = fontScale) {
            Row(Modifier.width(390.dp).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsTile(title, R.drawable.ti_sparkles, RowColors.Purple, onClick, Modifier.weight(1f).testTag("tile"))
                SettingsTile("ไอคอน", R.drawable.ti_apps, RowColors.Blue, {}, Modifier.weight(1f))
            }
        }
    }

    @Test fun tileClick_reportsItsBounds() {
        var got: Rect? = null
        grid("ไอคอน") { got = it }
        rule.onNodeWithTag("tile").performClick()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val b = got!!
        assertThat(b.isEmpty).isFalse()
        assertThat(b.left).isAtLeast(root.left); assertThat(b.top).isAtLeast(root.top)
        assertThat(b.right).isAtMost(root.right); assertThat(b.bottom).isAtMost(root.bottom)
        assertThat(b.width).isWithin(2f).of(rule.onNodeWithTag("tile").fetchSemanticsNode().size.width.toFloat())
    }

    @Test fun thaiLabel_atFontScale130_fitsTwoColumns() {
        val title = "แอนิเมชันและการเคลื่อนไหว"
        grid(title, fontScale = 1.3f)
        val tile = rule.onNodeWithTag("tile").fetchSemanticsNode().boundsInRoot
        val text = rule.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode()
        assertThat(text.boundsInRoot.left).isAtLeast(tile.left)
        assertThat(text.boundsInRoot.right).isAtMost(tile.right)
        assertThat(text.boundsInRoot.bottom).isAtMost(tile.bottom)
        val layouts = mutableListOf<TextLayoutResult>()
        text.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val l = layouts.single()
        assertThat(l.lineCount).isAtMost(2)
        assertThat(l.didOverflowWidth).isFalse()
    }

    @Test fun pressSquishes() {
        val seen = mutableListOf<Float>()
        pressSquishSpy = { seen += it }
        grid("ไอคอน")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("tile").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        assertThat(seen.last()).isLessThan(1f)
        rule.onNodeWithTag("tile").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1200)
        assertThat(seen.last()).isWithin(.005f).of(1f)
    }
}
