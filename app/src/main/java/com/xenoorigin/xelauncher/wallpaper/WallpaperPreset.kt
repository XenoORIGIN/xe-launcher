package com.xenoorigin.xelauncher.wallpaper

import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.sea.SeaScene

/** Xenion's wallpapers: three paintings of the sea, the same as the website. */
sealed interface WallpaperPreset {
    val id: String
    val name: String

    data class Sea(override val id: String, override val name: String, val scene: SeaScene) : WallpaperPreset
}

const val SEA_DUSK_ID = "sea_dusk"
const val SEA_NIGHT_ID = "sea_night"
const val SEA_STORM_ID = "sea_storm"

private val SEAS = listOf(
    WallpaperPreset.Sea(SEA_DUSK_ID, "Dusk Sea", SeaScene.DUSK),
    WallpaperPreset.Sea(SEA_NIGHT_ID, "Night Sea", SeaScene.NIGHT),
    WallpaperPreset.Sea(SEA_STORM_ID, "Storm", SeaScene.STORM),
)

fun allWallpapers(): List<WallpaperPreset.Sea> = SEAS

fun List<WallpaperPreset.Sea>.byId(id: String): WallpaperPreset.Sea? = firstOrNull { it.id == id }

/** A photo from the gallery is saved as "photo:<file name>" (the file sits in the wallpaper folder). */
const val PHOTO_PREFIX = "photo:"

fun isPhoto(id: String): Boolean = id.startsWith(PHOTO_PREFIX)

/** A saved wallpaper id that no longer exists (2.2's gradients, ASCII scenes, old imports) becomes the dusk sea. */
fun resolveWallpaperId(id: String): String = if (isPhoto(id) || SEAS.any { it.id == id }) id else SEA_DUSK_ID

/** The sea on Home, or null when the wallpaper is a photo (a photo doesn't move). */
fun sceneFor(s: XeSettings): SeaScene? = SEAS.firstOrNull { it.id == resolveWallpaperId(s.wallpaperId) }?.scene

/** What Liquid Glass may bend: Xe's copy of the wallpaper, or nothing (a lock-screen-only wallpaper isn't on Home). */
enum class GlassCopy { WALLPAPER, NONE }

fun glassCopyFor(s: XeSettings): GlassCopy = if (s.liveOnHome) GlassCopy.WALLPAPER else GlassCopy.NONE
