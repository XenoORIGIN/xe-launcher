package com.xenoorigin.xelauncher.wallpaper.sea

import com.xenoorigin.xelauncher.settings.AsciiColor

/** Xenion's three wallpapers, the same sea as the website: dusk with the ship, a night sea in ASCII, a storm. */
enum class SeaScene { DUSK, NIGHT, STORM }

/** How the ASCII characters are coloured: [mode] from the settings, [accent] the app's accent (ARGB). */
data class AsciiTint(val mode: AsciiColor, val accent: Int)
