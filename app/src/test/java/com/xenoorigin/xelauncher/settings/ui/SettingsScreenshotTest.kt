package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.settings.XeSettings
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
class SettingsScreenshotTest {
    @get:Rule val rule = createComposeRule()
    private fun shot(name: String, content: @Composable () -> Unit) {
        rule.setContent { XeTheme { TestBackdrop(black = true) { content() } } }
        rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$SHOT_DIR/settings_$name.png")
    }

    /** Over the Dusk Sea, as on a phone: Liquid Glass bending the real wallpaper, the preview showing it too. */
    private fun seaShot(name: String, dark: Boolean, slowMs: Long = 0, scrollTo: String? = null, content: @Composable (backdrop: @Composable () -> Unit) -> Unit) {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val wall = com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter.still(
            ctx, com.xenoorigin.xelauncher.wallpaper.sea.SeaScene.DUSK, 780, 1688,
            com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint(com.xenoorigin.xelauncher.settings.AsciiColor.SKY, 0),
        )
        val img = wall.asImageBitmap()
        val repo = com.xenoorigin.xelauncher.icons.sampleRepo()
        rule.setContent {
            XeTheme(dark = dark) {
                CompositionLocalProvider(com.xenoorigin.xelauncher.icons.LocalIconRepository provides repo) {
                    com.xenoorigin.xelauncher.testutil.LiquidBackdrop(wall) {
                        val backdrop: @Composable () -> Unit = {
                            androidx.compose.foundation.Image(
                                img, null, Modifier.fillMaxSize().scale(com.xenoorigin.xelauncher.wallpaper.WALL_SCALE),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            )
                        }
                        SettingsFrame(backdrop) { content(backdrop) }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        // pictures painted off the main thread (wallpaper cards) need real time too
        repeat((slowMs / 250).toInt()) { Thread.sleep(250); rule.mainClock.advanceTimeBy(100); rule.waitForIdle() }
        if (scrollTo != null) {
            rule.onNodeWithTag(scrollTo).performScrollTo()
            rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        }
        rule.onRoot().captureRoboImage("$SHOT_DIR/settings_$name.png")
    }

    private val sampleLayout = com.xenoorigin.xelauncher.home.HomeLayout(
        listOf((0..3).map { com.xenoorigin.xelauncher.home.AppCell(it.toLong(), it, 0, com.xenoorigin.xelauncher.icons.sampleEntry(it)) }),
        (0..3).map { com.xenoorigin.xelauncher.home.AppCell(10L + it, it, 0, com.xenoorigin.xelauncher.icons.sampleEntry(3 - it)) },
    )

    @Test fun rootSeaDark() = seaShot("root_sea_dark_th", dark = true) { b -> SettingsRoot(XeSettings(), { _, _ -> }, {}, layout = sampleLayout, backdrop = b) }
    @Test fun rootSeaLight() = seaShot("root_sea_light_th", dark = false) { b -> SettingsRoot(XeSettings(themeMode = com.xenoorigin.xelauncher.settings.ThemeMode.LIGHT), { _, _ -> }, {}, layout = sampleLayout, backdrop = b) }
    /** The glass list under the tiles: News (with its unread dot) above "Report a bug". */
    @Test fun rootSeaDarkList() = seaShot("root_sea_dark_list_th", dark = true, scrollTo = "row_about") { b ->
        SettingsRoot(XeSettings(), { _, _ -> }, {}, layout = sampleLayout, backdrop = b, newsUnread = 2)
    }
    @Test fun rootSeaLightList() = seaShot("root_sea_light_list_th", dark = false, scrollTo = "row_about") { b ->
        SettingsRoot(XeSettings(themeMode = com.xenoorigin.xelauncher.settings.ThemeMode.LIGHT), { _, _ -> }, {}, layout = sampleLayout, backdrop = b, newsUnread = 2)
    }
    @Test fun newsListSeaDark() = seaShot("news_list_sea_dark_th", dark = true) {
        com.xenoorigin.xelauncher.news.NewsList(
            listOf(
                com.xenoorigin.xelauncher.news.newsItem("2026-12-20-full-release", "2026-12-20T10:00:00Z"),
                com.xenoorigin.xelauncher.news.newsItem("2026-12-05-tips", "2026-12-05T10:00:00Z"),
            ),
            setOf("2026-12-20-full-release"), {}, {}, notifyOn = true,
        )
    }
    @Test fun newsPageSeaDark() = seaShot("news_page_sea_dark_th", dark = true) {
        com.xenoorigin.xelauncher.news.NewsPage(com.xenoorigin.xelauncher.news.newsItem("2026-12-20-full-release", "2026-12-20T10:00:00Z", link = "https://example.org/"), "th", onLink = {}, onBack = {})
    }
    @Test fun wallpaperSeaDark() = seaShot("wallpaper_sea_dark_th", dark = true, slowMs = 6000) { WallpaperPage(XeSettings(), {}, { _, _ -> }, {}) { _, _, _ -> } }
    @Test fun appearanceSeaDark() = seaShot("appearance_sea_dark_th", dark = true) { AppearanceScreen(XeSettings(), {}, {}) }

    @Test fun root() = shot("root_th") { SettingsRoot(XeSettings(), { _, _ -> }, {}) }
    @Test fun appearance() = shot("appearance_th") { AppearanceScreen(XeSettings(), {}, {}) }
    @Test fun icons() = shot("icons_th") { IconsScreen(XeSettings(), {}, {}, null, {}) }
    @Test @Config(qualifiers = "en-w390dp-h844dp-xxhdpi") fun rootEnglish() = shot("root_en") { SettingsRoot(XeSettings(), { _, _ -> }, {}) }
}
