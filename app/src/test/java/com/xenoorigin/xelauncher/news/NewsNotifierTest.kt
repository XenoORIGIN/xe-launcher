package com.xenoorigin.xelauncher.news

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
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
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NewsNotifierTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val now = Instant.parse("2026-12-20T12:00:00Z")
    private val a = newsItem("a", "2026-12-20T10:00:00Z")
    private val b = newsItem("b", "2026-12-19T10:00:00Z")

    @After fun tearDown() = sc.cancel()

    private class Env(val settings: SettingsStore, val store: NewsStore, val posted: MutableList<List<NewsItem>>, val notifier: NewsNotifier)

    private fun env(feed: () -> List<NewsItem>?, allow: () -> Boolean = { true }): Env {
        val settings = SettingsStore(ctx, sc, "newsn-${System.nanoTime()}")
        val store = NewsStore(settings)
        val posted = mutableListOf<List<NewsItem>>()
        return Env(settings, store, posted, NewsNotifier(settings, store, fetch = { feed() }, post = { if (allow()) { posted += it; true } else false }, now = { now }))
    }

    @Test fun oneNewItem_postsIt_andMarksSeen() = runBlocking<Unit> {
        val e = env({ listOf(a) })
        e.notifier.checkNow(); e.notifier.checkNow()
        assertThat(e.posted).containsExactly(listOf(a))
        assertThat(e.settings.settings.first().newsSeen).containsExactly("a")
        assertThat(e.store.items.value).containsExactly(a)
    }

    @Test fun twoNewItems_postsOneSummary() = runBlocking<Unit> {
        val e = env({ listOf(a, b) })
        e.notifier.checkNow()
        assertThat(e.posted).containsExactly(listOf(a, b))
        assertThat(e.settings.settings.first().newsSeen).containsExactly("a", "b")
    }

    @Test fun firstCheck_oldPostsQuiet_andRemembered() = runBlocking<Unit> {
        val old = newsItem("old", "2026-11-01T10:00:00Z")
        val e = env({ listOf(a, old) })
        e.notifier.checkNow()
        val s = e.settings.settings.first()
        assertThat(e.posted).containsExactly(listOf(a))
        assertThat(s.newsSeen).containsExactly("a", "old")
        assertThat(s.newsFirstCheck).isEqualTo(now.toEpochMilli())
    }

    @Test fun permissionDenied_postReturnsFalse_nothingMarked_retriedNextTime() = runBlocking<Unit> {
        var allowed = false
        val e = env({ listOf(a) }, allow = { allowed })
        e.notifier.checkNow()
        assertThat(e.posted).isEmpty()
        assertThat(e.settings.settings.first().newsSeen).doesNotContain("a")
        allowed = true
        e.notifier.checkNow()
        assertThat(e.posted).containsExactly(listOf(a))
    }

    @Test fun switchOff_postsNothing_butItemsStillListed() = runBlocking<Unit> {
        val e = env({ listOf(a) })
        e.settings.update { it.copy(newsNotify = false) }
        e.notifier.checkNow()
        assertThat(e.posted).isEmpty()
        assertThat(e.store.items.value).containsExactly(a)
        // Turning the switch back on later doesn't announce posts that came while it was off.
        e.settings.update { it.copy(newsNotify = true) }
        e.notifier.checkNow()
        assertThat(e.posted).isEmpty()
    }

    @Test fun feedDown_nothingHappens() = runBlocking<Unit> {
        var feed: List<NewsItem>? = listOf(a)
        val e = env({ feed })
        e.notifier.checkNow()
        feed = null
        e.notifier.checkNow()
        assertThat(e.store.items.value).containsExactly(a)
        assertThat(e.posted).hasSize(1)
    }

    @Test fun checkIfDue_respectsOneHour() = runBlocking<Unit> {
        var fetches = 0
        val e = env({ fetches++; emptyList() })
        val t0 = 1_800_000_000_000L
        assertThat(e.notifier.checkIfDue(t0)).isTrue()
        assertThat(e.notifier.checkIfDue(t0 + 59 * 60_000L)).isFalse()
        assertThat(e.notifier.checkIfDue(t0 + 61 * 60_000L)).isTrue()
        // A clock set back doesn't stop the news for good.
        assertThat(e.notifier.checkIfDue(t0 - 24 * 3_600_000L)).isTrue()
        assertThat(fetches).isEqualTo(3)
        assertThat(e.settings.settings.first().newsLastCheck).isEqualTo(t0 - 24 * 3_600_000L)
    }

    @Test fun notificationForOneItem_opensThatItem() {
        val shadow = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        shadow.setNotificationsEnabled(true)
        assertThat(NewsNotifier.systemPoster(ctx, cover = { null })(listOf(a))).isTrue()
        val n = shadow.allNotifications.single()
        assertThat(n.channelId).isEqualTo("news")
        assertThat(n.extras.getString(Notification.EXTRA_TITLE)).isEqualTo("Title a")
        assertThat(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()).isEqualTo("Body a")
        val intent = shadowOf(n.contentIntent).savedIntent
        // Through Xenion's own non-exported activity, never straight to MainActivity.
        assertThat(intent.component?.className).isEqualTo(NewsOpenActivity::class.java.name)
        assertThat(intent.getStringExtra(NewsNotifier.EXTRA_NEWS_ID)).isEqualTo("a")
        assertThat(ctx.getSystemService(NotificationManager::class.java).getNotificationChannel("news").name.toString()).isEqualTo("News")
    }

    @Test fun notificationForSeveral_opensTheList() {
        val shadow = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        shadow.setNotificationsEnabled(true)
        NewsNotifier.systemPoster(ctx, cover = { null })(listOf(a, b))
        val n = shadow.allNotifications.single()
        assertThat(n.extras.getString(Notification.EXTRA_TITLE)).isEqualTo("2 new posts from Xenion")
        val intent = shadowOf(n.contentIntent).savedIntent
        assertThat(intent.getBooleanExtra(NewsNotifier.EXTRA_NEWS_LIST, false)).isTrue()
        assertThat(intent.hasExtra(NewsNotifier.EXTRA_NEWS_ID)).isFalse()
    }

    @Test fun blockedNotifications_postReturnsFalse() {
        val shadow = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        shadow.setNotificationsEnabled(false)
        assertThat(NewsNotifier.systemPoster(ctx, cover = { null })(listOf(a))).isFalse()
        assertThat(shadow.allNotifications).isEmpty()
    }

    @Test fun coverUnder2MB_isTheBigPicture_over2MB_postsWithoutPicture() {
        val shadow = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        shadow.setNotificationsEnabled(true)
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val withCover = a.copy(cover = "media/c.jpg")
        var asked = ""
        NewsNotifier.systemPoster(ctx, cover = { asked = it; png })(listOf(withCover))
        assertThat(asked).isEqualTo("https://xenoorigin.github.io/xenion-news/media/c.jpg")
        assertThat(shadow.allNotifications.single().extras.containsKey(Notification.EXTRA_PICTURE)).isTrue()
        ctx.getSystemService(NotificationManager::class.java).cancelAll()
        assertThat(NewsNotifier.systemPoster(ctx, cover = { ByteArray(NewsNotifier.MAX_COVER_BYTES + 1) })(listOf(withCover))).isTrue()
        assertThat(shadow.allNotifications.single().extras.containsKey(Notification.EXTRA_PICTURE)).isFalse()
    }

    @Test fun coverDownload_stopsReadingPast2MB() {
        assertThat(NewsNotifier.readCapped(ByteArrayInputStream(ByteArray(3_000_000)), NewsNotifier.MAX_COVER_BYTES)).isNull()
        assertThat(NewsNotifier.readCapped(ByteArrayInputStream(ByteArray(1000)), NewsNotifier.MAX_COVER_BYTES)).hasLength(1000)
    }
}
