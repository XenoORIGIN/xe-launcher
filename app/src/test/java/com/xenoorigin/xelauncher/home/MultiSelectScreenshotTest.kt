package com.xenoorigin.xelauncher.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.icons.LocalIconRepository
import com.xenoorigin.xelauncher.icons.sampleEntry
import com.xenoorigin.xelauncher.icons.sampleRepo
import com.xenoorigin.xelauncher.testutil.SHOT_DIR
import com.xenoorigin.xelauncher.testutil.LiquidBackdrop
import com.xenoorigin.xelauncher.testutil.xeWall
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Look of Home with apps ticked, the selection bar, and a stack being carried. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class MultiSelectScreenshotTest {
    @get:Rule val rule = createComposeRule()
    private val look = HomeLook(4, 6, 4, 60, true, IconShape.SQUIRCLE, { IconStyle.GLASS_CLEAR })
    private val cells = listOf(
        AppCell(1, 0, 0, sampleEntry(0)), AppCell(2, 1, 0, sampleEntry(1)), AppCell(3, 2, 0, sampleEntry(2)),
        FolderCell(4, 3, 0, 9, "สื่อสาร", listOf(sampleEntry(0), sampleEntry(1), sampleEntry(2), sampleEntry(3))),
        AppCell(5, 0, 1, sampleEntry(3)),
    )
    private val layout = HomeLayout(listOf(cells), emptyList())

    @Test fun ticksBarAndStack() {
        val repo = sampleRepo()
        rule.setContent {
            XeTheme { CompositionLocalProvider(LocalIconRepository provides repo) { LiquidBackdrop(xeWall("ocean")) {
                val sel = rememberHomeSelection(true)
                Box {
                    HomeScreen(layout, look, rememberPagerState { 1 }, true, HomeCallbacks(
                        { _, _ -> }, { _, _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {},
                        selected = sel.ids, onToggleSelect = sel::toggle,
                    ))
                    if (sel.ids.isNotEmpty()) SelectionBar(sel.ids.size, 1, {}, {}, {}, sel::clear, Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp).fillMaxWidth())
                }
            } } }
        }
        fun tap(i: Int) { rule.onAllNodesWithText(cells[i].let { (it as AppCell).app.label }).onFirst().performTouchInput { down(center); advanceEventTime(60); up() }; rule.waitForIdle() }
        rule.waitForIdle()
        tap(0); tap(2); tap(4)
        Thread.sleep(300); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$SHOT_DIR/home_multiselect_ticks.png")
        rule.onAllNodesWithText((cells[2] as AppCell).app.label).onFirst().performTouchInput {
            down(center); advanceEventTime(30); moveBy(Offset(10f, 40f)); advanceEventTime(30)
            repeat(6) { moveBy(Offset(0f, 60f)); advanceEventTime(30) }
        }
        rule.waitForIdle(); Thread.sleep(300); rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$SHOT_DIR/home_multiselect_stack.png")
        rule.onAllNodesWithText((cells[2] as AppCell).app.label).onFirst().performTouchInput { up() }
    }
}
