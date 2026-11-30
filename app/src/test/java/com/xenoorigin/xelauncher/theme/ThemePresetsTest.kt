package com.xenoorigin.xelauncher.theme

import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.allWallpapers
import com.xenoorigin.xelauncher.wallpaper.byId
import org.junit.Test

class ThemePresetsTest {
    @Test fun threeThemesOnTheThreeSeas() {
        assertThat(XeThemes.map { it.id }).containsExactly("sea_dusk", "sea_night", "sea_storm").inOrder()
        XeThemes.forEach { assertThat(allWallpapers().byId(it.wallpaperId)).isNotNull() }
    }

    @Test fun websiteCountsThem() {
        // The website states how many ready-made themes there are: keep that number true.
        assertThat(java.io.File("../website/index.html").readText()).contains("ธีมสำเร็จรูป ${XeThemes.size} แบบ")
    }

    @Test fun applying_setsIconStyleShapeWallpaperAndAccent() {
        val s = XeThemes[2].applyTo(XeSettings())
        assertThat(s.iconStyle).isEqualTo(IconStyle.GLASS_DARK)
        assertThat(s.iconShape).isEqualTo(IconShape.ROUNDED)
        assertThat(s.wallpaperId).isEqualTo("sea_storm")
        assertThat(s.accent).isEqualTo(0xFFE2C98F)
    }

    @Test fun currentTheme_isFoundFromSettings_orNullWhenCustomised() {
        val t = XeThemes[1]
        assertThat(currentTheme(t.applyTo(XeSettings()), XeThemes)).isEqualTo(t)
        assertThat(currentTheme(t.applyTo(XeSettings()).copy(accent = 0xFF8592AC), XeThemes)).isNull()
    }

    @Test fun noSecretThemeAnyMore() {
        assertThat(themesFor(XeSettings(novaUnlocked = true))).isEqualTo(XeThemes)
    }
}

@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34])
class ThemeWallpaperExport {
    /** Writes each theme's wallpaper for the website (copied to website/assets/wall as WebP by the release step). */
    @org.junit.Test fun exportThemeWallpapersForTheWebsite() {
        val dir = java.io.File("build/site_walls").apply { mkdirs() }
        for (t in XeThemes) {
            val b = com.xenoorigin.xelauncher.testutil.xeWall(t.wallpaperId, 390, 845)
            java.io.File(dir, "${t.id}.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
