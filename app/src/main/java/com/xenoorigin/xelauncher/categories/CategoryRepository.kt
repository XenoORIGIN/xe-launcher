package com.xenoorigin.xelauncher.categories

import kotlinx.coroutines.flow.flowOn

import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.data.AppCategoryOverride
import com.xenoorigin.xelauncher.data.CategoryEntity
import com.xenoorigin.xelauncher.data.XeDatabase
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.room.withTransaction

data class CategoryWithApps(
    val id: Long,
    val title: String,
    val iconName: String,
    val builtIn: BuiltInCategory?,
    val apps: List<AppEntry>,
)

class CategoryRepository(
    private val db: XeDatabase,
    private val appsFlow: Flow<List<AppEntry>>,
    settings: Flow<XeSettings>,
    private val usage: () -> Map<String, Long>? = { null },
    usageTick: Flow<Int> = kotlinx.coroutines.flow.flowOf(0),
    private val labelFor: (BuiltInCategory) -> String,
) {
    /** Visible categories in order, each with its (sorted, non-hidden) apps. */
    val categories: Flow<List<CategoryWithApps>> = combine(
        db.categories().observe(), db.overrides().observe(), db.launches().observe(), appsFlow,
        kotlinx.coroutines.flow.combine(settings, usageTick) { s, _ -> s },
    ) { cats, overrides, stats, all, s ->
        val timeSpent = usage()
        val overrideMap = overrides.associate { it.appKey to it.categoryId }
        val statMap = stats.associateBy { it.appKey }
        val ids = cats.map { it.id }.toSet()
        val builtInIds = cats.mapNotNull { c -> c.builtIn?.let { n -> runCatching { BuiltInCategory.valueOf(n) }.getOrNull() }?.let { it to c.id } }.toMap()
        val otherId = builtInIds[BuiltInCategory.OTHER]
        val grouped = all.asSequence()
            .filter { it.key.encode() !in s.hiddenApps }
            .groupBy { a ->
                val target = overrideMap[a.key.encode()]?.takeIf { it in ids }
                    ?: builtInIds[Categorizer.categorize(a.key.packageName, a.androidCategory)]
                    ?: otherId
                if (target in s.hiddenCategories && target != otherId) otherId else target
            }
        cats.filter { it.id !in s.hiddenCategories || it.id == otherId }.mapNotNull { c ->
            val builtIn = c.builtIn?.let { runCatching { BuiltInCategory.valueOf(it) }.getOrNull() }
            val members = AppSorting.sort(grouped[c.id].orEmpty(), com.xenoorigin.xelauncher.drawer.sortForCategory(c.id, s), statMap, s.appOrder, timeSpent)
            if (builtIn != null && members.isEmpty()) return@mapNotNull null
            CategoryWithApps(c.id, c.name ?: labelFor(builtIn ?: BuiltInCategory.OTHER), c.iconName, builtIn, members)
        }
    }
        // Home collects this on the main thread: the sorting happens on a background one.
        .flowOn(kotlinx.coroutines.Dispatchers.Default)

    /** Every category (including empty ones) with its display title, for the editor. */
    val editable: Flow<List<Pair<CategoryEntity, String>>> = db.categories().observe().map { list ->
        // A built-in this version doesn't know (from a newer backup) shows as "Other" instead of crashing.
        list.map { it to (it.name ?: labelFor(it.builtIn?.let { b -> runCatching { BuiltInCategory.valueOf(b) }.getOrNull() } ?: BuiltInCategory.OTHER)) }
    }

    suspend fun ensureDefaults() = db.withTransaction {
        if (db.categories().count() > 0) return@withTransaction
        BuiltInCategory.entries.forEachIndexed { i, b ->
            db.categories().insert(CategoryEntity(builtIn = b.name, iconName = b.iconName, position = i))
        }
    }

    /**
     * Brings an older category list up to date: adds built-ins it doesn't have yet (just before "Other",
     * which stays last) and swaps first-release icons for the new ones. User categories and order are kept.
     */
    suspend fun upgradeBuiltIns() = db.withTransaction {
        val all = db.categories().all()
        val present = all.mapNotNull { it.builtIn }.toSet()
        val missing = BuiltInCategory.entries.filter { it.name !in present }
        all.forEach { c ->
            val b = c.builtIn?.let { runCatching { BuiltInCategory.valueOf(it) }.getOrNull() } ?: return@forEach
            if (BuiltInCategory.legacyIcons[b] == c.iconName) db.categories().update(c.copy(iconName = b.iconName))
        }
        if (missing.isEmpty()) return@withTransaction
        val ordered = db.categories().all().toMutableList()
        val other = ordered.firstOrNull { it.builtIn == BuiltInCategory.OTHER.name }
        if (other != null) ordered.remove(other)
        var pos = 0
        ordered.forEach { db.categories().update(it.copy(position = pos++)) }
        missing.filter { it != BuiltInCategory.OTHER }.forEach { b ->
            db.categories().insert(CategoryEntity(builtIn = b.name, iconName = b.iconName, position = pos++))
        }
        if (other != null) db.categories().update(other.copy(position = pos))
        else db.categories().insert(CategoryEntity(builtIn = BuiltInCategory.OTHER.name, iconName = BuiltInCategory.OTHER.iconName, position = pos))
    }

    suspend fun add(name: String, iconName: String): Long {
        val pos = db.categories().all().maxOfOrNull { it.position }?.plus(1) ?: 0
        return db.categories().insert(CategoryEntity(name = name, iconName = iconName, position = pos))
    }

    suspend fun rename(id: Long, name: String) {
        db.categories().all().firstOrNull { it.id == id }?.let { db.categories().update(it.copy(name = name.trim().ifEmpty { null })) }
    }

    suspend fun setIcon(id: Long, iconName: String) {
        db.categories().all().firstOrNull { it.id == id }?.let { db.categories().update(it.copy(iconName = iconName)) }
    }

    /** Deletes a category; its manually moved apps go back to automatic placement. "Other" can't be deleted. */
    suspend fun delete(id: Long) = db.withTransaction {
        val c = db.categories().all().firstOrNull { it.id == id } ?: return@withTransaction
        if (c.builtIn == BuiltInCategory.OTHER.name) return@withTransaction
        db.overrides().deleteForCategory(id)
        db.categories().delete(id)
    }

    suspend fun reorder(ids: List<Long>) = db.withTransaction {
        val byId = db.categories().all().associateBy { it.id }
        ids.forEachIndexed { i, id -> byId[id]?.let { db.categories().update(it.copy(position = i)) } }
    }

    /** Puts apps back where Xe would place them: in one category, or everywhere when [categoryId] is null. */
    suspend fun resetAutomatic(categoryId: Long? = null) =
        if (categoryId == null) db.overrides().clear() else db.overrides().deleteForCategory(categoryId)

    /**
     * Re-sorts automatically, keeping the person's own moves: drops the moves that only repeat what automatic sorting
     * puts there anyway (they would hold an app in place when the rules improve) and moves into categories that are
     * gone. Returns how many were dropped. Does nothing until the app list is known.
     */
    suspend fun resortAutomatically(): Int = db.withTransaction {
        val all = appsFlow.first().associateBy { it.key.encode() }
        if (all.isEmpty()) return@withTransaction 0
        val cats = db.categories().all()
        val ids = cats.map { it.id }.toSet()
        val builtInIds = cats.mapNotNull { c -> c.builtIn?.let { n -> runCatching { BuiltInCategory.valueOf(n) }.getOrNull() }?.let { it to c.id } }.toMap()
        val stale = db.overrides().all().filter { o ->
            val app = all[o.appKey]
            val automatic = app?.let { builtInIds[Categorizer.categorize(it.key.packageName, it.androidCategory)] ?: builtInIds[BuiltInCategory.OTHER] }
            o.categoryId !in ids || (automatic != null && automatic == o.categoryId)
        }
        stale.forEach { db.overrides().deleteForApp(it.appKey) }
        stale.size
    }

    /** Back to the built-in categories in their default order; user categories and manual moves are removed. */
    suspend fun resetToDefaults() = db.withTransaction {
        db.overrides().clear()
        db.categories().all().forEach { db.categories().delete(it.id) }
        BuiltInCategory.entries.forEachIndexed { i, b ->
            db.categories().insert(CategoryEntity(builtIn = b.name, iconName = b.iconName, position = i))
        }
    }

    /** Lets Xe decide this app's category again. */
    suspend fun clearOverride(key: AppKey) = db.overrides().deleteForApp(key.encode())

    suspend fun moveApp(key: AppKey, categoryId: Long) = db.overrides().upsert(AppCategoryOverride(key.encode(), categoryId))

    suspend fun recordLaunch(key: AppKey) {
        db.launches().ensure(key.encode()); db.launches().bump(key.encode(), System.currentTimeMillis())
    }
}
