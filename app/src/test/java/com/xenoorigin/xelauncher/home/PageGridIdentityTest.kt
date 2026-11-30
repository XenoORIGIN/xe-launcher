package com.xenoorigin.xelauncher.home

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Each item on Home keeps its own state when a neighbour is removed. Without that, removing one app made
 * the items after it take over each other's state: icons swapped, reloaded slowly, or went blank.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PageGridIdentityTest {
    @get:Rule val rule = createComposeRule()

    private val look = HomeLook(4, 6, 4, 56, false, IconShape.SQUIRCLE, { IconStyle.GLASS_CLEAR })
    private val noop = ItemGestureCallbacks({ it }, {}, {}, {}, {}, {}, {})

    @Test fun removingAnItemKeepsTheOthersOwnState() {
        val cells = mutableStateOf(listOf<HomeCell>(
            WidgetCell(1, 0, 0, 1, 1, -1, "a"), WidgetCell(2, 1, 0, 1, 1, -1, "b"), WidgetCell(3, 2, 0, 1, 1, -1, "c"),
        ))
        rule.setContent {
            CompositionLocalProvider(LocalWidgetContent provides { cell ->
                // What this item was first composed as; it must stay the same item.
                val born = remember { cell.id }
                Text("born$born now${cell.id}")
            }) { PageGrid(cells.value, look, false, null) { _, _, _ -> noop } }
        }
        rule.onNodeWithText("born2 now2").assertExists()
        cells.value = cells.value.drop(1)
        rule.waitForIdle()
        rule.onNodeWithText("born2 now2").assertExists()
        rule.onNodeWithText("born3 now3").assertExists()
    }
}
