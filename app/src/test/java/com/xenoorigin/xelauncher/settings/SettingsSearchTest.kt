package com.xenoorigin.xelauncher.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.settings.ui.HomePageScreen
import com.xenoorigin.xelauncher.settings.ui.SettingsRoot
import com.xenoorigin.xelauncher.settings.ui.settingsMatches
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class SettingsSearchTest {
    @get:Rule val rule = createComposeRule()

    @Test fun matchesTitleIgnoringCase() {
        assertThat(settingsMatches("Wallpaper", "", "wall")).isTrue()
        assertThat(settingsMatches("Wallpaper", "", "WALLP")).isTrue()
    }

    @Test fun matchesKeywordsInEitherLanguage() {
        assertThat(settingsMatches("Appearance", "theme dark ธีม มืด", "มืด")).isTrue()
        assertThat(settingsMatches("Appearance", "theme dark ธีม มืด", "dark")).isTrue()
    }

    @Test fun everyWordMustMatchSomewhere() {
        assertThat(settingsMatches("Icons", "shape size", "icon size")).isTrue()
        assertThat(settingsMatches("Icons", "shape size", "icon sound")).isFalse()
    }

    @Test fun blankQueryMatchesNothing() {
        assertThat(settingsMatches("Icons", "", "  ")).isFalse()
    }

    private fun searchFor(q: String) {
        rule.setContent { XeTheme { SettingsRoot(XeSettings(), { _, _ -> }, {}) } }
        rule.onNodeWithTag("settings_search").performTextInput(q)
        rule.waitForIdle()
    }

    @Test fun studioNotFoundBySearch() {
        searchFor("studio")
        rule.onNodeWithText("Xe Studio").assertDoesNotExist()
    }

    @Test fun studioNotFoundByThaiSearch() {
        searchFor("สตูดิโอ")
        rule.onNodeWithText("Xe Studio").assertDoesNotExist()
    }

    @Test fun studioNotOnMainPage() {
        rule.setContent { XeTheme { SettingsRoot(XeSettings(), { _, _ -> }, {}) } }
        rule.waitForIdle()
        rule.onNodeWithText("Xe Studio").assertDoesNotExist()
    }

    @Test fun widgetsHelpReachableFromHomePage() {
        val pushed = mutableListOf<String>()
        rule.setContent { XeTheme { HomePageScreen(XeSettings(), {}, { pushed += it }, {}) } }
        rule.onNodeWithTag("widgets_help_row").performScrollTo().performClick()
        assertThat(pushed).containsExactly("widgets_help")
    }
}
