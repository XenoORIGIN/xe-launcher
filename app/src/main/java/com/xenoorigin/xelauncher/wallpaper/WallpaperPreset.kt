package com.xenoorigin.xelauncher.wallpaper

import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.sea.SeaScene
import com.xenoorigin.xelauncher.wallpaper.space.SpaceScene
import com.xenoorigin.xelauncher.wallpaper.space.wallpaperZone
import java.time.ZoneId

/** Xenion's wallpapers: three paintings of the sea (the same as the website) and three of space, from the real sky. */
sealed interface WallpaperPreset {
    val id: String
    val name: String

    data class Sea(override val id: String, override val name: String, val scene: SeaScene) : WallpaperPreset

    /** Drawn from the real sun and moon at the moment it is drawn, for the wallpaper time zone. */
    data class Space(override val id: String, override val name: String, val scene: SpaceScene) : WallpaperPreset
}

const val SEA_DUSK_ID = "sea_dusk"
const val SEA_NIGHT_ID = "sea_night"
const val SEA_STORM_ID = "sea_storm"
const val SPACE_EARTH_ID = "space_earth"
const val SPACE_MOON_ID = "space_moon"
const val SPACE_ORBIT_ID = "space_orbit"

private val SEAS = listOf(
    WallpaperPreset.Sea(SEA_DUSK_ID, "Dusk Sea", SeaScene.DUSK),
    WallpaperPreset.Sea(SEA_NIGHT_ID, "Night Sea", SeaScene.NIGHT),
    WallpaperPreset.Sea(SEA_STORM_ID, "Storm", SeaScene.STORM),
)

private val SPACES = listOf(
    WallpaperPreset.Space(SPACE_EARTH_ID, "Earth from orbit", SpaceScene.EARTH),
    WallpaperPreset.Space(SPACE_MOON_ID, "Moon over Earth", SpaceScene.MOON),
    WallpaperPreset.Space(SPACE_ORBIT_ID, "Sun & Moon orbits", SpaceScene.ORBIT),
)

private val ALL: List<WallpaperPreset> = SEAS + SPACES

/** Every built-in wallpaper: the seas, then space. */
fun allWallpapers(): List<WallpaperPreset> = ALL

fun seaWallpapers(): List<WallpaperPreset.Sea> = SEAS

fun spaceWallpapers(): List<WallpaperPreset.Space> = SPACES

fun <P : WallpaperPreset> List<P>.byId(id: String): P? = firstOrNull { it.id == id }

/** A photo from the gallery is saved as "photo:<file name>" (the file sits in the wallpaper folder). */
const val PHOTO_PREFIX = "photo:"

fun isPhoto(id: String): Boolean = id.startsWith(PHOTO_PREFIX)

/** A saved wallpaper id that no longer exists (2.2's gradients, ASCII scenes, old imports) becomes the dusk sea. */
fun resolveWallpaperId(id: String): String = if (isPhoto(id) || ALL.any { it.id == id }) id else SEA_DUSK_ID

/** What moves on Home: a sea, or a space scene with the time zone whose sky it shows. */
sealed interface MovingScene {
    data class Sea(val scene: SeaScene) : MovingScene
    data class Space(val scene: SpaceScene, val zone: ZoneId) : MovingScene
}

/** The moving wallpaper the settings name, or null for a photo (a photo doesn't move). */
fun movingSceneFor(s: XeSettings, phone: ZoneId = ZoneId.systemDefault()): MovingScene? =
    when (val p = ALL.byId(resolveWallpaperId(s.wallpaperId))) {
        is WallpaperPreset.Sea -> MovingScene.Sea(p.scene)
        is WallpaperPreset.Space -> MovingScene.Space(p.scene, wallpaperZone(s, phone))
        null -> null
    }

/** The sea on Home, or null when the wallpaper is a photo or a space scene. */
fun sceneFor(s: XeSettings): SeaScene? = (movingSceneFor(s) as? MovingScene.Sea)?.scene

/** What Liquid Glass may bend: Xe's copy of the wallpaper, or nothing (a lock-screen-only wallpaper isn't on Home). */
enum class GlassCopy { WALLPAPER, NONE }

fun glassCopyFor(s: XeSettings): GlassCopy = if (s.liveOnHome) GlassCopy.WALLPAPER else GlassCopy.NONE
