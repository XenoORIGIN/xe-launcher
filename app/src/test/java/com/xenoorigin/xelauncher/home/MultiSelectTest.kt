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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.R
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

/** Select many apps on Home (edit mode ticks, a stack dragged together, a second finger adding to it). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class MultiSelectTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val look = HomeLook(4, 6, 4, 60, true, IconShape.SQUIRCLE, { IconStyle.GLASS_DARK })

    private var edit by mutableStateOf(true)
    private var sel: HomeSelection? = null
    private var locked = false
    private val singles = mutableListOf<DropRequest>()
    private val many = mutableListOf<Pair<List<Long>, DropRequest>>()

    private val a = AppCell(1, 0, 0, sampleEntry(0))
    private val b = AppCell(2, 1, 0, sampleEntry(1))
    private val c = AppCell(3, 2, 0, sampleEntry(2))
    private val widget = WidgetCell(9, 0, 3, 2, 1, 0, null)

    private fun show(vararg cells: HomeCell) {
        val layout = HomeLayout(listOf(cells.toList()), emptyList())
        val repo = sampleRepo()
        rule.setContent {
            XeTheme {
                CompositionLocalProvider(LocalIconRepository provides repo) {
                    val selection = rememberHomeSelection(edit).also { sel = it }
                    HomeScreen(
                        layout, look, rememberPagerState { 1 }, edit,
                        HomeCallbacks(
                            onLaunch = { _, _ -> }, onItemMenu = { _, _, _ -> }, onFolderOpen = { _, _ -> },
                            onEmptyLongPress = {}, onEmptyTap = {}, onDoubleTap = {},
                            onDrop = { singles += it }, onDragStart = {},
                            canMove = { !locked },
                            selected = selection.ids, onToggleSelect = selection::toggle,
                            onDropMany = { ids, r -> many += ids to r },
                        ),
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun centerOf(cell: AppCell) = rule.onAllNodesWithText(cell.app.label).onFirst().fetchSemanticsNode().boundsInRoot.center
    private fun tap(cell: AppCell) {
        rule.onAllNodesWithText(cell.app.label).onFirst().performTouchInput { down(center); advanceEventTime(60); up() }
        rule.waitForIdle()
    }
    private fun dragDown(cell: AppCell, dy: Float = 600f) {
        rule.onAllNodesWithText(cell.app.label).onFirst().performTouchInput {
            down(center); advanceEventTime(30)
            moveBy(Offset(10f, 30f)); advanceEventTime(30)
            repeat(8) { moveBy(Offset(0f, dy / 8)); advanceEventTime(30) }
            up()
        }
        rule.waitForIdle()
    }

    /** One touch step, then a frame: a selection made by one finger must be visible to the next event, as on a phone. */
    private fun step(block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) {
        rule.onRoot().performTouchInput(block); rule.waitForIdle()
    }

    @Test fun editMode_tapTicksAndUnticks() {
        show(a, b)
        tap(a); assertThat(sel!!.ids).containsExactly(1L)
        tap(b); assertThat(sel!!.ids).containsExactly(1L, 2L)
        tap(a); assertThat(sel!!.ids).containsExactly(2L)
    }

    @Test fun dragTicked_carriesAll_dropsInOrder() {
        show(a, b, c)
        tap(a); tap(c)
        dragDown(c)
        assertThat(singles).isEmpty()
        val (ids, req) = many.single()
        assertThat(ids).containsExactly(3L, 1L).inOrder()   // the grabbed one first, then the rest in reading order
        assertThat(req).isInstanceOf(DropRequest.Move::class.java)
    }

    @Test fun secondFingerTap_addsToStack() {
        show(a, b, c)
        val pa = centerOf(a); val pb = centerOf(b)
        step { down(0, pa); advanceEventTime(30); moveTo(0, pa + Offset(10f, 40f)); advanceEventTime(30); moveTo(0, pa + Offset(10f, 200f)); advanceEventTime(30) }
        step { down(1, pb); advanceEventTime(40); up(1); advanceEventTime(30) }
        step { moveTo(0, pa + Offset(10f, 500f)); advanceEventTime(30); up(0) }
        assertThat(many.single().first).containsExactly(1L, 2L).inOrder()
    }

    @Test fun secondFingerOnWidgetOrStacked_ignored() {
        show(a, b, widget)
        val pa = centerOf(a); val pb = centerOf(b)
        val pw = rule.onRoot().fetchSemanticsNode().boundsInRoot.let { Offset(it.width * .2f, it.height * .35f) }
        step { down(0, pa); advanceEventTime(30); moveTo(0, pa + Offset(10f, 40f)); advanceEventTime(30); moveTo(0, pa + Offset(10f, 200f)); advanceEventTime(30) }
        step { down(1, pb); advanceEventTime(40); up(1); advanceEventTime(30) }     // adds b
        step { down(1, pb); advanceEventTime(40); up(1); advanceEventTime(30) }     // b again: ignored
        step { down(1, pa); advanceEventTime(40); up(1); advanceEventTime(30) }     // the dragged one itself: ignored
        step { down(1, pw); advanceEventTime(40); up(1); advanceEventTime(30) }     // a widget: ignored
        step { moveTo(0, pa + Offset(10f, 500f)); advanceEventTime(30); up(0) }
        assertThat(many.single().first).containsExactly(1L, 2L).inOrder()
    }

    @Test fun leavingEditMode_clearsSelection_movesNothing() {
        show(a, b)
        tap(a); tap(b)
        assertThat(sel!!.ids).hasSize(2)
        edit = false
        rule.waitForIdle()
        assertThat(sel!!.ids).isEmpty()
        assertThat(singles).isEmpty(); assertThat(many).isEmpty()
    }

    @Test fun lockedLayout_noSelectionDrag() {
        locked = true
        show(a, b)
        tap(a)
        assertThat(sel!!.ids).isEmpty()
        dragDown(a)
        assertThat(singles).isEmpty(); assertThat(many).isEmpty()
    }

    @Test fun selectionBar_putInFolder_and_remove() {
        var folder = 0; var removed = 0; var cleared = 0; var page = -1
        rule.setContent {
            XeTheme { SelectionBar(count = 2, pages = 3, onMoveToPage = { page = it }, onPutInFolder = { folder++ }, onRemove = { removed++ }, onClear = { cleared++ }) }
        }
        rule.onNodeWithText(ctx.getString(R.string.sel_count, 2)).assertExists()
        rule.onNodeWithText(ctx.getString(R.string.sel_put_in_folder)).performClick()
        rule.onNodeWithText(ctx.getString(R.string.sel_remove)).performClick()
        rule.onNodeWithText(ctx.getString(R.string.sel_clear)).performClick()
        rule.onNodeWithText(ctx.getString(R.string.sel_move_to_page)).performClick()
        rule.onNodeWithText("2").performClick()
        assertThat(listOf(folder, removed, cleared, page)).isEqualTo(listOf(1, 1, 1, 1))
    }
}
