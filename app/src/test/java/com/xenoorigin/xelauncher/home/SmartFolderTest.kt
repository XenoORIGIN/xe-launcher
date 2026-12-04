package com.xenoorigin.xelauncher.home

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.categories.CategoryRepository
import com.xenoorigin.xelauncher.data.XeDatabase
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private fun e(n: String) = AppEntry(AppKey("p.$n", "p.$n.Main", 0), n, -1, 0, false)

/** A folder on Home linked to a drawer category shows that category's apps, as they change. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SmartFolderTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, XeDatabase::class.java).allowMainThreadQueries().build()
    private val all = (1..10).map { e("A$it") }
    private val apps = MutableStateFlow(all)
    private val settings = MutableStateFlow(XeSettings(homeColumns = 4, homeRows = 2, dockSize = 2))
    private val categories = CategoryRepository(db, apps, settings) { it.name }
    private val repo = HomeRepository(
        db, apps, settings,
        folderNameFor = { "Folder of ${it.label}" },
        defaults = { emptyList() },
        isInstalled = { _, _ -> true },
        categories = categories.categories,
        moveToCategory = { key, categoryId -> categories.moveApp(key, categoryId) },
    )

    @After fun close() = db.close()

    private fun key(n: String) = all.first { it.label == n }.key
    private suspend fun gamesWith(vararg names: String): Long {
        categories.ensureDefaults()
        val id = categories.add("Games", "gamepad")
        names.forEach { categories.moveApp(key(it), id) }
        return id
    }

    /** The first folder on Home once [ok] holds for it (the categories are worked out on a background thread). */
    private suspend fun folderWhere(ok: (FolderCell) -> Boolean): FolderCell = withTimeout(10_000) {
        repo.layout.first { l -> l.pages.flatten().filterIsInstance<FolderCell>().any(ok) }
            .pages.flatten().filterIsInstance<FolderCell>().first(ok)
    }

    private fun FolderCell.labels() = apps.map { it.label }.toSet()

    @Test fun linkedFolder_showsCategoryAppsLive() = runBlocking<Unit> {
        val games = gamesWith("A1", "A2")
        repo.addCategoryFolder(games, 0)
        assertThat(folderWhere { it.labels() == setOf("A1", "A2") }.categoryId).isEqualTo(games)
        categories.moveApp(key("A3"), games)
        folderWhere { it.labels() == setOf("A1", "A2", "A3") }
        categories.clearOverride(key("A1"))
        folderWhere { it.labels() == setOf("A2", "A3") }
    }

    @Test fun newAppInCategory_appearsInFolder() = runBlocking<Unit> {
        val games = gamesWith("A1", "A2")
        repo.addCategoryFolder(games, 0)
        folderWhere { it.labels() == setOf("A1", "A2") }
        val fresh = e("Fresh")
        apps.value = apps.value + fresh
        categories.moveApp(fresh.key, games)
        folderWhere { it.labels() == setOf("A1", "A2", "Fresh") }
    }

    @Test fun unlink_keepsCurrentApps() = runBlocking<Unit> {
        val games = gamesWith("A1", "A2", "A3")
        repo.addCategoryFolder(games, 0)
        val linked = folderWhere { it.labels().size == 3 }
        repo.unlinkFolder(linked.folderId)
        val normal = folderWhere { it.categoryId == null && it.labels() == setOf("A1", "A2", "A3") }
        assertThat(normal.folderId).isEqualTo(linked.folderId)
        // no longer follows the category
        categories.moveApp(key("A4"), games)
        categories.clearOverride(key("A1"))
        assertThat(folderWhere { it.folderId == linked.folderId }.labels()).containsExactly("A1", "A2", "A3")
    }

    @Test fun categoryDeleted_folderBecomesNormal() = runBlocking<Unit> {
        val games = gamesWith("A1", "A2")
        repo.addCategoryFolder(games, 0)
        val linked = folderWhere { it.labels() == setOf("A1", "A2") }
        repo.categoryDeleted(games, listOf(key("A1"), key("A2")))
        categories.delete(games)
        val normal = folderWhere { it.folderId == linked.folderId && it.categoryId == null }
        assertThat(normal.labels()).containsExactly("A1", "A2")
        assertThat(normal.name).isEqualTo("Games")
    }

    @Test fun linkedFolderUsesCategoryNameAndColour() = runBlocking<Unit> {
        val games = gamesWith("A1", "A2")
        settings.value = settings.value.copy(categoryAccent = mapOf(games to 0xFF336699L))
        repo.addCategoryFolder(games, 0)
        val f = folderWhere { it.labels() == setOf("A1", "A2") }
        assertThat(f.name).isEqualTo("Games")
        assertThat(f.iconName).isEqualTo("gamepad")
        assertThat(f.accent).isEqualTo(0xFF336699L)
        categories.rename(games, "Play")
        assertThat(folderWhere { it.name == "Play" }.categoryId).isEqualTo(games)
    }

    @Test fun dropOntoLinkedFolder_movesTheAppIntoTheCategory() = runBlocking<Unit> {
        val games = gamesWith("A1", "A2")
        val folderItem = repo.addCategoryFolder(games, 0)
        repo.addApp(key("A5"))
        val a5 = db.home().all().first { it.appKey == key("A5").encode() }.id
        repo.dropOnto(a5, folderItem)
        folderWhere { it.labels() == setOf("A1", "A2", "A5") }
        assertThat(db.home().all().none { it.appKey == key("A5").encode() }).isTrue()
    }

    @Test fun linkFolder_turnsANormalFolderIntoASmartOne() = runBlocking<Unit> {
        val games = gamesWith("A1", "A2")
        repo.addApp(key("A7")); repo.addApp(key("A8"))
        val ids = listOf("A7", "A8").map { n -> db.home().all().first { it.appKey == key(n).encode() }.id }
        val fid = db.home().folders().let { repo.putInFolder(ids, ids[0]) }
        repo.linkFolder(fid, games)
        val f = folderWhere { it.folderId == fid && it.categoryId == games }
        assertThat(f.labels()).containsExactly("A1", "A2")
    }
}
