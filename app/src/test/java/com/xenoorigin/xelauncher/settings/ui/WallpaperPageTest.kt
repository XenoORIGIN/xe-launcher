package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.WallpaperPreset
import com.xenoorigin.xelauncher.wallpaper.WallpaperTarget
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class WallpaperPageTest {
    @get:Rule val rule = createComposeRule()

    private var s = XeSettings()
    private val applied = mutableListOf<Pair<WallpaperPreset, WallpaperTarget>>()

    private var picked = 0
    private fun show() = rule.setContent { XeTheme { WallpaperPage(s, { f -> s = f(s) }, { p, t -> applied += p to t }, { picked++ }, {}) } }

    @Test fun showsThreeCards() {
        show()
        listOf("Dusk Sea", "Night Sea", "Storm").forEach { rule.onNodeWithText(it).assertExists() }
    }

    @Test fun motionSwitchWritesSetting() {
        show()
        rule.onNodeWithText("Moving wallpaper").performScrollTo().performClick()
        assertThat(s.wallpaperMotion).isFalse()
    }

    @Test fun asciiColourIsSaved() {
        show()
        rule.onNodeWithTag("ascii_color_ACCENT").performScrollTo().performClick()
        assertThat(s.asciiColor).isEqualTo(AsciiColor.ACCENT)
    }

    @Test fun pickingACardAsksWhereThenApplies() {
        show()
        rule.onNodeWithTag("thumb_sea_storm").performClick()
        rule.onNodeWithTag("target_BOTH").performClick()
        assertThat(applied.single().first.id).isEqualTo("sea_storm")
        assertThat(applied.single().second).isEqualTo(WallpaperTarget.BOTH)
    }

    @Test fun galleryRowOpensThePicker() {
        show()
        rule.onNodeWithText("Choose from gallery").performScrollTo().performClick()
        assertThat(picked).isEqualTo(1)
    }

    @Test fun aPhotoInUseIsShownAsChosen() {
        s = XeSettings(wallpaperId = "photo:photo_1.jpg")
        show()
        rule.onNodeWithText("Your photo is the wallpaper").assertExists()
    }

    @Test fun noLiveSky() {
        show()
        rule.onAllNodesWithText("Live Sky").assertCountEquals(0)
    }
}
