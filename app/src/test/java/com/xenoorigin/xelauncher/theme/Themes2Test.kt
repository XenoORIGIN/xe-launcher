package com.xenoorigin.xelauncher.theme

import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.allWallpapers
import com.xenoorigin.xelauncher.wallpaper.byId
import org.junit.Test

class Themes2Test {
    @Test fun glassThemesApplyTheirWallpaperAndAreRecognisedAgain() {
        val t = XeThemes.first { it.id == "garden_glass" }
        val s = t.applyTo(XeSettings())
        assertThat(s.wallpaperId).isEqualTo("bokeh_garden")
        assertThat(currentTheme(s, XeThemes)).isEqualTo(t)
    }

    @Test fun noThemeIsCalledNothingAnyMore() {
        assertThat(XeThemes.map { it.id }).doesNotContain("nothing")
    }

    @Test fun everyThemeWallpaperExists() {
        XeThemes.forEach { assertThat(allWallpapers().byId(it.wallpaperId)).isNotNull() }
    }
}
