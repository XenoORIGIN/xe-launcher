package com.xenoorigin.xelauncher.theme

import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.settings.XeSettings

/** A ready-made look: one of the three seas with an icon style, shape and accent that suit it. Same set as the website. */
data class ThemePreset(
    val id: String,
    val name: String,
    val wallpaperId: String,
    val style: IconStyle,
    val shape: IconShape,
    val accent: Long,
    val light: Boolean = false,
)

val XeThemes: List<ThemePreset> = listOf(
    ThemePreset("sea_dusk", "Dusk Sea", com.xenoorigin.xelauncher.wallpaper.SEA_DUSK_ID, IconStyle.GLASS_CLEAR, IconShape.SQUIRCLE, 0xFF9DB4C8),
    ThemePreset("sea_night", "Night Sea", com.xenoorigin.xelauncher.wallpaper.SEA_NIGHT_ID, IconStyle.MONO, IconShape.CIRCLE, 0xFFECE4D3),
    ThemePreset("sea_storm", "Storm", com.xenoorigin.xelauncher.wallpaper.SEA_STORM_ID, IconStyle.GLASS_DARK, IconShape.ROUNDED, 0xFFE2C98F),
)

fun themesFor(@Suppress("UNUSED_PARAMETER") s: XeSettings): List<ThemePreset> = XeThemes

fun ThemePreset.applyTo(s: XeSettings): XeSettings = s.copy(iconStyle = style, iconShape = shape, wallpaperId = wallpaperId, accent = accent)

/** The theme the settings currently match exactly, or null when the look was customised. */
fun currentTheme(s: XeSettings, themes: List<ThemePreset>): ThemePreset? =
    themes.firstOrNull { it.wallpaperId == s.wallpaperId && it.style == s.iconStyle && it.shape == s.iconShape && it.accent == s.accent }
