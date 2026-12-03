package com.xenoorigin.xelauncher.news

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

fun newsItem(id: String, published: String?, notify: Boolean = true, clip: String? = null, link: String? = null) = NewsItem(
    id = id, published = published?.let(Instant::parse), title = mapOf("en" to "Title $id", "th" to "หัวข้อ $id"),
    body = mapOf("en" to "Body $id", "th" to "เนื้อหา $id"), cover = null, clip = clip, linkUrl = link,
    linkLabel = if (link != null) mapOf("en" to "Get it", "th" to "ดาวน์โหลด") else emptyMap(), notify = notify,
)

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NewsStoreTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val now = Instant.parse("2026-12-20T12:00:00Z")
    private val old = newsItem("old", "2026-12-01T10:00:00Z")
    private val recent = newsItem("recent", "2026-12-19T10:00:00Z")

    @Test fun firstEverCheck_oldItemsSilent_recentOnesNotify() {
        assertThat(NewsLogic.toNotify(listOf(recent, old), emptySet(), firstCheck = 0, now = now)).containsExactly(recent)
        // An undated post on the very first check might be old: it stays quiet too.
        assertThat(NewsLogic.toNotify(listOf(newsItem("undated", null)), emptySet(), firstCheck = 0, now = now)).isEmpty()
    }

    @Test fun laterChecks_stillKeepPostsDatedBeforeInstallQuiet() {
        val first = Instant.parse("2026-12-10T00:00:00Z").toEpochMilli()
        // A post added to the feed later but dated long before Xenion first looked: quiet.
        assertThat(NewsLogic.toNotify(listOf(old, recent), emptySet(), firstCheck = first, now = now)).containsExactly(recent)
    }

    @Test fun onlyPostsFromTheLastThreeDaysAreAnnounced() {
        val first = Instant.parse("2026-11-01T00:00:00Z").toEpochMilli()
        // Xenion first looked long ago; a post from 10 days back that was never announced (notifications were off)
        // stays quiet now, while yesterday's is announced.
        val tenDays = newsItem("ten", "2026-12-10T12:00:00Z")
        assertThat(NewsLogic.toNotify(listOf(recent, tenDays), emptySet(), firstCheck = first, now = now)).containsExactly(recent)
    }

    @Test fun seenItemsNeverAgain() {
        assertThat(NewsLogic.toNotify(listOf(recent), setOf("recent"), firstCheck = 1, now = now)).isEmpty()
    }

    @Test fun notifyFalse_neverNotifies_butIsListed() = runBlocking<Unit> {
        val quiet = newsItem("quiet", "2026-12-20T10:00:00Z", notify = false)
        assertThat(NewsLogic.toNotify(listOf(quiet), emptySet(), firstCheck = 1, now = now)).isEmpty()
        val (store, sc) = store("nf")
        store.setItems(listOf(quiet))
        assertThat(store.items.value.map { it.id }).containsExactly("quiet")
        sc.cancel()
    }

    @Test fun nullOrFuturePublished_notifiesOnceOnly() {
        val first = Instant.parse("2026-12-10T00:00:00Z").toEpochMilli()
        val undated = newsItem("undated", null)
        val future = newsItem("future", "2030-01-01T00:00:00Z")
        assertThat(NewsLogic.toNotify(listOf(future, undated), emptySet(), first, now)).containsExactly(future, undated)
        assertThat(NewsLogic.toNotify(listOf(future, undated), setOf("future", "undated"), first, now)).isEmpty()
        // A phone clock far in the past doesn't silence a dated post either.
        assertThat(NewsLogic.toNotify(listOf(recent), emptySet(), 1, Instant.parse("1999-01-01T00:00:00Z"))).containsExactly(recent)
    }

    @Test fun seenListKeepsLast100() = runBlocking<Unit> {
        val (store, sc) = store("seen")
        store.markSeen((1..80).map { "a$it" })
        store.markSeen((1..80).map { "b$it" } + "a80")
        val seen = settingsOf(store).newsSeen
        assertThat(seen).hasSize(100)
        assertThat(seen).containsAtLeast("b80", "a80", "b1")
        assertThat(seen).doesNotContain("a1")
        assertThat(seen.count { it == "a80" }).isEqualTo(1)
        sc.cancel()
    }

    @Test fun readListKeepsLast100_andCountsUnread() = runBlocking<Unit> {
        val (store, sc) = store("read")
        (1..105).forEach { store.markRead("r$it") }
        val read = settingsOf(store).newsRead
        assertThat(read).hasSize(100); assertThat(read).contains("r105"); assertThat(read).doesNotContain("r1")
        sc.cancel()
    }

    @Test fun unreadCount() {
        assertThat(NewsLogic.unread(listOf(old, recent, newsItem("x", null)), setOf("old", "gone"))).isEqualTo(2)
        assertThat(NewsLogic.unread(emptyList(), emptySet())).isEqualTo(0)
    }

    @Test fun lastFeed_isKeptForNextStart() = runBlocking<Unit> {
        val cache = File(ctx.cacheDir, "news-${System.nanoTime()}.json")
        val (a, sc) = store("cache", cache)
        a.setItems(listOf(recent.copy(clip = "media/c.mp4", linkUrl = "https://x.y/z", linkLabel = mapOf("en" to "Go")), old))
        val (b, sc2) = store("cache2", cache)
        assertThat(b.items.value).isEqualTo(a.items.value)
        sc.cancel(); sc2.cancel()
    }

    @Test fun oldSettingsJsonWithoutNewsFields_loadsDefaults() {
        val s = SettingsStore.decode("""{"themeMode":"DARK","wallpaperId":"sea_dusk","updateNotify":false,"schema":3,"homeColumns":5}""")
        assertThat(s.homeColumns).isEqualTo(5)
        assertThat(s.newsNotify).isTrue()
        assertThat(s.newsSeen).isEmpty(); assertThat(s.newsRead).isEmpty()
        assertThat(s.newsFirstCheck).isEqualTo(0L); assertThat(s.newsLastCheck).isEqualTo(0L)
    }

    @Test fun settingsJsonFromNewerVersionWithUnknownKeys_loads() {
        val s = SettingsStore.decode(
            """{"wallpaperZone":"Asia/Tokyo","wallpaperFps":30,"homeSeeded":true,"schema":4,"homeColumns":5,"newsSeen":["a"],"futureThing":{"x":[1]}}""",
        )
        assertThat(s.homeColumns).isEqualTo(5)
        assertThat(s.newsSeen).containsExactly("a")
        assertThat(s.schema).isEqualTo(4)
    }

    private fun store(name: String, cache: File? = null): Pair<NewsStore, CoroutineScope> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        return NewsStore(SettingsStore(ctx, sc, "news-$name-${System.nanoTime()}"), cache) to sc
    }

    private suspend fun settingsOf(store: NewsStore) = store.settings.settings.first()
}
