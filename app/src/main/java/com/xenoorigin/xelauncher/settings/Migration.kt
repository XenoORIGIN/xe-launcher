package com.xenoorigin.xelauncher.settings

import com.xenoorigin.xelauncher.wallpaper.resolveWallpaperId

/** 3 = 2.3, the sea: wallpapers and colours from 2.2 move onto it. */
const val SETTINGS_SCHEMA = 3

private const val OLD_DEFAULT_ACCENT = 0xFFFFFFFF
private const val SEA = 0xFF9DB4C8

/**
 * Brings settings saved by an older Xenion up to date, once. A removed wallpaper becomes the dusk sea, and the
 * old default white accent becomes the sea's blue. Settings already at [SETTINGS_SCHEMA] come back unchanged,
 * so white can still be picked afterwards.
 */
fun XeSettings.migrated(): XeSettings {
    if (schema >= SETTINGS_SCHEMA) return this
    return copy(
        wallpaperId = resolveWallpaperId(wallpaperId),
        accent = if (accent == OLD_DEFAULT_ACCENT) SEA else accent,
        schema = SETTINGS_SCHEMA,
    )
}
