package com.xenoorigin.xelauncher.news

import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.update.HttpResult
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.Instant

class NewsFeedTest {
    private val full = """
        { "v": 1, "items": [ {
          "id": "2026-12-20-full-release",
          "published": "2026-12-20T10:00:00Z",
          "title": { "en": "Xenion 1.0 Full Release", "th": "Xenion 1.0 Full Release มาแล้ว" },
          "body":  { "en": "Line 1\nLine 2", "th": "บรรทัด" },
          "cover": "media/2026-12-20-cover.jpg",
          "clip":  "media/2026-12-20-teaser.mp4",
          "link":  { "url": "https://example.com/get", "label": { "en": "Get it", "th": "ดาวน์โหลด" } },
          "notify": true
        } ] }
    """.trimIndent()

    private fun item(id: String, published: String) =
        """{"id":"$id","published":"$published","title":{"en":"T $id"}}"""

    @Test fun parsesAFullItem() {
        val i = NewsFeed.parse(full).single()
        assertThat(i.id).isEqualTo("2026-12-20-full-release")
        assertThat(i.published).isEqualTo(Instant.parse("2026-12-20T10:00:00Z"))
        assertThat(i.title).containsExactly("en", "Xenion 1.0 Full Release", "th", "Xenion 1.0 Full Release มาแล้ว")
        assertThat(i.body["en"]).isEqualTo("Line 1\nLine 2")
        assertThat(i.cover).isEqualTo("media/2026-12-20-cover.jpg")
        assertThat(i.clip).isEqualTo("media/2026-12-20-teaser.mp4")
        assertThat(i.linkUrl).isEqualTo("https://example.com/get")
        assertThat(i.linkLabel).containsExactly("en", "Get it", "th", "ดาวน์โหลด")
        assertThat(i.notify).isTrue()
    }

    @Test fun skipsItemsWithoutIdOrTitle() {
        val body = """{"v":1,"items":[
            {"title":{"en":"no id"}},
            {"id":"no-title"},
            {"id":"empty-title","title":{}},
            ${item("ok", "2026-12-01T00:00:00Z")}
        ]}"""
        assertThat(NewsFeed.parse(body).map { it.id }).containsExactly("ok")
    }

    @Test fun ignoresUnknownFields() {
        val body = """{"v":1,"extra":{"a":1},"items":[{"id":"a","title":{"en":"A","fr":"Le A"},"poll":[1,2],"notify":false}]}"""
        val i = NewsFeed.parse(body).single()
        assertThat(i.id).isEqualTo("a")
        assertThat(i.notify).isFalse()
        assertThat(i.cover).isNull(); assertThat(i.clip).isNull(); assertThat(i.linkUrl).isNull()
    }

    @Test fun keepsAtMostThirtyNewestFirst() {
        val start = Instant.parse("2026-11-01T00:00:00Z")
        // Written oldest first and shuffled: the app must still show newest first.
        val items = (1..40).shuffled(java.util.Random(7)).joinToString(",") { d -> item("i$d", start.plusSeconds(d * 86_400L).toString()) }
        val list = NewsFeed.parse("""{"v":1,"items":[$items]}""")
        assertThat(list).hasSize(30)
        assertThat(list.first().id).isEqualTo("i40")
        assertThat(list.map { it.published }).isInOrder(Comparator.nullsLast(Comparator.reverseOrder<Instant>()))
    }

    @Test fun thaiFallsBackToEnglishAndBack() {
        val i = NewsFeed.parse(full).single()
        assertThat(i.text(mapOf("en" to "Hi"), "th")).isEqualTo("Hi")
        assertThat(i.text(mapOf("th" to "สวัสดี"), "en")).isEqualTo("สวัสดี")
        assertThat(i.text(mapOf("en" to "Hi", "th" to "สวัสดี"), "th")).isEqualTo("สวัสดี")
        assertThat(i.text(emptyMap(), "en")).isEqualTo("")
    }

    @Test fun htmlOrEmptyOrHuge_isNoNews() = runBlocking<Unit> {
        assertThat(NewsFeed.parse("<html>404</html>")).isEmpty()
        assertThat(NewsFeed.parse("")).isEmpty()
        assertThat(NewsFeed.parse("""{"v":2,"items":[${item("a", "2026-12-01T00:00:00Z")}]}""")).isEmpty()
        assertThat(NewsFeed.parse("[1,2]")).isEmpty()
        val huge = """{"v":1,"items":[${item("a", "2026-12-01T00:00:00Z")}],"pad":"${"x".repeat(2_000_000)}"}"""
        assertThat(NewsFeed.parse(huge)).isEmpty()
        assertThat(NewsFeed.fetch { HttpResult(200, huge) }).isEmpty()
    }

    @Test fun badPublishedDate_keepsTheItem_withNullDate() {
        val list = NewsFeed.parse("""{"v":1,"items":[{"id":"a","published":"next tuesday","title":{"en":"A"}},{"id":"b","title":{"en":"B"}}]}""")
        assertThat(list.map { it.id }).containsExactly("a", "b")
        assertThat(list.map { it.published }).containsExactly(null, null)
    }

    @Test fun mediaUrl_isRelativeToNews() {
        assertThat(NewsFeed.mediaUrl("media/a.mp4")).isEqualTo("https://xenoorigin.github.io/xenion-news/media/a.mp4")
        assertThat(NewsFeed.mediaUrl("/media/a.mp4")).isEqualTo("https://xenoorigin.github.io/xenion-news/media/a.mp4")
        assertThat(NewsFeed.mediaUrl("https://cdn.example/a.mp4")).isEqualTo("https://cdn.example/a.mp4")
    }

    @Test fun feedAndMedia_comeFromOneBase() {
        assertThat(NewsFeed.BASE).isEqualTo("https://xenoorigin.github.io/xenion-news/")
        assertThat(NewsFeed.URL).isEqualTo(NewsFeed.BASE + "feed.json")
        assertThat(NewsFeed.mediaUrl("media/x.jpg")).isEqualTo(NewsFeed.BASE + "media/x.jpg")
    }

    @Test fun fetchFailure_isNull() = runBlocking<Unit> {
        assertThat(NewsFeed.fetch { null }).isNull()
        assertThat(NewsFeed.fetch { HttpResult(500, "oops") }).isNull()
        assertThat(NewsFeed.fetch { HttpResult(404, "<html>404</html>") }).isNull()
        var asked = ""
        assertThat(NewsFeed.fetch { asked = it; HttpResult(200, full) }!!.single().id).isEqualTo("2026-12-20-full-release")
        assertThat(asked).startsWith(NewsFeed.URL)
    }
}
