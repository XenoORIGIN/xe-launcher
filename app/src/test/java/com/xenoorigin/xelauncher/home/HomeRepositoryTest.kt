package com.xenoorigin.xelauncher.home

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.data.XeDatabase
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private fun e(n: String) = AppEntry(AppKey("p.$n", "p.$n.Main", 0), n, -1, 0, false)

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeRepositoryTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, XeDatabase::class.java).allowMainThreadQueries().build()
    private val all = (1..30).map { e("A$it") }
    private val apps = MutableStateFlow(all)
    private val settings = MutableStateFlow(XeSettings(homeColumns = 4, homeRows = 2, dockSize = 2))
    /** Installed packages, each in its profile (user serial). */
    private val installed = mutableSetOf<Pair<String, Long>>().apply { all.forEach { add(it.key.packageName to it.key.userSerial) } }
    private val repo = HomeRepository(
        db, apps, settings,
        folderNameFor = { "Folder of ${it.label}" },
        defaults = { listOf(all[0].key, all[1].key) },
        isInstalled = { pkg, serial -> (pkg to serial) in installed },
    )

    @After fun close() = db.close()
    private suspend fun layout() = repo.layout.first()
    private suspend fun idOf(label: String) = db.home().all().first { it.appKey == all.first { a -> a.label == label }.key.encode() }.id

    @Test fun addApp_fillsPageThenOpensNext() = runBlocking<Unit> {
        repeat(9) { repo.addApp(all[it].key) }
        val l = layout()
        assertThat(l.pages).hasSize(2)
        assertThat(l.pages[0]).hasSize(8)
        assertThat(l.pages[1].single().x to l.pages[1].single().y).isEqualTo(0 to 0)
    }

    /**
     * Apps that let you pick another icon (or rename their start screen) switch which of their activities is the
     * launcher one. The app was then hidden from Home and the dock, though it is still installed; it now stays,
     * as the same app's new entry.
     */
    @Test fun appWhoseLauncherActivityChanged_staysOnHome() = runBlocking<Unit> {
        repo.addApp(all[0].key)
        repo.moveToDock(idOf("A1"), 0)
        repo.addApp(all[1].key)
        val renamed = all[0].copy(key = AppKey(all[0].key.packageName, "p.A1.IconAlias", 0))
        val moved = all[1].copy(key = AppKey(all[1].key.packageName, "p.A2.Launcher2", 0))
        apps.value = listOf(renamed, moved) + all.drop(2)
        val l = layout()
        assertThat(l.dock.map { (it as AppCell).app }).containsExactly(renamed)
        assertThat(l.pages[0].map { (it as AppCell).app }).containsExactly(moved)
    }

    /** A clone (another profile) of the same package is a different app: it never stands in for the original. */
    @Test fun missingApp_isNotReplacedByItsCloneInAnotherProfile() = runBlocking<Unit> {
        repo.addApp(all[0].key)
        val clone = all[0].copy(key = AppKey(all[0].key.packageName, "p.A1.Other", 95), isClone = true)
        apps.value = listOf(clone) + all.drop(1)
        assertThat(layout().pages[0]).isEmpty()
    }

    @Test fun addApp_alreadyOnHome_returnsFalse() = runBlocking<Unit> {
        assertThat(repo.addApp(all[0].key)).isTrue()
        assertThat(repo.addApp(all[0].key)).isFalse()
    }

    @Test fun move_ontoOccupiedCell_swaps() = runBlocking<Unit> {
        repo.addApp(all[0].key); repo.addApp(all[1].key) // (0,0) and (1,0)
        repo.move(idOf("A1"), 0, 1, 0)
        val cells: Map<String, Pair<Int, Int>> = layout().pages[0].associate { (it as AppCell).app.label to (it.x to it.y) }
        assertThat(cells["A1"]).isEqualTo(1 to 0)
        assertThat(cells["A2"]).isEqualTo(0 to 0)
    }

    @Test fun moveToDock_respectsDockSize() = runBlocking<Unit> {
        (0..2).forEach { repo.addApp(all[it].key) }
        assertThat(repo.moveToDock(idOf("A1"), 0)).isTrue()
        assertThat(repo.moveToDock(idOf("A2"), 1)).isTrue()
        assertThat(repo.moveToDock(idOf("A3"), 2)).isFalse()
        assertThat(layout().dock.map { (it as AppCell).app.label }).containsExactly("A1", "A2").inOrder()
    }

    @Test fun dropAppOnApp_createsNamedFolderAtTarget() = runBlocking<Unit> {
        repo.addApp(all[0].key); repo.addApp(all[1].key)
        repo.dropOnto(idOf("A1"), idOf("A2"))
        val cell = layout().pages[0].single() as FolderCell
        assertThat(cell.name).isEqualTo("Folder of A2")
        assertThat(cell.apps.map { it.label }).containsExactly("A2", "A1").inOrder()
        assertThat(cell.x to cell.y).isEqualTo(1 to 0)
    }

    @Test fun dropAppOnFolder_addsToFolder() = runBlocking<Unit> {
        (0..2).forEach { repo.addApp(all[it].key) }
        repo.dropOnto(idOf("A1"), idOf("A2"))
        val folderItem = db.home().all().first { it.type == "FOLDER" }.id
        repo.dropOnto(idOf("A3"), folderItem)
        assertThat((layout().pages[0].single() as FolderCell).apps.map { it.label }).containsExactly("A2", "A1", "A3").inOrder()
    }

    @Test fun folderLeftWithOneApp_dissolves() = runBlocking<Unit> {
        repo.addApp(all[0].key); repo.addApp(all[1].key)
        repo.dropOnto(idOf("A1"), idOf("A2"))
        repo.remove(idOf("A1"))
        val cell = layout().pages[0].single() as AppCell
        assertThat(cell.app.label).isEqualTo("A2")
        assertThat(cell.x to cell.y).isEqualTo(1 to 0)
        assertThat(db.home().folders()).isEmpty()
    }

    @Test fun seedDefault_twice_noDuplicates() = runBlocking<Unit> {
        repo.seedDefaultIfEmpty(); repo.seedDefaultIfEmpty()
        assertThat(layout().dock.map { (it as AppCell).app.label }).containsExactly("A1", "A2").inOrder()
        assertThat(db.home().all()).hasSize(2)
    }

    @Test fun appsNotLoadedYet_hidesButNeverDeletes() = runBlocking<Unit> {
        repo.addApp(all[0].key)
        apps.value = emptyList()
        assertThat(layout().pages.flatten()).isEmpty()
        assertThat(db.home().all()).hasSize(1)
        apps.value = all
        assertThat(layout().pages.flatten()).hasSize(1)
    }

    @Test fun prune_removesOnlyUninstalledPackages() = runBlocking<Unit> {
        repo.addApp(all[0].key); repo.addApp(all[1].key)
        installed.remove(all[0].key.packageName to 0L)
        repo.pruneUninstalled()
        assertThat(layout().pages.flatten().map { (it as AppCell).app.label }).containsExactly("A2")
    }

    /**
     * An app installed only in the work profile (or only in the clone/Dual Messenger one) was deleted from Home
     * at the next package change anywhere: the clean-up asked about the main profile only.
     */
    @Test fun prune_keepsAWorkProfileApp_andAsksAboutItsOwnProfile() = runBlocking<Unit> {
        val work = AppEntry(AppKey("com.work.mail", "com.work.mail.Main", 10), "Work mail", -1, 0, false)
        apps.value = all + work
        installed += work.key.packageName to 10L
        repo.addApp(work.key); repo.addApp(all[1].key)
        repo.pruneUninstalled()
        assertThat(layout().pages.flatten().map { (it as AppCell).app.label }).containsExactly("Work mail", "A2")
        // removed from the work profile: now it goes
        installed -= work.key.packageName to 10L
        repo.pruneUninstalled()
        assertThat(layout().pages.flatten().map { (it as AppCell).app.label }).containsExactly("A2")
    }

    @Test fun removeEmptyPages_renumbers() = runBlocking<Unit> {
        repeat(9) { repo.addApp(all[it].key) } // page 0 full, A9 on page 1
        repo.addPage() // page 2 empty
        (0..7).forEach { repo.remove(idOf("A${it + 1}")) } // empty page 0
        repo.removeEmptyPages()
        val l = layout()
        assertThat(l.pages).hasSize(1)
        assertThat((l.pages[0].single() as AppCell).app.label).isEqualTo("A9")
    }

    // ---- widgets ----

    @Test fun addWidget_takesAFreeAreaAroundApps() = runBlocking<Unit> {
        repo.addApp(all[0].key) // (0,0)
        val id = repo.addWidget(page = 0, spanX = 2, spanY = 2, widgetId = 7, kind = null)
        val w = layout().pages[0].filterIsInstance<WidgetCell>().single()
        assertThat(w.id).isEqualTo(id)
        assertThat(w.x to w.y).isEqualTo(1 to 0)
        assertThat(w.spanX to w.spanY).isEqualTo(2 to 2)
    }

    @Test fun addWidget_tooBigForPage_goesToNewPage() = runBlocking<Unit> {
        repeat(3) { repo.addApp(all[it].key) } // (0,0)(1,0)(2,0)
        repo.addWidget(page = 0, spanX = 4, spanY = 2, widgetId = 1, kind = null)
        val l = layout()
        assertThat(l.pages).hasSize(2)
        assertThat(l.pages[1].filterIsInstance<WidgetCell>().single().x).isEqualTo(0)
    }

    @Test fun addApp_skipsCellsCoveredByWidget() = runBlocking<Unit> {
        repo.addWidget(page = 0, spanX = 2, spanY = 2, widgetId = 1, kind = null) // covers (0..1, 0..1)
        repo.addApp(all[0].key)
        val app = layout().pages[0].filterIsInstance<AppCell>().single()
        assertThat(app.x to app.y).isEqualTo(2 to 0)
    }

    @Test fun moveApp_ontoWidget_isRefused() = runBlocking<Unit> {
        repo.addWidget(page = 0, spanX = 2, spanY = 2, widgetId = 1, kind = null)
        repo.addApp(all[0].key)
        repo.move(idOf("A1"), 0, 1, 1)
        val app = layout().pages[0].filterIsInstance<AppCell>().single()
        assertThat(app.x to app.y).isEqualTo(2 to 0)
    }

    @Test fun resizeWidget_growsOnlyIntoFreeSpace() = runBlocking<Unit> {
        val id = repo.addWidget(page = 0, spanX = 1, spanY = 1, widgetId = 1, kind = "xe_clock")
        repo.addApp(all[0].key) // (1,0)
        assertThat(repo.resizeWidget(id, 2, 1)).isFalse()
        assertThat(repo.resizeWidget(id, 1, 2)).isTrue()
        assertThat(layout().pages[0].filterIsInstance<WidgetCell>().single().spanY).isEqualTo(2)
    }

    @Test fun removeWidget_returnsItsHostId() = runBlocking<Unit> {
        val id = repo.addWidget(page = 0, spanX = 2, spanY = 1, widgetId = 42, kind = null)
        assertThat(repo.removeWidget(id)).isEqualTo(42)
        assertThat(layout().pages[0]).isEmpty()
    }

    @Test fun placeWidget_movesAndResizesInOneStep() = runBlocking<Unit> {
        val id = repo.addWidget(page = 0, spanX = 2, spanY = 1, widgetId = 1, kind = "xe_clock")
        assertThat(repo.placeWidget(id, 1, 0, 3, 2)).isTrue()
        val w = layout().pages[0].filterIsInstance<WidgetCell>().single()
        assertThat(listOf(w.x, w.y, w.spanX, w.spanY)).containsExactly(1, 0, 3, 2).inOrder()
    }

    @Test fun placeWidget_failureKeepsOriginal() = runBlocking<Unit> {
        val id = repo.addWidget(page = 0, spanX = 2, spanY = 1, widgetId = 1, kind = "xe_clock") // (0,0)
        repo.addApp(all[0].key) // (2,0)
        assertThat(repo.placeWidget(id, 1, 0, 2, 1)).isFalse() // would cover the app
        assertThat(repo.placeWidget(id, 3, 0, 2, 1)).isFalse() // past the edge
        val w = layout().pages[0].filterIsInstance<WidgetCell>().single()
        assertThat(listOf(w.x, w.y, w.spanX, w.spanY)).containsExactly(0, 0, 2, 1).inOrder()
    }

    // ---- Bug sweep (Dec 2026) ----

    /** Every app and widget on Home sits inside the grid the settings name now. */
    private suspend fun allInsideGrid(cols: Int, rows: Int): Boolean = layout().pages.flatten().all { c ->
        val (w, h) = (c as? WidgetCell)?.let { it.spanX to it.spanY } ?: (1 to 1)
        c.x >= 0 && c.y >= 0 && c.x + w <= cols && c.y + h <= rows
    }

    @Test fun fewerColumns_appsPastTheEdgeMoveInsideAndNoneAreLost() = runBlocking<Unit> {
        repeat(8) { repo.addApp(all[it].key) } // fills 4x2
        settings.value = settings.value.copy(homeColumns = 3)
        repo.fitToGrid()
        assertThat(allInsideGrid(3, 2)).isTrue()
        assertThat(layout().pages.flatten().map { (it as AppCell).app.label }).containsExactlyElementsIn((1..8).map { "A$it" })
    }

    @Test fun fewerRows_appsBelowMoveUpOrOnward() = runBlocking<Unit> {
        settings.value = settings.value.copy(homeRows = 3)
        repeat(12) { repo.addApp(all[it].key) } // fills 4x3
        settings.value = settings.value.copy(homeRows = 2)
        repo.fitToGrid()
        assertThat(allInsideGrid(4, 2)).isTrue()
        assertThat(layout().pages.flatten()).hasSize(12)
    }

    @Test fun aWidgetWiderThanTheNewGridShrinksToFit() = runBlocking<Unit> {
        repo.addWidget(page = 0, spanX = 4, spanY = 1, widgetId = 0, kind = "clock")
        settings.value = settings.value.copy(homeColumns = 3)
        repo.fitToGrid()
        val w = layout().pages.flatten().filterIsInstance<WidgetCell>().single()
        assertThat(w.spanX).isEqualTo(3)
        assertThat(allInsideGrid(3, 2)).isTrue()
    }

    @Test fun smallerDock_appsThatNoLongerFitMoveToAPage() = runBlocking<Unit> {
        repo.addApp(all[0].key); repo.addApp(all[1].key)
        repo.moveToDock(idOf("A1"), 0); repo.moveToDock(idOf("A2"), 1)
        settings.value = settings.value.copy(dockSize = 1)
        repo.fitToGrid()
        val l = layout()
        assertThat(l.dock.map { (it as AppCell).app.label }).containsExactly("A1")
        assertThat(l.pages.flatten().map { (it as AppCell).app.label }).containsExactly("A2")
    }

    @Test fun anEmptiedHomeIsNotFilledAgainWithDefaults() = runBlocking<Unit> {
        val seeded = MutableStateFlow(XeSettings(homeColumns = 4, homeRows = 2, dockSize = 2))
        val r = HomeRepository(db, apps, seeded, { "" }, { listOf(all[0].key, all[1].key) }, { _, _ -> true },
            onSeeded = { seeded.value = seeded.value.copy(homeSeeded = true) })
        r.seedDefaultIfEmpty()
        assertThat(r.layout.first().dock).hasSize(2)
        db.home().all().forEach { r.remove(it.id) }
        r.seedDefaultIfEmpty() // e.g. an app was installed later
        assertThat(r.layout.first().dock).isEmpty()
    }

    // ---- batch moves (Home multi-select) ----
    private suspend fun cells(page: Int = 0) = layout().pages[page].map { c ->
        when (c) { is AppCell -> c.app.label to (c.x to c.y); is FolderCell -> "folder:" + c.apps.joinToString(",") { it.label } to (c.x to c.y); else -> "?" to (c.x to c.y) }
    }.toMap()
    private suspend fun folderHolderId() = db.home().all().first { it.type == "FOLDER" }.id

    @Test fun moveMany_keepsOrder_fromTheDropCell() = runBlocking<Unit> {
        repeat(3) { repo.addApp(all[it].key) }
        repo.moveMany(listOf(idOf("A3"), idOf("A1"), idOf("A2")), 0, 1, 1)
        assertThat(cells()).containsExactly("A3", 1 to 1, "A1", 2 to 1, "A2", 3 to 1)
    }

    @Test fun moveMany_overflowGoesToNextPages_noneLost() = runBlocking<Unit> {
        repeat(8) { repo.addApp(all[it].key) }          // page 0 is full
        repo.addApp(all[8].key, 1); repo.moveToDock(idOf("A9"), 0)
        repo.addApp(all[9].key, 1); repo.moveToDock(idOf("A10"), 1)
        repo.moveMany(listOf(idOf("A9"), idOf("A10")), 0, 3, 1)   // no free cell from (3,1) on page 0
        val l = layout()
        assertThat(l.pages).hasSize(2)
        assertThat(cells(1)).containsExactly("A9", 0 to 0, "A10", 1 to 0)
        assertThat(l.dock).isEmpty()
        assertThat(l.pages[0]).hasSize(8)
    }

    @Test fun moveMany_fromDockAndFolder_leavesThem() = runBlocking<Unit> {
        repeat(4) { repo.addApp(all[it].key) }          // A1..A4 at (0,0),(1,0),(2,0),(3,0)
        val f = repo.dropOnto(idOf("A3"), idOf("A2"))   // folder {A2,A3} at (1,0)
        repo.dropOnto(idOf("A4"), folderHolderId())      // folder {A2,A3,A4}
        repo.moveToDock(idOf("A1"), 0)
        repo.moveMany(listOf(idOf("A1"), idOf("A3"), idOf("A4")), 0, 0, 1)
        assertThat(layout().dock).isEmpty()
        assertThat(cells()).containsExactly("A2", 1 to 0, "A1", 0 to 1, "A3", 1 to 1, "A4", 2 to 1) // folder of one became A2
        assertThat(db.home().folders().map { it.id }).doesNotContain(f)
    }

    @Test fun putInFolder_ontoApp_makesFolder() = runBlocking<Unit> {
        repeat(3) { repo.addApp(all[it].key) }
        val fid = repo.putInFolder(listOf(idOf("A2"), idOf("A3")), idOf("A1"))
        assertThat(fid).isGreaterThan(0)
        assertThat(cells()).containsExactly("folder:A1,A2,A3", 0 to 0)
        assertThat(db.home().folders().single().name).isEqualTo("Folder of A1")
    }

    @Test fun putInFolder_ontoFolder_appends() = runBlocking<Unit> {
        repeat(4) { repo.addApp(all[it].key) }
        val fid = repo.dropOnto(idOf("A2"), idOf("A1"))
        val again = repo.putInFolder(listOf(idOf("A3"), idOf("A4")), folderHolderId())
        assertThat(again).isEqualTo(fid)
        assertThat(cells()).containsExactly("folder:A1,A2,A3,A4", 0 to 0)
    }

    @Test fun moveOutOfFolder_dissolvesFolderOfOne() = runBlocking<Unit> {
        repeat(2) { repo.addApp(all[it].key) }
        repo.dropOnto(idOf("A2"), idOf("A1"))
        repo.moveOutOfFolder(idOf("A2"), 0, 2, 1)
        assertThat(cells()).containsExactly("A1", 0 to 0, "A2", 2 to 1)
        assertThat(db.home().folders()).isEmpty()
    }

    @Test fun removeMany() = runBlocking<Unit> {
        repeat(5) { repo.addApp(all[it].key) }          // A1..A5 at (0,0)..(0,1)
        repo.dropOnto(idOf("A5"), idOf("A4"))            // folder {A4,A5} at (3,0)
        repo.removeMany(listOf(idOf("A1"), idOf("A4")))
        assertThat(cells().keys).containsExactly("A2", "A3", "A5")
        assertThat(db.home().folders()).isEmpty()
    }
}
