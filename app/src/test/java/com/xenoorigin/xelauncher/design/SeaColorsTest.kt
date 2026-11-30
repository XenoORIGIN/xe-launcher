package com.xenoorigin.xelauncher.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.XeSettings
import org.junit.Test

/** The app wears the website's colours: night and parchment, with the sea's blue as accent. */
class SeaColorsTest {
    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + .05; val lb = b.luminance() + .05
        return maxOf(la, lb) / minOf(la, lb).toDouble()
    }

    @Test fun darkIsNightAndParchment() {
        val s = xeScheme(true, XeColors.Sea)
        assertThat(s.background).isEqualTo(Color(0xFF15131A))
        assertThat(s.text).isEqualTo(Color(0xFFECE4D3))
    }

    @Test fun lightIsPaperAndInk() {
        val s = xeScheme(false, XeColors.Sea)
        assertThat(s.background).isEqualTo(Color(0xFFECE4D3))
        assertThat(s.text).isEqualTo(Color(0xFF1B1820))
    }

    @Test fun secondaryTextReadsOnBoth() {
        listOf(true, false).forEach { d ->
            val s = xeScheme(d, XeColors.Sea)
            assertThat(contrast(s.textSecondary.compositeOver(s.background), s.background)).isAtLeast(4.5)
        }
    }

    @Test fun defaultAccentIsSea() = assertThat(XeSettings().accent).isEqualTo(0xFF9DB4C8)

    @Test fun accentsAreTheSeaPalette() {
        assertThat(XeColors.Accents.first()).isEqualTo(Color(0xFF9DB4C8))
        assertThat(XeColors.Accents).contains(Color(0xFFE2C98F))
    }
}
