package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.design.pressSquishSpy
import com.xenoorigin.xelauncher.settings.XeSettings
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Wallpaper page in the sea-glass look: its wallpaper rows float on glass and the cards squish. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class WallpaperPageLookTest {
    @get:Rule val rule = createComposeRule()

    @After fun clearSpy() { pressSquishSpy = null }

    private fun show() = rule.setContent { XeTheme { WallpaperPage(XeSettings(), {}, { _, _ -> }, {}) { _, _, _ -> } } }

    @Test fun cardRowTitles_sitOnTheGlass() {
        show()
        listOf("Seas" to "wallpaper_cards_seas", "Space" to "wallpaper_cards_space").forEach { (title, tag) ->
            val glass = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val t = rule.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertThat(glass.contains(t.topLeft) && glass.contains(t.bottomRight)).isTrue()
        }
    }

    @Test fun wallpaperCardSquishesOnPress() {
        val seen = mutableListOf<Float>()
        pressSquishSpy = { seen += it }
        show()
        rule.onNodeWithTag("thumb_sea_dusk").performScrollTo()
        rule.mainClock.autoAdvance = false
        seen.clear()
        rule.onNodeWithTag("thumb_sea_dusk").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        assertThat(seen.minOrNull() ?: 1f).isLessThan(1f)
    }
}
