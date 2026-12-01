package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.AnimationSpeed
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.xeGraph
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class TileTransformTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val graph by lazy { ApplicationProvider.getApplicationContext<android.app.Application>().xeGraph }

    @After fun clearSpy() { tileTransformSpy = null }

    private val tile = Rect(20f, 300f, 190f, 410f)
    private val full = Rect(0f, 0f, 1170f, 2532f)

    @Test fun boundsAtEnds() {
        assertThat(pageBounds(0f, tile, full)).isEqualTo(tile)
        assertThat(pageBounds(1f, tile, full)).isEqualTo(full)
    }

    @Test fun boundsOvershootPastFull() {
        // a spring may overshoot: the page grows a hair past the screen and settles back
        val b = pageBounds(1.05f, tile, full)
        assertThat(b.left).isLessThan(full.left); assertThat(b.bottom).isGreaterThan(full.bottom)
    }

    @Test fun cornerShrinks() {
        assertThat(pageCorner(0f)).isEqualTo(24f)
        assertThat(pageCorner(1f)).isEqualTo(0f)
        assertThat(pageCorner(1.1f)).isEqualTo(0f)
    }

    private var closed = 0

    private fun host(start: String = "root", speed: AnimationSpeed = AnimationSpeed.NORMAL) {
        rule.setContent { XeTheme(animationSpeed = speed) { SettingsHost(graph, start, onClose = { closed++ }, backdrop = {}) } }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("settings_backdrop"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test fun animationOff_pageChangesInOneFrame() {
        host(speed = AnimationSpeed.OFF)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("tile_icons").performClick()
        rule.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("Icon style", ignoreCase = true).assertIsDisplayed()
    }

    @Test fun openedStraightIntoSubPage_noTile_fadesIn_andBackCloses() {
        val seen = mutableListOf<Float>()
        tileTransformSpy = { _, p -> seen += p }
        host(start = "wallpaper")
        // no tile to grow from: the page fades and scales in from nothing to whole
        assertThat(seen.first()).isLessThan(.5f)
        assertThat(seen.last()).isWithin(.01f).of(1f)
        back(); rule.waitForIdle()
        assertThat(closed).isEqualTo(1)
    }

    @Test fun pageGrowsFromTheTappedTile() {
        val seen = mutableListOf<Rect>()
        host()
        val tileBounds = rule.onNodeWithTag("tile_icons").fetchSemanticsNode().boundsInWindow
        tileTransformSpy = { b, _ -> if (b != null) seen += b }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("tile_icons").performClick()
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        val early = seen.first()
        assertThat(early.width).isLessThan(tileBounds.width * 1.6f)
        assertThat(early.center.x).isWithin(tileBounds.width).of(tileBounds.center.x)
    }

    @Test fun backMidTransition_landsOnMainPage() {
        val seen = mutableListOf<Rect>()
        host()
        val tileBounds = rule.onNodeWithTag("tile_icons").fetchSemanticsNode().boundsInWindow
        tileTransformSpy = { b, _ -> if (b != null) seen += b }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("tile_icons").performClick()
        rule.mainClock.advanceTimeBy(60)
        back()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Icon style").assertDoesNotExist()
        rule.onNodeWithTag("tile_icons").assertIsDisplayed()
        assertThat(closed).isEqualTo(0)
        // it shrank back into the tile it came from
        val last = seen.last()
        assertThat(last.left).isWithin(4f).of(tileBounds.left)
        assertThat(last.bottom).isWithin(4f).of(tileBounds.bottom)
    }
}
