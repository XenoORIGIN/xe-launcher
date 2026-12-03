package com.xenoorigin.xelauncher.news

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.testutil.SHOT_DIR
import com.xenoorigin.xelauncher.testutil.TestBackdrop
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "th-w390dp-h844dp-xxhdpi")
class NewsScreenshotTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** A cover picture already on the phone, as after the first download. */
    private fun cover(path: String, a: Int, b: Int): String {
        val bmp = Bitmap.createBitmap(1080, 608, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawRect(0f, 0f, 1080f, 608f, Paint().apply { shader = LinearGradient(0f, 0f, 1080f, 608f, a, b, Shader.TileMode.CLAMP) })
            drawCircle(820f, 200f, 120f, Paint().apply { color = 0xCCFFFFFF.toInt() })
        }
        NewsImages.cacheFile(ctx, NewsFeed.mediaUrl(path)).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return path
    }

    private val release = NewsItem(
        "2026-12-20-full-release", java.time.Instant.parse("2026-12-20T10:00:00Z"),
        mapOf("en" to "Xenion 1.0 Full Release", "th" to "Xenion 1.0 Full Release มาแล้ว"),
        mapOf(
            "en" to "Space wallpapers, a new Settings, moving many icons at once and named categories.\n\nUpdate from the button below.",
            "th" to "วอลเปเปอร์อวกาศ หน้าตั้งค่าใหม่ ย้ายไอคอนทีละหลายอัน และตั้งชื่อหมวดหมู่ได้\n\nอัปเดตได้จากปุ่มด้านล่าง",
        ),
        cover = "media/shot-cover.jpg", clip = "media/shot-teaser.mp4", linkUrl = "https://xenoorigin.github.io/xe-launcher/",
        linkLabel = mapOf("en" to "Get it", "th" to "ดาวน์โหลด"), notify = true,
    )
    private val tips = NewsItem(
        "2026-12-05-tips", java.time.Instant.parse("2026-12-05T10:00:00Z"),
        mapOf("en" to "3 tips for the sea wallpaper", "th" to "3 เคล็ดลับวอลเปเปอร์ทะเล"), mapOf("en" to "…", "th" to "…"),
        cover = "media/shot-tips.jpg", clip = null, linkUrl = null, linkLabel = emptyMap(), notify = false,
    )

    private fun shot(name: String, content: @Composable () -> Unit) {
        cover("media/shot-cover.jpg", 0xFF0B1A8F.toInt(), 0xFF7A5CFF.toInt())
        cover("media/shot-tips.jpg", 0xFF0E5E6F.toInt(), 0xFF6FD3C7.toInt())
        rule.setContent { XeTheme { TestBackdrop(black = true) { content() } } }
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$SHOT_DIR/news_$name.png")
    }

    @Test fun list() = shot("list_th") {
        NewsList(listOf(release, tips, newsItem("older", "2026-12-04T09:00:00Z")), setOf(release.id), {}, {}, notifyOn = true)
    }

    @Test fun page() = shot("page_th") { NewsPage(release, "th", onLink = {}, onBack = {}) }
}
