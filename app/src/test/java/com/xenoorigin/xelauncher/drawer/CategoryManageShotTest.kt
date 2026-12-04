package com.xenoorigin.xelauncher.drawer

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.data.CategoryEntity
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.icons.LocalIconRepository
import com.xenoorigin.xelauncher.icons.sampleRepo
import com.xenoorigin.xelauncher.testutil.SHOT_DIR
import com.xenoorigin.xelauncher.testutil.TestBackdrop
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the category form (with a custom colour) and of the app picker with search and ticks. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class CategoryManageShotTest {
    @get:Rule val rule = createComposeRule()

    @Test fun categoryForm() {
        val cats = listOf(CategoryEntity(id = 2, builtIn = null, name = "Work", iconName = "briefcase", position = 0) to "Work")
        rule.setContent {
            XeTheme { TestBackdrop(black = true) {
                CategoryEditor(cats, EditorActions({ _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}), startAdding = false, startEditing = 2L, onClose = {}, accents = mapOf(2L to hueColour(200f)))
            } }
        }
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(2000); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$SHOT_DIR/category_form.png")
    }

    @Test fun categoryApps() {
        val names = listOf("Line", "Discord", "Facebook", "Messenger", "Telegram", "Instagram", "TikTok", "Camera")
        val apps = names.map { AppEntry(AppKey("p.$it", "p.$it.Main", 0), it, -1, 0, false) }
        rule.setContent {
            XeTheme { CompositionLocalProvider(LocalIconRepository provides sampleRepo()) { TestBackdrop(black = true) {
                CategoryApps(
                    "Social", apps, setOf(apps[0].key.encode()), { "Other" }, { IconStyle.GLASS_DARK }, IconShape.SQUIRCLE,
                    onToggle = { _, _ -> }, onMoveMany = {}, onClose = {}, background = {},
                )
            } } }
        }
        rule.onNodeWithTag("catapps_search").performTextInput("e")
        rule.onNodeWithTag("select_all").performClick()
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(2000); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$SHOT_DIR/category_apps.png")
    }
}
