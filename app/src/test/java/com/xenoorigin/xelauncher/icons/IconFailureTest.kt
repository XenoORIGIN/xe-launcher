package com.xenoorigin.xelauncher.icons

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.apps.AppKey
import com.xenoorigin.xelauncher.design.XeTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** "Icons stay as blank, shimmering boxes": an icon that fails once must neither crash Home nor stay blank. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class IconFailureTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dir = File(ctx.cacheDir, "icons-fail-${System.nanoTime()}")
    private val key = AppKey("com.test.app", "com.test.app.Main", 0)
    private val app = AppEntry(key, "Tester", -1, 0, false)

    /** An app's icon that throws while it is drawn (a broken drawable, out of memory for a moment, a cache file gone). */
    @Test fun anIconThatThrows_givesNoIcon_insteadOfAnException() = runBlocking<Unit> {
        val repo = IconRepository({ throw IllegalStateException("broken drawable") }, dir)
        assertThat(repo.icon(key, IconStyle.GLASS_DARK, 96, 1f)).isNull()
    }

    @Test fun aTileWhoseIconThrows_doesNotCrashHome() {
        val repo = IconRepository({ throw IllegalStateException("broken drawable") }, dir)
        rule.setContent {
            XeTheme { CompositionLocalProvider(LocalIconRepository provides repo) { IconTile(app, 60.dp, IconStyle.GLASS_DARK, IconShape.SQUIRCLE) } }
        }
        rule.waitForIdle()
    }

    /** The first try finds nothing (the app was being updated, the system was busy): the tile tries again. */
    @Test fun aTileWhoseFirstLoadFindsNothing_showsTheIconLater() {
        var calls = 0
        val repo = IconRepository({ calls++; if (calls == 1) null else ColorDrawable(Color.RED) as Drawable }, dir)
        rule.setContent {
            XeTheme { CompositionLocalProvider(LocalIconRepository provides repo) { IconTile(app, 60.dp, IconStyle.GLASS_DARK, IconShape.SQUIRCLE) } }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Tester")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Tester").assertExists()
    }
}
