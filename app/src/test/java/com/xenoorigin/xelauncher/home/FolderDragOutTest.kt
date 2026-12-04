package com.xenoorigin.xelauncher.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.data.XeDatabase
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.icons.LocalIconRepository
import com.xenoorigin.xelauncher.icons.sampleEntry
import com.xenoorigin.xelauncher.icons.sampleRepo
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Dragging an app out of an open folder: hold, move, and it follows the finger; letting go drops it on Home. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class FolderDragOutTest {
    @get:Rule val rule = createComposeRule()
    private val look = HomeLook(4, 6, 4, 60, true, IconShape.SQUIRCLE, { IconStyle.GLASS_DARK })
    private val folder = FolderCell(4, 0, 0, 9, "Folder", listOf(sampleEntry(0), sampleEntry(1), sampleEntry(2)))
    private var dragStarts = 0; private var menus = 0; private var dismissed = 0
    private val dragOuts = mutableListOf<Pair<AppEntry, Offset>>()

    private fun show(canDrag: Boolean = true) {
        val repo = sampleRepo()
        rule.setContent {
            XeTheme { CompositionLocalProvider(LocalIconRepository provides repo) {
                FolderPopup(
                    folder, Rect(100f, 100f, 200f, 200f), look, {}, { _, _ -> }, { _, _ -> menus++ }, { dismissed++ },
                    canDrag = canDrag, onDragStart = { dragStarts++ }, onDragOut = { a, p -> dragOuts += a to p },
                )
            } }
        }
        rule.waitForIdle(); Thread.sleep(200); rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
    }

    /** The panel is one merged semantics node, so an icon is found by its place in the row (4 cells, 10dp padding, 22dp above). */
    private fun iconAt(i: Int, panel: Rect): Offset {
        val d = rule.density.density
        val cell = (panel.width - 20 * d) / 4
        return Offset(panel.left + 10 * d + (i + .5f) * cell, panel.top + 22 * d + 28 * d)
    }
    private fun panel() = rule.onAllNodesWithText(sampleEntry(0).label).onFirst().fetchSemanticsNode().boundsInRoot

    private fun holdAndDrag(i: Int, dy: Float, hold: Long = 800) {
        val from = iconAt(i, panel())
        rule.onRoot().performTouchInput {
            down(from); advanceEventTime(hold)
            moveBy(Offset(20f, 20f)); advanceEventTime(50)
            repeat(6) { moveBy(Offset(0f, dy / 6)); advanceEventTime(30) }
            up()
        }
        rule.waitForIdle()
    }

    @Test fun holdAndDragOutOfFolder_closesPopup_andDropsOnHome() {
        show()
        holdAndDrag(0, 500f)
        assertThat(dragStarts).isEqualTo(1)
        val (app, at) = dragOuts.single()
        assertThat(app.label).isEqualTo(sampleEntry(0).label)
        assertThat(at.y).isGreaterThan(500f)
        assertThat(dismissed).isEqualTo(1)
    }

    @Test fun holdWithoutMoving_stillOpensTheMenu() {
        show()
        val at = iconAt(1, panel())
        rule.onRoot().performTouchInput { down(at); advanceEventTime(800); up() }
        rule.waitForIdle()
        assertThat(menus).isEqualTo(1)
        assertThat(dragOuts).isEmpty(); assertThat(dismissed).isEqualTo(0)
    }

    @Test fun lockedLayout_appStaysInTheFolder() {
        show(canDrag = false)
        holdAndDrag(0, 500f)
        assertThat(dragStarts).isEqualTo(0); assertThat(dragOuts).isEmpty()
    }

    // ---- the data side: taking an app out of a folder of two leaves one app, no folder ----
    @Test fun dragOutLastButOne_dissolvesFolder() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, XeDatabase::class.java).allowMainThreadQueries().build()
        val all = (1..3).map { AppEntry(AppKey("p.$it", "p.$it.Main", 0), "A$it", -1, 0, false) }
        val repo = HomeRepository(db, MutableStateFlow(all), MutableStateFlow(XeSettings(homeColumns = 4, homeRows = 2, dockSize = 2)), { "F" }, { emptyList() }, { _, _ -> true })
        all.forEach { repo.addApp(it.key) }
        val fid = db.home().all().first().let { repo.dropOnto(db.home().all()[1].id, it.id) }
        val id = repo.folderMemberId(fid, all[1].key)!!
        repo.moveOutOfFolder(id, 0, 3, 1)
        val l = repo.layout.first()
        assertThat(db.home().folders()).isEmpty()
        assertThat(l.pages[0].filterIsInstance<AppCell>().map { it.app.label }).containsExactly("A1", "A2", "A3")
        db.close()
    }
}
