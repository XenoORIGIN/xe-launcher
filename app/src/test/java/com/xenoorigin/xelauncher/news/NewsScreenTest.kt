package com.xenoorigin.xelauncher.news

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.MainActivity
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.settings.ui.SettingsRoot
import com.xenoorigin.xelauncher.settings.ui.initialSettingsStack
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NewsScreenTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    private val newest = newsItem("new", "2026-12-20T10:00:00Z", clip = "media/c.mp4", link = "https://example.com/get")
    private val older = newsItem("old", "2026-12-01T10:00:00Z")

    @Test fun listShowsNewestFirst_withUnreadDot() {
        rule.setContent { XeTheme { NewsList(listOf(newest, older), unreadIds = setOf("new"), onOpen = {}, onBack = {}) } }
        val rows = rule.onAllNodesWithTag("news_row_new").fetchSemanticsNodes() + rule.onAllNodesWithTag("news_row_old").fetchSemanticsNodes()
        assertThat(rows).hasSize(2)
        assertThat(rows[0].boundsInRoot.top).isLessThan(rows[1].boundsInRoot.top)
        rule.onNodeWithText("Title new").assertExists()
        assertThat(rule.onAllNodesWithTag("news_unread_dot", useUnmergedTree = true).fetchSemanticsNodes()).hasSize(1)
    }

    @Test fun emptyList_saysSo() {
        rule.setContent { XeTheme { NewsList(emptyList(), unreadIds = emptySet(), onOpen = {}, onBack = {}) } }
        rule.onNodeWithText("No news yet. New posts show up here.").assertExists()
    }

    @Test fun openingAnItem_marksItRead() {
        var opened by mutableStateOf<NewsItem?>(null)
        val read = mutableListOf<String>()
        rule.setContent {
            XeTheme {
                // The page itself marks the post read, whether it was opened from the list or a notification.
                val o = opened
                if (o == null) NewsList(listOf(newest, older), unreadIds = setOf("new"), onOpen = { opened = it }, onBack = {})
                else NewsPage(o, "en", player = {}, onLink = {}, onBack = {}, onRead = { read += it })
            }
        }
        assertThat(read).isEmpty()
        rule.onNodeWithTag("news_row_old").performClick()
        rule.waitForIdle()
        assertThat(opened).isEqualTo(older)
        assertThat(read).containsExactly("old")
    }

    @Test @Config(qualifiers = "th") fun pageShowsThaiText_whenPhoneIsThai() {
        rule.setContent { XeTheme { NewsPage(older, newsLang(), player = {}, onLink = {}, onBack = {}) } }
        rule.onNodeWithText("หัวข้อ old").assertExists()
        rule.onNodeWithText("เนื้อหา old").assertExists()
    }

    @Test fun clipShownOnlyWhenTheItemHasOne() {
        val played = mutableListOf<String>()
        var item by mutableStateOf(newest)
        rule.setContent { XeTheme { NewsPage(item, "en", player = { played += it }, onLink = {}, onBack = {}) } }
        rule.waitForIdle()
        assertThat(played.distinct()).containsExactly("https://xenoorigin.github.io/xenion-news/media/c.mp4")
        rule.onNodeWithTag("news_clip").assertExists()
        played.clear()
        item = older
        rule.waitForIdle()
        assertThat(played).isEmpty()
        rule.onNodeWithTag("news_clip").assertDoesNotExist()
    }

    @Test fun linkButtonOpensUrl() {
        var link = ""
        var item by mutableStateOf(newest)
        rule.setContent { XeTheme { NewsPage(item, "en", player = {}, onLink = { link = it }, onBack = {}) } }
        rule.onNodeWithTag("news_link").performScrollTo().performClick()
        assertThat(link).isEqualTo("https://example.com/get")
        item = older
        rule.waitForIdle()
        rule.onNodeWithTag("news_link").assertDoesNotExist()
    }

    @Test fun clip_waitsForPlay_thenShowsErrorWhenItCantPlay_textStillThere() {
        rule.setContent { XeTheme { NewsPage(newest.copy(clip = "file:///nowhere/missing.mp4"), "en", onLink = {}, onBack = {}) } }
        rule.onNodeWithTag("news_clip").assertExists()
        rule.onNodeWithTag("news_clip_error").assertDoesNotExist() // nothing loads before play is pressed
        rule.onNodeWithTag("news_clip_play").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("news_clip_error").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Can't play the clip").assertExists()
        rule.onNodeWithText("Body new").assertExists()
    }

    @Test fun settingsNewsRow_opensList_showsUnread() {
        val pushed = mutableListOf<String>()
        rule.setContent { XeTheme { SettingsRoot(XeSettings(), { r, _ -> pushed += r }, {}, newsUnread = 2) } }
        rule.onNodeWithTag("settings_news").performScrollTo().assertIsDisplayed()
        assertThat(rule.onAllNodesWithTag("news_unread_dot", useUnmergedTree = true).fetchSemanticsNodes()).hasSize(1)
        rule.onNodeWithTag("settings_news").performClick()
        assertThat(pushed).containsExactly("news")
    }

    @Test fun newsSwitch_savesSetting() {
        var on = true
        rule.setContent { XeTheme { NewsList(listOf(older), emptySet(), onOpen = {}, onBack = {}, notifyOn = on, onNotify = { on = it }) } }
        rule.onNodeWithTag("news_notify_switch").performClick()
        assertThat(on).isFalse()
    }

    @Test fun intentWithNewsId_opensThatPage() {
        val one = Intent(ctx, MainActivity::class.java).putExtra(NewsNotifier.EXTRA_NEWS_ID, "abc")
        val list = Intent(ctx, MainActivity::class.java).putExtra(NewsNotifier.EXTRA_NEWS_LIST, true)
        assertThat(newsRoute(one)).isEqualTo("news/abc")
        assertThat(newsRoute(list)).isEqualTo("news")
        assertThat(newsRoute(Intent(Intent.ACTION_MAIN))).isNull()
        assertThat(newsRoute(null)).isNull()
        // Back from a post opened by a notification goes to the News list.
        assertThat(initialSettingsStack("news/abc")).containsExactly("news", "news/abc").inOrder()
        assertThat(initialSettingsStack("root")).containsExactly("root")
    }

    @Test fun longList_composesOnlyWhatIsOnScreen() {
        val many = (1..30).map { newsItem("p$it", java.time.Instant.parse("2026-12-01T00:00:00Z").plusSeconds(it * 3600L).toString()) }.reversed()
        rule.setContent { XeTheme { NewsList(many, emptySet(), onOpen = {}, onBack = {}) } }
        rule.onNodeWithTag("news_row_p30").assertExists()
        rule.onNodeWithTag("news_row_p1").assertDoesNotExist()
    }

    @Test fun openingTheList_asksForANewsCheck_once() {
        var checks = 0
        rule.setContent { XeTheme { NewsList(listOf(older), emptySet(), onOpen = {}, onBack = {}, onShown = { checks++ }) } }
        rule.waitForIdle()
        assertThat(checks).isEqualTo(1)
    }

    @Test fun covers_areDecodedDownToTheShownSize() {
        val jpeg = java.io.ByteArrayOutputStream().also {
            android.graphics.Bitmap.createBitmap(3000, 1700, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it)
        }.toByteArray()
        val row = NewsImages.decode(jpeg, NewsImages.ROW_PX)!!
        assertThat(maxOf(row.width, row.height)).isAtMost(256)
        assertThat(maxOf(row.width, row.height)).isAtLeast(200)
        val page = NewsImages.decode(jpeg, NewsImages.PAGE_PX)!!
        assertThat(maxOf(page.width, page.height)).isAtMost(1080)
        assertThat(NewsImages.decode(ByteArray(10), 256)).isNull()
    }

    @Test fun coverCache_isSizedInBytes() {
        val f = NewsImages.cacheFile(ctx, "https://x.test/c.jpg")
        f.outputStream().use { android.graphics.Bitmap.createBitmap(1080, 608, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
        NewsImages.clearMemory()
        val img = NewsImages.load(ctx, "https://x.test/c.jpg", NewsImages.PAGE_PX)!!
        assertThat(NewsImages.memoryBytes()).isEqualTo(img.width * img.height * 4)
        assertThat(NewsImages.MEMORY_BYTES).isAtMost(16 * 1024 * 1024)
    }

    @Test fun clipPlayer_playsAsAMovie_andTakesAudioFocus() {
        val p = newsPlayer(ctx)
        assertThat(p.audioAttributes.usage).isEqualTo(androidx.media3.common.C.USAGE_MEDIA)
        assertThat(p.audioAttributes.contentType).isEqualTo(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
        p.release()
    }

    @Test fun attachDetails_mentionsRecentRestarts() {
        assertThat(ctx.getString(com.xenoorigin.xelauncher.R.string.bug_attach_details_desc)).contains("restart")
    }

    @Test @Config(qualifiers = "th") fun attachDetails_mentionsRecentRestarts_inThai() {
        assertThat(ctx.getString(com.xenoorigin.xelauncher.R.string.bug_attach_details_desc)).contains("รีสตาร์ท")
    }
}
