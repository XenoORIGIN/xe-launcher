package com.xenoorigin.xelauncher.news

import com.xenoorigin.xelauncher.settings.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.Duration
import java.time.Instant

/** Which posts to announce and how many are unread. Pure, so it can be tested on its own. */
object NewsLogic {
    /** Posts dated this long before Xenion first looked at the news stay quiet (no burst of old posts). */
    val QUIET_BEFORE_FIRST_CHECK: Duration = Duration.ofDays(3)
    const val KEEP = 100

    /**
     * The posts to announce now: wanted (`notify`), not seen yet, and published in the last three days — counted
     * from now and from the first check, so neither a new install nor notifications turned back on after weeks
     * bring old posts. On the very first check ([firstCheck] 0) undated posts stay quiet too, since they may be old.
     */
    fun toNotify(items: List<NewsItem>, seen: Set<String>, firstCheck: Long, now: Instant): List<NewsItem> {
        val first = if (firstCheck == 0L) now else Instant.ofEpochMilli(firstCheck)
        val cutoff = maxOf(first, now).minus(QUIET_BEFORE_FIRST_CHECK)
        return items.filter { i ->
            i.notify && i.id !in seen && when (val p = i.published) {
                null -> firstCheck != 0L
                else -> !p.isBefore(cutoff)
            }
        }
    }

    fun unread(items: List<NewsItem>, read: Set<String>): Int = items.count { it.id !in read }

    /** [old] plus [new] without repeats, keeping the latest [KEEP]. */
    fun remember(old: List<String>, new: Collection<String>): List<String> =
        (old.filter { it !in new } + new.distinct()).takeLast(KEEP)
}

/**
 * The news posts Xenion knows about (the last feed read, also kept in [cache] so they show offline and after a
 * restart) and which were seen (announced) or read (opened), kept in the settings.
 */
class NewsStore(val settings: SettingsStore, private val cache: File? = null) {
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<NewsItem>> = _items.asStateFlow()

    private fun load(): List<NewsItem> =
        cache?.let { f -> runCatching { if (f.exists()) NewsFeed.parse(f.readText()) else null }.getOrNull() }.orEmpty()

    fun setItems(list: List<NewsItem>) {
        if (list == _items.value) return
        _items.value = list
        cache?.let { f -> runCatching { f.parentFile?.mkdirs(); f.writeText(NewsFeed.encode(list)) } }
    }

    suspend fun markSeen(ids: Collection<String>) {
        if (ids.isEmpty()) return
        settings.update { it.copy(newsSeen = NewsLogic.remember(it.newsSeen, ids)) }
    }

    suspend fun markRead(id: String) {
        settings.update { if (id in it.newsRead) it else it.copy(newsRead = NewsLogic.remember(it.newsRead, listOf(id))) }
    }
}
