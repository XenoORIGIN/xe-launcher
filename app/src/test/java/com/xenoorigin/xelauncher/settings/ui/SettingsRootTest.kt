package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.home.AppCell
import com.xenoorigin.xelauncher.home.HomeLayout
import com.xenoorigin.xelauncher.icons.sampleEntry
import com.xenoorigin.xelauncher.settings.XeSettings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class SettingsRootTest {
    @get:Rule val rule = createComposeRule()

    private val pushed = mutableListOf<Pair<String, Rect?>>()
    private val layout = HomeLayout(
        listOf((0..3).map { AppCell(it.toLong(), it, 0, sampleEntry(it)) }),
        listOf(AppCell(10, 0, 0, sampleEntry(2)), AppCell(11, 1, 0, sampleEntry(3))),
    )

    private fun show(s: XeSettings = XeSettings(), newVersion: String? = null) = rule.setContent {
        XeTheme { SettingsRoot(s, { r, from -> pushed += r to from }, {}, newVersion, layout = layout) }
    }

    private val tiles = listOf("wallpaper", "themes", "appearance", "icons", "pages/home", "pages/apps", "pages/search", "animation", "badges", "gestures", "backup")

    @Test fun everyRouteReachable_exceptStudio() {
        show()
        tiles.forEach { rule.onNodeWithTag("tile_$it").performScrollTo().performClick() }
        rule.onNodeWithTag("row_bugs").performScrollTo().performClick()
        rule.onNodeWithTag("row_about").performScrollTo().performClick()
        assertThat(pushed.map { it.first }).containsExactlyElementsIn(tiles + listOf("bugs", "about")).inOrder()
        // tiles hand over where they sit, so the page can grow out of them
        pushed.take(tiles.size).forEach { (_, from) -> assertThat(from!!.isEmpty).isFalse() }
        rule.onNodeWithTag("tile_studio").assertDoesNotExist()
        rule.onNodeWithTag("row_developer").assertDoesNotExist()
    }

    @Test fun developerRow_onlyInDevMode() {
        show(XeSettings(devMode = true))
        rule.onNodeWithTag("row_developer").performScrollTo().performClick()
        assertThat(pushed.map { it.first }).containsExactly("developer")
    }

    @Test fun updatePill_onlyWithNewVersion() {
        show(newVersion = "v2.5.0")
        rule.onNodeWithTag("update_pill").performClick()
        assertThat(pushed.map { it.first }).containsExactly("about")
    }

    @Test fun updatePill_hiddenWithoutNewVersion() {
        show()
        rule.onNodeWithTag("update_pill").assertDoesNotExist()
    }

    private fun labelInPreview(name: String) = hasText(name) and hasAnyAncestor(hasTestTag("home_preview"))

    @Test fun preview_followsLabelsSetting() {
        show(XeSettings(showLabels = true))
        rule.onNode(labelInPreview("Discord"), useUnmergedTree = true).assertExists()
    }

    @Test fun preview_hidesLabelsWhenOff() {
        show(XeSettings(showLabels = false))
        rule.onNodeWithTag("home_preview").assertExists()
        rule.onNode(labelInPreview("Discord"), useUnmergedTree = true).assertDoesNotExist()
    }

    private fun search(q: String) {
        show()
        rule.onNodeWithTag("settings_search").performTextInput(q)
        rule.waitForIdle()
    }

    @Test fun searchFindsHomeScreenByDock() {
        search("dock")
        rule.onNodeWithText("Home screen").assertExists()
        rule.onNodeWithTag("tile_pages/home").assertDoesNotExist()
    }

    @Test fun searchFindsAppPageInThai() {
        search("ลิ้นชัก")
        rule.onNodeWithText("App page").assertExists()
    }

    @Test fun searchFindsNoStudio() {
        search("studio")
        rule.onNodeWithText("No settings match").assertExists()
    }
}
