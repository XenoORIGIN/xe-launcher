package com.xenoorigin.xelauncher.home

import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.icons.LocalIconRepository
import com.xenoorigin.xelauncher.icons.sampleEntry
import com.xenoorigin.xelauncher.icons.sampleRepo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The owner's report: "after moving one app the menu pops up and I must close it before I can move another".
 * Wired exactly like XeApp: holding shows the menu (outside edit mode), a long press on Home enters edit mode,
 * a tap on Home leaves it, dragging closes the menu and enters edit mode.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class MoveTwoAppsTest {
    @get:Rule val rule = createComposeRule()
    private val look = HomeLook(4, 6, 4, 60, true, IconShape.SQUIRCLE, { IconStyle.GLASS_DARK })

    private var edit by mutableStateOf(false)
    private var menu by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private var menusShown = 0
    private val drops = mutableListOf<DropRequest>()
    private val launched = mutableListOf<String>()

    private var pager: androidx.compose.foundation.pager.PagerState? = null

    private fun show(layout: HomeLayout, lens: LensState? = null) {
        val repo = sampleRepo()
        rule.setContent {
            XeTheme {
                CompositionLocalProvider(LocalIconRepository provides repo, LocalLens provides lens) {
                    androidx.compose.foundation.layout.Box {
                        HomeScreen(
                            layout, look, rememberPagerState { layout.pages.size }.also { pager = it }, edit,
                            HomeCallbacks(
                                onLaunch = { a, _ -> if (!edit) launched += a.label },
                                onItemMenu = { _, _, b -> if (!edit) { menu = b; menusShown++ } },
                                onFolderOpen = { _, _ -> },
                                onEmptyLongPress = { edit = true },
                                onEmptyTap = { if (edit) edit = false },
                                onDoubleTap = {},
                                onDrop = { drops += it },
                                onDragStart = { menu = null; edit = true },
                            ),
                        )
                        menu?.let { b -> IconMenu(b, emptyList(), { null }, {}, listOf(MenuAction(com.xenoorigin.xelauncher.R.drawable.ti_x, "x") {}), { menu = null }) }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun holdAndDrag(label: String, holdMs: Long = 800) {
        rule.onAllNodesWithText(label).onFirst().performTouchInput {
            down(center)
            advanceEventTime(holdMs)
            moveBy(Offset(30f, 10f)); advanceEventTime(50)
            repeat(8) { moveBy(Offset(0f, 70f)); advanceEventTime(30) }
            up()
        }
        rule.waitForIdle()
    }

    @Test fun holdAndDragOneApp_thenAnother_bothMove_andNoMenuIsLeftOpen() {
        show(HomeLayout(listOf(listOf(AppCell(1, 0, 0, sampleEntry(0)), AppCell(2, 1, 0, sampleEntry(1)))), emptyList()))
        holdAndDrag(sampleEntry(0).label)
        assertThat(menu).isNull()
        holdAndDrag(sampleEntry(1).label)
        assertThat(drops).hasSize(2)
        assertThat(menu).isNull()
    }

    @Test fun withTheGlassLensOn_twoAppsMoveOneAfterTheOther() {
        show(
            HomeLayout(listOf(listOf(AppCell(1, 0, 0, sampleEntry(0)), AppCell(2, 1, 0, sampleEntry(1)))), emptyList()),
            lens = LensState({ null }, { Offset.Zero }),
        )
        holdAndDrag(sampleEntry(0).label)
        holdAndDrag(sampleEntry(1).label)
        assertThat(drops).hasSize(2)
        assertThat(menu).isNull()
    }

    @Test fun dockApps_holdAndDrag_oneAfterTheOther() {
        show(HomeLayout(listOf(emptyList()), listOf(AppCell(1, 0, 0, sampleEntry(0)), AppCell(2, 0, 0, sampleEntry(1)))))
        holdAndDragUp(0)
        assertThat(listOf(menusShown, edit, drops.size)).isEqualTo(listOf(1, true, 1))
        holdAndDragUp(1)
        assertThat(drops).hasSize(2)
        assertThat(menu).isNull()
    }

    private fun holdAndDragUp(slot: Int) {
        rule.onNode(androidx.compose.ui.test.hasTestTag("dock")).performTouchInput {
            val at = Offset(width / 4f * (slot + .5f), height / 2f)
            down(at)
            advanceEventTime(800)
            moveBy(Offset(10f, -30f)); advanceEventTime(50)
            repeat(8) { moveBy(Offset(0f, -80f)); advanceEventTime(30) }
            up()
        }
        rule.waitForIdle()
    }

    /**
     * Holding an app at the screen's edge turns the page; two turns away its own page is no longer composed. The
     * drag must still end in a drop, not leave the floating icon and a pager that can't be swiped behind.
     */
    @Test fun draggingAnAppTwoPagesAway_stillDropsIt() {
        show(HomeLayout(listOf(listOf(AppCell(1, 0, 0, sampleEntry(0))), emptyList(), emptyList()), emptyList()))
        val node = rule.onAllNodesWithText(sampleEntry(0).label).onFirst()
        node.performTouchInput { down(center); advanceEventTime(800); moveBy(Offset(30f, 10f)); advanceEventTime(50) }
        rule.waitForIdle()
        val rightEdge = rule.onRoot().fetchSemanticsNode().size.width - 8f
        node.performTouchInput { moveTo(Offset(rightEdge - left, centerY)); advanceEventTime(30) }
        repeat(2) {
            Thread.sleep(700)
            node.performTouchInput { moveBy(Offset(-2f, 0f)); advanceEventTime(30) }
            rule.waitForIdle()
        }
        Thread.sleep(50)
        // into the middle of the new page, then let go
        node.performTouchInput { moveBy(Offset(-200f, 300f)); advanceEventTime(30); moveBy(Offset(-200f, 300f)); advanceEventTime(30); up() }
        rule.waitForIdle()
        assertThat(pager!!.currentPage).isEqualTo(2)
        assertThat(drops).hasSize(1)
        assertThat((drops.single() as DropRequest.Move).page).isEqualTo(2)
    }

    /**
     * Holding an app only to use its menu (a shortcut, App info) must not leave Home in edit mode: there a tap on
     * an app does nothing, so the next app tapped after the menu did not open.
     */
    @Test fun holdingAnAppForItsMenu_thenTappingAnother_opensIt() {
        show(HomeLayout(listOf(listOf(AppCell(1, 0, 0, sampleEntry(0)), AppCell(2, 1, 0, sampleEntry(1)))), emptyList()))
        rule.onAllNodesWithText(sampleEntry(0).label).onFirst().performTouchInput { down(center); advanceEventTime(800); up() }
        rule.waitForIdle()
        assertThat(menu).isNotNull()
        menu = null // a shortcut or an action was picked
        rule.waitForIdle()
        assertThat(edit).isFalse()
        rule.onAllNodesWithText(sampleEntry(1).label).onFirst().performTouchInput { down(center); advanceEventTime(60); up() }
        rule.waitForIdle()
        assertThat(launched).containsExactly(sampleEntry(1).label)
    }

    @Test fun holdingEmptySpace_stillStartsEditMode() {
        show(HomeLayout(listOf(listOf(AppCell(1, 0, 0, sampleEntry(0)))), emptyList()))
        rule.onRoot().performTouchInput { down(Offset(width / 2f, height * .6f)); advanceEventTime(800); up() }
        rule.waitForIdle()
        assertThat(edit).isTrue()
        assertThat(menu).isNull()
    }
}
