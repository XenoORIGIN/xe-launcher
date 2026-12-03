package com.xenoorigin.xelauncher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "Home goes black, then comes back": Android rebuilds Home's screen when the theme colours, font or language change
 * (One UI can repaint its colours from the wallpaper Xenion itself keeps setting). Home's first frames were then
 * black (no settings yet), then the wallpaper with no apps, until the database answered again. What Home is drawn
 * from is kept for the whole app, so a rebuilt Home has it on its very first frame.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeRecreateTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aRebuiltHome_hasItsSettings_inItsFirstComposition() {
        val graph = ApplicationProvider.getApplicationContext<XeApplication>().graph
        // Home has been on screen before: its settings were read once. (The layout and the drawer's categories are
        // kept the same way; Room's change tracking doesn't run in this test, so they aren't checked here.)
        rule.waitUntil(10_000) { graph.settingsNow.value != null }
        var screen by androidx.compose.runtime.mutableIntStateOf(0)
        val first = HashMap<Int, LauncherData>()
        // a new key = a new Home screen, built from scratch as after Android rebuilt the activity
        rule.setContent { androidx.compose.runtime.key(screen) { val d = rememberLauncherData(graph); first.putIfAbsent(screen, d) } }
        rule.waitForIdle()
        screen = 1
        rule.waitForIdle()
        assertThat(first.getValue(1).settings).isNotNull()
        assertThat(first.getValue(1).layout).isSameInstanceAs(graph.layoutNow.value)
    }
}
