package com.xenoorigin.xelauncher.drawer

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.data.CategoryEntity
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.icons.LocalIconRepository
import com.xenoorigin.xelauncher.icons.sampleRepo
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.settings.ui.AppPageScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun app(n: String) = AppEntry(AppKey("p.$n", "p.$n.Main", 0), n, -1, 0, false)

/** Adding, editing and filling categories without hunting through menus. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class CategoryManageTest {
    @get:Rule val rule = createComposeRule()
    private val cats = listOf(
        CategoryEntity(id = 1, builtIn = "TRAVEL", iconName = "map-pin", position = 0) to "Travel",
        CategoryEntity(id = 2, builtIn = null, name = "Work", iconName = "briefcase", position = 1) to "Work",
    )
    private fun noop() = EditorActions({ _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {})

    /** The "+" at the end of the bar opens a form; a name and Save make a category. */
    @Test fun plusChip_createsNamedCategory() {
        val added = mutableListOf<Pair<String, String>>()
        val sample = sampleCategories()
        rule.setContent {
            XeTheme {
                var adding by remember { mutableStateOf(false) }
                Column {
                    CategoryBar(sample, DrawerState(pageCount = { sample.size }), onSelect = {}, onAdd = { adding = true })
                    if (adding) CategoryEditor(cats, noop().copy(add = { n, i -> added += n to i }), startAdding = true, onClose = {})
                }
            }
        }
        rule.onNodeWithTag("categoryAdd", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("Books")
        rule.onNodeWithTag("category_save").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertThat(added.single().first).isEqualTo("Books")
    }

    /** Long-pressing a tab reports which one, and the editor can open straight on that category. */
    @Test fun longPressTab_opensEditor() {
        var pressed = -1
        val sample = sampleCategories()
        rule.setContent {
            XeTheme { CategoryBar(sample, DrawerState(pageCount = { sample.size }), onSelect = {}, onLongPress = { pressed = it }) }
        }
        rule.onAllNodesWithTag("categoryButton", useUnmergedTree = true)[2].performTouchInput { longClick() }
        rule.waitForIdle()
        assertThat(pressed).isEqualTo(2)
    }

    @Test fun longPressTab_editorOpensOnThatCategory() {
        rule.setContent { XeTheme { CategoryEditor(cats, noop(), startAdding = false, startEditing = 2L, onClose = {}) } }
        rule.waitForIdle()
        rule.onNodeWithTag("category_save").assertExists()
    }

    @Test fun pickColour_savesAccent() {
        var accent: Pair<Long, Long?>? = null
        rule.setContent { XeTheme { CategoryEditor(cats, noop().copy(setAccent = { id, c -> accent = id to c }), startAdding = false, startEditing = 2L, onClose = {}) } }
        for (tag in listOf("accent_5", "category_save")) rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertThat(accent).isEqualTo(2L to CategoryAccents[5])
    }

    /** "Custom" shows a hue slider; the colour it makes is saved like a palette one. */
    @Test fun customColour_savesAccent() {
        var accent: Pair<Long, Long?>? = null
        rule.setContent { XeTheme { CategoryEditor(cats, noop().copy(setAccent = { id, c -> accent = id to c }), startAdding = false, startEditing = 2L, onClose = {}) } }
        rule.onNodeWithTag("accent_custom").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("accent_hue").performSemanticsAction(SemanticsActions.SetProgress) { it(200f) }
        rule.onNodeWithTag("category_save").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertThat(accent?.first).isEqualTo(2L)
        assertThat(accent?.second).isNotNull()
        assertThat(accent?.second).isNotIn(CategoryAccents)
    }

    @Test fun pickIcon_savesIconName() {
        var icon: Pair<Long, String>? = null
        rule.setContent { XeTheme { CategoryEditor(cats, noop().copy(setIcon = { id, n -> icon = id to n }), startAdding = false, startEditing = 2L, onClose = {}) } }
        for (tag in listOf("icon_camera", "category_save")) rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertThat(icon).isEqualTo(2L to "camera")
    }

    /** Search narrows the list, "Select all shown" ticks what is left, and one button moves them all. */
    @Test fun searchSelectAll_movesN() {
        val apps = listOf(app("Alpha"), app("Beta"), app("Bravo"), app("Delta"))
        var moved: List<AppEntry>? = null
        rule.setContent {
            XeTheme {
                CompositionLocalProvider(LocalIconRepository provides sampleRepo()) {
                    CategoryApps(
                        "Games", apps, setOf(apps[3].key.encode()), { "Other" }, { IconStyle.GLASS_DARK }, IconShape.SQUIRCLE,
                        onToggle = { _, _ -> }, onMoveMany = { moved = it }, onClose = {}, background = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("catapps_search").performTextInput("b")
        rule.waitForIdle()
        rule.onNodeWithText("Alpha").assertDoesNotExist()
        rule.onNodeWithTag("select_all").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("move_here").assertIsDisplayed()
        rule.onNodeWithTag("move_here").performClick()
        rule.waitForIdle()
        assertThat(moved?.map { it.label }).containsExactly("Beta", "Bravo")
    }

    /** In select mode a tap ticks an app instead of opening it, and the bar offers "Move to category…". */
    @Test fun drawerMultiSelect_moveToCategory() {
        val sample = sampleCategories()
        val first = sample[0].apps
        var toggled: AppEntry? = null
        var launched = false
        var move = false
        rule.setContent {
            XeTheme {
                CompositionLocalProvider(LocalIconRepository provides sampleRepo()) {
                    AppDrawer(
                        sample, DrawerState(pageCount = { sample.size }), DrawerLook({ IconStyle.GLASS_DARK }, IconShape.SQUIRCLE, 60, true, true),
                        { _, _ -> launched = true }, { _, _ -> }, {}, {}, {},
                        selected = setOf(first[0].key.encode()), onToggleSelect = { toggled = it }, onSelectionMove = { move = true },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onAllNodesWithTag("drawerTick", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithText(first[1].label)[0].performClick()
        rule.waitForIdle()
        assertThat(toggled).isEqualTo(first[1])
        assertThat(launched).isFalse()
        rule.onNodeWithTag("selectionMove").performClick()
        assertThat(move).isTrue()
    }

    /** Settings → App drawer lists "Categories" and it opens the manager. */
    @Test fun settingsCategoriesEntry_opensManager() {
        var opened = false
        rule.setContent { XeTheme { AppPageScreen(XeSettings(), { _ -> }, { _ -> }, {}, onManageCategories = { opened = true }) } }
        rule.onNodeWithText("Manage categories").performClick()
        assertThat(opened).isTrue()
    }
}
