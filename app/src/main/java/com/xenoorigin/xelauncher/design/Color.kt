package com.xenoorigin.xelauncher.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** The website's palette: a dusk sea, its night, and chart paper. */
object XeColors {
    val Black = Color(0xFF000000)
    val White = Color(0xFFFFFFFF)
    val Night = Color(0xFF15131A)
    val Ink = Color(0xFF1B1820)
    val Parch = Color(0xFFECE4D3)
    val Sea = Color(0xFF9DB4C8)
    val Gold = Color(0xFFE2C98F)
    val DuskTop = Color(0xFFB8B4CB)
    val DuskLow = Color(0xFFE9D3BE)
    val TextSecondaryDark = Parch.copy(alpha = .72f)
    val TextSecondaryLight = Ink.copy(alpha = .68f)
    /** Accent choices: sea, parchment, gold, the pink of the clouds, slate and deep sea. */
    val Accents = listOf(0xFF9DB4C8, 0xFFECE4D3, 0xFFE2C98F, 0xFFF2CDC6, 0xFF8592AC, 0xFF5E7286).map { Color(it) }
}

data class XeScheme(val dark: Boolean, val text: Color, val textSecondary: Color, val accent: Color, val background: Color)

fun xeScheme(dark: Boolean, accent: Color): XeScheme = if (dark) {
    XeScheme(true, XeColors.Parch, XeColors.TextSecondaryDark, accent, XeColors.Night)
} else {
    // On paper a pale accent would vanish: use ink instead.
    XeScheme(false, XeColors.Ink, XeColors.TextSecondaryLight, if (accent.luminance() > .6f) XeColors.Ink else accent, XeColors.Parch)
}

/** WCAG contrast ratio of [fg] over [bg] (both opaque), 1..21. */
fun contrastRatio(fg: Color, bg: Color): Double {
    val a = fg.luminance().toDouble(); val b = bg.luminance().toDouble()
    return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
}

/** The film Settings lays on its glass so text stays readable over any part of the wallpaper. */
fun settingsGlassTint(dark: Boolean): Color =
    // Tuned against the Dusk Sea's brightest cloud (dark glass) and its deepest water (light glass): 4.5:1 or better.
    if (dark) XeColors.Night.copy(alpha = .60f) else Color.White.copy(alpha = .46f)

/** The shade laid over the top of Settings (behind its title and search), held for the first quarter of the screen. */
fun settingsTopShade(dark: Boolean): Color = if (dark) XeColors.Night.copy(alpha = .62f) else Color.White.copy(alpha = .48f)
