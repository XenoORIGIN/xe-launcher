package com.xenoorigin.xelauncher.home

import androidx.room.withTransaction
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.categories.CategoryWithApps
import com.xenoorigin.xelauncher.data.FolderEntity
import com.xenoorigin.xelauncher.data.HomeItemEntity
import com.xenoorigin.xelauncher.data.XeDatabase
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

private const val APP = "APP"
private const val FOLDER = "FOLDER"
private const val WIDGET = "WIDGET"
private const val PAGE_MARKER = "PAGE"
private const val C_PAGE = "PAGE"
private const val C_DOCK = "DOCK"
private const val C_FOLDER = "FOLDER"

class HomeRepository(
    private val db: XeDatabase,
    apps: Flow<List<AppEntry>>,
    private val settings: Flow<XeSettings>,
    private val folderNameFor: (AppEntry) -> String,
    private val defaults: suspend () -> List<AppKey>,
    /** Whether a package is installed in the profile with this user serial (see AppPresence). */
    private val isInstalled: (packageName: String, userSerial: Long) -> Boolean,
    private val onSeeded: suspend () -> Unit = {},
    /** The drawer's categories: a folder linked to one shows its apps (see [linkFolder]). */
    private val categories: Flow<List<CategoryWithApps>> = flowOf(emptyList()),
    /** Moves an app into a drawer category (dropping an app on a linked folder does this). */
    private val moveToCategory: suspend (AppKey, Long) -> Unit = { _, _ -> },
) {
    private val dao get() = db.home()
    private val appsFlow = apps

    /** Current layout. Items whose app isn't (yet) known are hidden, never deleted here. */
    val layout: Flow<HomeLayout> = combine(dao.observe(), dao.observeFolders(), apps, categories, settings) { items, folders, all, cats, s ->
        val byKey = all.associateBy { it.key.encode() }
        // An app that switched its launcher activity (a new icon picked inside it) keeps its place: the same
        // package in the same profile stands in, unless that entry is already on Home under its own key.
        val placed = items.mapNotNullTo(HashSet()) { it.appKey }
        val byPackage = all.filter { it.key.encode() !in placed }.groupBy { it.key.packageName to it.key.userSerial }
        fun appOf(appKey: String?): AppEntry? = byKey[appKey]
            ?: appKey?.let(AppKey::decode)?.let { k -> byPackage[k.packageName to k.userSerial]?.firstOrNull() }
        val folderById = folders.associateBy { it.id }
        val catById = cats.associateBy { it.id }
        fun cellOf(i: HomeItemEntity): HomeCell? = when (i.type) {
            APP -> appOf(i.appKey)?.let { AppCell(i.id, i.x, i.y, it) }
            FOLDER -> {
                val folder = folderById[i.folderId]
                val cat = folder?.categoryId?.let { catById[it] }
                if (cat != null) {
                    // smart folder: the apps, the name and the colour are the category's, as they are now
                    if (cat.apps.isEmpty()) null
                    else FolderCell(i.id, i.x, i.y, i.folderId!!, cat.title, cat.apps, cat.id, cat.iconName, s.categoryAccent[cat.id])
                } else {
                    val members = items.filter { it.container == C_FOLDER && it.folderId == i.folderId }.sortedBy { it.position }
                        .mapNotNull { appOf(it.appKey) }
                    when {
                        members.isEmpty() -> null
                        else -> FolderCell(i.id, i.x, i.y, i.folderId!!, folder?.name ?: "", members)
                    }
                }
            }
            WIDGET -> WidgetCell(i.id, i.x, i.y, i.spanX, i.spanY, i.widgetId, i.widgetKind)
            else -> null
        }
        val pageCount = (items.filter { it.container == C_PAGE }.maxOfOrNull { it.page } ?: 0) + 1
        val pages = (0 until pageCount).map { p -> items.filter { it.container == C_PAGE && it.page == p }.mapNotNull(::cellOf) }
        val dock = items.filter { it.container == C_DOCK }.sortedBy { it.position }.mapNotNull(::cellOf)
        HomeLayout(pages, dock)
    }

    private suspend fun grid(): Pair<Int, Int> = settings.first().let { it.homeColumns to it.homeRows }

    private suspend fun pageCount(): Int = (dao.all().filter { it.container == C_PAGE }.maxOfOrNull { it.page } ?: 0) + 1

    /** Every cell covered on [page] (widgets cover their whole span), ignoring item [except]. */
    private suspend fun taken(page: Int, except: Long = -1): Set<Pair<Int, Int>> =
        dao.all().filter { it.container == C_PAGE && it.page == page && it.type != PAGE_MARKER && it.id != except }
            .flatMap { i -> (0 until i.spanX).flatMap { dx -> (0 until i.spanY).map { dy -> (i.x + dx) to (i.y + dy) } } }.toSet()

    private suspend fun fits(page: Int, x: Int, y: Int, w: Int, h: Int, except: Long = -1): Boolean {
        val (cols, rows) = grid()
        if (x < 0 || y < 0 || x + w > cols || y + h > rows) return false
        val t = taken(page, except)
        return (0 until w).all { dx -> (0 until h).all { dy -> (x + dx to y + dy) !in t } }
    }

    private suspend fun freeArea(page: Int, w: Int, h: Int, except: Long = -1): Pair<Int, Int>? {
        val (cols, rows) = grid()
        for (y in 0 until rows) for (x in 0 until cols) if (fits(page, x, y, w, h, except)) return x to y
        return null
    }

    private suspend fun freeCell(page: Int): Pair<Int, Int>? = freeArea(page, 1, 1)

    /** Places a widget on the first free area from [page] onwards (new pages as needed). Returns its item id. */
    suspend fun addWidget(page: Int, spanX: Int, spanY: Int, widgetId: Int, kind: String?): Long = db.withTransaction {
        val (cols, rows) = grid()
        val w = spanX.coerceIn(1, cols); val h = spanY.coerceIn(1, rows)
        var p = page
        while (true) {
            val at = freeArea(p, w, h)
            if (at != null) return@withTransaction dao.insert(
                HomeItemEntity(type = WIDGET, container = C_PAGE, page = p, x = at.first, y = at.second, spanX = w, spanY = h, widgetId = widgetId, widgetKind = kind),
            )
            p++
        }
        @Suppress("UNREACHABLE_CODE") -1L
    }

    /** Changes a widget's size if the new area is free; returns whether it changed. */
    suspend fun resizeWidget(itemId: Long, spanX: Int, spanY: Int): Boolean = db.withTransaction {
        val i = dao.get(itemId)?.takeIf { it.type == WIDGET } ?: return@withTransaction false
        if (!fits(i.page, i.x, i.y, spanX, spanY, except = i.id)) return@withTransaction false
        dao.update(i.copy(spanX = spanX, spanY = spanY)); true
    }

    /** Moves and resizes a widget in one step if the new area is free; returns whether it changed. */
    suspend fun placeWidget(itemId: Long, x: Int, y: Int, spanX: Int, spanY: Int): Boolean = db.withTransaction {
        val i = dao.get(itemId)?.takeIf { it.type == WIDGET } ?: return@withTransaction false
        if (!fits(i.page, x, y, spanX, spanY, except = i.id)) return@withTransaction false
        dao.update(i.copy(x = x, y = y, spanX = spanX, spanY = spanY)); true
    }

    /** Deletes a widget item and returns its Android widget id (0 for Xe widgets) so the host can free it. */
    suspend fun removeWidget(itemId: Long): Int = db.withTransaction {
        val i = dao.get(itemId)?.takeIf { it.type == WIDGET } ?: return@withTransaction 0
        dao.delete(i.id); i.widgetId
    }

    /**
     * Fills an empty dock with the default apps, once. Called whenever the app list changes, so after the first
     * time (or when Home already has something) it is remembered through [onSeeded]: a Home the person emptied
     * stays empty.
     */
    suspend fun seedDefaultIfEmpty() {
        if (settings.first().homeSeeded) return
        db.withTransaction {
            if (dao.all().isNotEmpty()) return@withTransaction
            val dockSize = settings.first().dockSize
            defaults().distinct().take(dockSize).forEachIndexed { i, k ->
                dao.insert(HomeItemEntity(type = APP, appKey = k.encode(), container = C_DOCK, position = i))
            }
        }
        onSeeded()
    }

    /** Adds [key] to the first free cell (from [page], or the first page), opening a new page if all are full. */
    suspend fun addApp(key: AppKey, page: Int? = null): Boolean = db.withTransaction {
        if (dao.all().any { it.appKey == key.encode() }) return@withTransaction false
        val start = page ?: 0
        var p = start
        while (true) {
            val cell = freeCell(p)
            if (cell != null) {
                dao.insert(HomeItemEntity(type = APP, appKey = key.encode(), container = C_PAGE, page = p, x = cell.first, y = cell.second))
                return@withTransaction true
            }
            p++
        }
        @Suppress("UNREACHABLE_CODE") false
    }

    suspend fun addPage() = db.withTransaction {
        dao.insert(HomeItemEntity(type = PAGE_MARKER, container = C_PAGE, page = pageCount()))
    }

    /** Moves an item to a page cell; if occupied, the occupant takes the mover's old place. */
    suspend fun move(itemId: Long, page: Int, x: Int, y: Int) = db.withTransaction {
        val item = dao.get(itemId) ?: return@withTransaction
        if (item.type == WIDGET) {
            if (fits(page, x, y, item.spanX, item.spanY, except = item.id)) dao.update(item.copy(page = page, x = x, y = y))
            return@withTransaction
        }
        // A cell under a widget is not free and can't be swapped into.
        val underWidget = dao.all().any { it.type == WIDGET && it.container == C_PAGE && it.page == page &&
            x in it.x until it.x + it.spanX && y in it.y until it.y + it.spanY }
        if (underWidget) return@withTransaction
        val occupant = dao.all().firstOrNull { it.container == C_PAGE && it.type != PAGE_MARKER && it.page == page && it.x == x && it.y == y && it.id != itemId }
        if (occupant != null) {
            if (item.container == C_PAGE) dao.update(occupant.copy(page = item.page, x = item.x, y = item.y))
            else dao.update(occupant.copy(container = item.container, position = item.position, folderId = item.folderId))
        }
        dao.update(item.copy(container = C_PAGE, page = page, x = x, y = y, folderId = if (item.type == FOLDER) item.folderId else null))
        if (item.container == C_FOLDER) dissolveIfSmall(item.folderId!!)
    }

    suspend fun moveToDock(itemId: Long, position: Int): Boolean = db.withTransaction {
        val item = dao.get(itemId) ?: return@withTransaction false
        if (item.type == WIDGET) return@withTransaction false
        val dock = dao.all().filter { it.container == C_DOCK && it.id != itemId }.sortedBy { it.position }
        if (dock.size >= settings.first().dockSize) return@withTransaction false
        val ordered = dock.toMutableList().apply { add(position.coerceIn(0, size), item) }
        ordered.forEachIndexed { i, it ->
            dao.update(it.copy(container = C_DOCK, position = i, folderId = if (it.type == FOLDER) it.folderId else null))
        }
        if (item.container == C_FOLDER) dissolveIfSmall(item.folderId!!)
        true
    }

    /** Drops [draggedId] onto [targetId]: app→app makes a folder, app→folder adds to it. Returns the folder id. */
    suspend fun dropOnto(draggedId: Long, targetId: Long): Long = db.withTransaction {
        val dragged = dao.get(draggedId) ?: return@withTransaction -1L
        val target = dao.get(targetId) ?: return@withTransaction -1L
        if (dragged.type != APP) return@withTransaction -1L
        val folderId = when (target.type) {
            FOLDER -> {
                val linked = dao.folders().firstOrNull { it.id == target.folderId }?.categoryId
                if (linked != null) {
                    // a smart folder holds what its category holds: the app goes to the category and leaves Home's own places
                    val key = AppKey.decode(dragged.appKey ?: return@withTransaction -1L) ?: return@withTransaction -1L
                    moveToCategory(key, linked)
                    val oldFolder = dragged.folderId.takeIf { dragged.container == C_FOLDER }
                    dao.delete(dragged.id)
                    oldFolder?.let { dissolveIfSmall(it) }
                    return@withTransaction target.folderId!!
                }
                target.folderId!!
            }
            APP -> {
                val targetApp = appsFlow.first().firstOrNull { it.key.encode() == target.appKey }
                val fid = dao.insertFolder(FolderEntity(name = targetApp?.let(folderNameFor) ?: ""))
                dao.insert(target.copy(id = 0, type = FOLDER, appKey = null, folderId = fid))
                dao.update(target.copy(container = C_FOLDER, folderId = fid, position = 0, page = 0, x = 0, y = 0))
                fid
            }
            else -> return@withTransaction -1L
        }
        val next = dao.all().filter { it.container == C_FOLDER && it.folderId == folderId }.maxOfOrNull { it.position }?.plus(1) ?: 0
        val oldFolder = dragged.folderId.takeIf { dragged.container == C_FOLDER }
        dao.update(dragged.copy(container = C_FOLDER, folderId = folderId, position = next, page = 0, x = 0, y = 0))
        oldFolder?.let { dissolveIfSmall(it) }
        folderId
    }

    suspend fun renameFolder(id: Long, name: String) {
        dao.folders().firstOrNull { it.id == id }?.let { dao.updateFolder(it.copy(name = name)) }
    }

    suspend fun remove(itemId: Long) = db.withTransaction {
        val item = dao.get(itemId) ?: return@withTransaction
        if (item.type == FOLDER) {
            val members = dao.all().filter { it.container == C_FOLDER && it.folderId == item.folderId }
            dao.deleteAll(members.map { it.id }); dao.deleteFolder(item.folderId!!)
        }
        dao.delete(itemId)
        if (item.container == C_FOLDER) dissolveIfSmall(item.folderId!!)
    }

    /** Removes the item showing [key] (used after uninstall or "remove from Home"). */
    suspend fun removeApp(key: AppKey) {
        val items = dao.all().filter { it.type == APP }
        val exact = items.filter { it.appKey == key.encode() }
        // shown through its package (its launcher activity changed since it was placed)
        val samePackage = { i: HomeItemEntity -> AppKey.decode(i.appKey ?: "")?.let { it.packageName == key.packageName && it.userSerial == key.userSerial } == true }
        exact.ifEmpty { items.filter(samePackage) }.forEach { remove(it.id) }
    }

    /**
     * Moves apps and folders together. The first one lands on (x, y) if that cell is free (cells of the moving
     * items count as free), the others on the next free cells in reading order; what doesn't fit goes to the
     * following pages (new pages as needed), so nothing is lost. Apps leave the dock and folders (a folder left
     * with one app dissolves). Widgets are not moved here.
     */
    suspend fun moveMany(ids: List<Long>, page: Int, x: Int, y: Int) = db.withTransaction {
        val items = ids.distinct().mapNotNull { dao.get(it) }.filter { it.type == APP || it.type == FOLDER }
        if (items.isEmpty()) return@withTransaction
        val moving = items.map { it.id }.toSet()
        val (cols, rows) = grid()
        var p = page.coerceAtLeast(0)
        var from = y.coerceIn(0, rows - 1) * cols + x.coerceIn(0, cols - 1)
        var taken = takenCells(p, moving)
        val oldFolders = items.filter { it.container == C_FOLDER }.mapNotNull { it.folderId }.toSet()
        for (item in items) {
            while (true) {
                val free = (from until cols * rows).firstOrNull { (it % cols to it / cols) !in taken }
                if (free != null) {
                    val at = free % cols to free / cols
                    dao.update(item.copy(container = C_PAGE, page = p, x = at.first, y = at.second, position = 0,
                        folderId = if (item.type == FOLDER) item.folderId else null))
                    taken = taken + at; from = free + 1
                    break
                }
                p++; from = 0; taken = takenCells(p, moving)
            }
        }
        oldFolders.forEach { dissolveIfSmall(it) }
    }

    private suspend fun takenCells(page: Int, except: Set<Long>): Set<Pair<Int, Int>> =
        dao.all().filter { it.container == C_PAGE && it.page == page && it.type != PAGE_MARKER && it.id !in except }
            .flatMap { i -> (0 until i.spanX).flatMap { dx -> (0 until i.spanY).map { dy -> (i.x + dx) to (i.y + dy) } } }.toSet()

    /**
     * Puts apps into one folder: onto an app they make a new folder (named like [dropOnto] does), onto a folder
     * they are appended in the given order. Returns the folder id, or -1 if nothing could be put in.
     */
    suspend fun putInFolder(ids: List<Long>, targetId: Long): Long = db.withTransaction {
        var holder = targetId
        var folderId = -1L
        for (id in ids.distinct().filter { it != targetId }) {
            val r = dropOnto(id, holder)
            if (r != -1L) {
                folderId = r
                holder = dao.all().firstOrNull { it.type == FOLDER && it.folderId == r }?.id ?: break
            }
        }
        folderId
    }

    /** The Home item of [key] inside folder [folderId] (a folder's apps show as [AppEntry]s, not items), or null. */
    suspend fun folderMemberId(folderId: Long, key: AppKey): Long? =
        dao.all().firstOrNull { it.container == C_FOLDER && it.folderId == folderId && it.appKey == key.encode() }?.id

    /** Takes an app out of its folder onto Home at (x, y), or the next free cell; a folder of one dissolves. */
    suspend fun moveOutOfFolder(itemId: Long, page: Int, x: Int, y: Int) = db.withTransaction {
        if (dao.get(itemId)?.container == C_FOLDER) moveMany(listOf(itemId), page, x, y)
    }

    /** Removes apps and folders from Home (a folder takes its apps with it; one left alone in a folder dissolves). */
    suspend fun removeMany(ids: List<Long>) = db.withTransaction { ids.distinct().forEach { remove(it) } }


    /** Puts a folder linked to [categoryId] on Home (from [page]); returns its item id. One per category: asking again returns the one there. */
    suspend fun addCategoryFolder(categoryId: Long, page: Int): Long = db.withTransaction {
        val existing = dao.folders().filter { it.categoryId == categoryId }.map { it.id }.toSet()
        dao.all().firstOrNull { it.type == FOLDER && it.folderId in existing }?.let { return@withTransaction it.id }
        val folderId = dao.insertFolder(FolderEntity(name = "", categoryId = categoryId))
        var p = page.coerceAtLeast(0)
        while (true) {
            val at = freeCell(p)
            if (at != null) return@withTransaction dao.insert(
                HomeItemEntity(type = FOLDER, folderId = folderId, container = C_PAGE, page = p, x = at.first, y = at.second),
            )
            p++
        }
        @Suppress("UNREACHABLE_CODE") -1L
    }

    /** Makes a folder follow a drawer category: its own app list is replaced by the category's apps, as they are. */
    suspend fun linkFolder(folderId: Long, categoryId: Long) = db.withTransaction {
        val f = dao.folders().firstOrNull { it.id == folderId } ?: return@withTransaction
        dao.deleteAll(dao.all().filter { it.container == C_FOLDER && it.folderId == folderId }.map { it.id })
        dao.updateFolder(f.copy(categoryId = categoryId))
    }

    /** Makes a smart folder a normal one again, keeping the apps it shows now (its name, too). */
    suspend fun unlinkFolder(folderId: Long) {
        val f = dao.folders().firstOrNull { it.id == folderId } ?: return
        val cat = f.categoryId?.let { id -> categories.first().firstOrNull { it.id == id } } ?: return
        materialise(f, cat.apps.map { it.key }, cat.title)
    }

    /** A category was deleted: the folders linked to it keep the apps [lastApps] it had and become normal folders. */
    suspend fun categoryDeleted(categoryId: Long, lastApps: List<AppKey>) {
        val name = categories.first().firstOrNull { it.id == categoryId }?.title
        dao.folders().filter { it.categoryId == categoryId }.forEach { materialise(it, lastApps, name) }
    }

    /** Turns the smart folder [f] into a normal one holding [apps]; one app left alone dissolves it, none removes it. */
    private suspend fun materialise(f: FolderEntity, apps: List<AppKey>, name: String?) = db.withTransaction {
        dao.updateFolder(f.copy(categoryId = null, name = name ?: f.name))
        apps.distinct().forEachIndexed { n, k ->
            dao.insert(HomeItemEntity(type = APP, appKey = k.encode(), container = C_FOLDER, folderId = f.id, position = n))
        }
        dissolveIfSmall(f.id)
    }

    /** A folder with one app left becomes that app, in the folder's place. */
    private suspend fun dissolveIfSmall(folderId: Long) {
        val members = dao.all().filter { it.container == C_FOLDER && it.folderId == folderId }
        if (members.size > 1) return
        val holder = dao.all().firstOrNull { it.type == FOLDER && it.folderId == folderId } ?: return
        members.singleOrNull()?.let { dao.update(it.copy(container = holder.container, page = holder.page, x = holder.x, y = holder.y, position = holder.position, folderId = null)) }
        dao.delete(holder.id); dao.deleteFolder(folderId)
    }

    /** Deletes items for apps no longer installed in their own profile (main, work or clone). */
    suspend fun pruneUninstalled() = db.withTransaction {
        dao.all().filter { it.type == APP }.forEach { i ->
            val key = AppKey.decode(i.appKey ?: return@forEach) ?: return@forEach
            if (!isInstalled(key.packageName, key.userSerial)) {
                dao.delete(i.id)
                if (i.container == C_FOLDER) dissolveIfSmall(i.folderId!!)
            }
        }
    }

    suspend fun removeEmptyPages() = db.withTransaction {
        val all = dao.all()
        val used = all.filter { it.container == C_PAGE && it.type != PAGE_MARKER }.map { it.page }.toSortedSet()
        all.filter { it.type == PAGE_MARKER }.forEach { dao.delete(it.id) }
        val remap = used.withIndex().associate { (i, p) -> p to i }
        all.filter { it.container == C_PAGE && it.type != PAGE_MARKER }.forEach { dao.update(it.copy(page = remap[it.page] ?: 0)) }
    }

    /**
     * After the grid or the dock got smaller: whatever no longer fits moves to the first free place (same page
     * first, then the next ones, new pages if needed) and widgets bigger than the grid shrink to it. Nothing is
     * removed, and items that still fit stay where they are.
     */
    suspend fun fitToGrid() = db.withTransaction {
        val s = settings.first()
        val cols = s.homeColumns; val rows = s.homeRows
        dao.all().filter { it.type == WIDGET && it.container == C_PAGE && (it.spanX > cols || it.spanY > rows) }
            .forEach { dao.update(it.copy(spanX = it.spanX.coerceAtMost(cols), spanY = it.spanY.coerceAtMost(rows))) }
        dao.all().filter { it.container == C_PAGE && it.type != PAGE_MARKER && (it.x + it.spanX > cols || it.y + it.spanY > rows) }
            .sortedWith(compareBy({ it.page }, { it.y }, { it.x }))
            .forEach { i ->
                var p = i.page
                while (true) {
                    val at = freeArea(p, i.spanX, i.spanY, except = i.id)
                    if (at != null) { dao.update(i.copy(page = p, x = at.first, y = at.second)); break }
                    p++
                }
            }
        val dock = dao.all().filter { it.container == C_DOCK }.sortedBy { it.position }
        dock.take(s.dockSize).forEachIndexed { n, i -> if (i.position != n) dao.update(i.copy(position = n)) }
        dock.drop(s.dockSize).forEach { i ->
            var p = 0
            while (true) {
                val at = freeCell(p)
                if (at != null) { dao.update(i.copy(container = C_PAGE, page = p, x = at.first, y = at.second, position = 0)); break }
                p++
            }
        }
    }

    /** Snapshot for backup. */
    suspend fun export() = dao.all() to dao.folders()
}
