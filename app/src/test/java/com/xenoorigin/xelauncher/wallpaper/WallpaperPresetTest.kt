package com.xenoorigin.xelauncher.wallpaper

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.sea.SeaScene
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import com.xenoorigin.xelauncher.wallpaper.space.SpaceScene
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WallpaperPresetTest {
    @Test fun threeSeasThenThreeSpaces() {
        assertThat(seaWallpapers().map { it.id }).containsExactly("sea_dusk", "sea_night", "sea_storm").inOrder()
        assertThat(seaWallpapers().map { it.name }).containsExactly("Dusk Sea", "Night Sea", "Storm").inOrder()
        assertThat(spaceWallpapers().map { it.id }).containsExactly("space_earth", "space_moon", "space_orbit").inOrder()
        assertThat(allWallpapers().map { it.id }).containsExactly("sea_dusk", "sea_night", "sea_storm", "space_earth", "space_moon", "space_orbit").inOrder()
    }

    @Test fun spaceIdsResolve() = listOf("space_earth", "space_moon", "space_orbit").forEach { assertThat(resolveWallpaperId(it)).isEqualTo(it) }

    @Test fun seasStillResolve() = assertThat(resolveWallpaperId("sea_storm")).isEqualTo("sea_storm")

    @Test fun movingSceneForSpace_carriesZone() =
        assertThat(movingSceneFor(XeSettings(wallpaperId = "space_moon", wallpaperZone = "Asia/Tokyo"))).isEqualTo(MovingScene.Space(SpaceScene.MOON, ZoneId.of("Asia/Tokyo")))

    @Test fun movingSceneForSpace_followsThePhone() =
        assertThat(movingSceneFor(XeSettings(wallpaperId = "space_orbit"), ZoneId.of("Asia/Bangkok"))).isEqualTo(MovingScene.Space(SpaceScene.ORBIT, ZoneId.of("Asia/Bangkok")))

    @Test fun movingSceneForSea_andPhoto() {
        assertThat(movingSceneFor(XeSettings(wallpaperId = "sea_night"))).isEqualTo(MovingScene.Sea(SeaScene.NIGHT))
        assertThat(movingSceneFor(XeSettings(wallpaperId = "photo:p.jpg"))).isNull()
        assertThat(sceneFor(XeSettings(wallpaperId = "space_earth"))).isNull()
    }

    @Test fun unknownIdsFallBackToDusk() {
        listOf("aurora", "ascii_lake", "live_sky", "ascii_live", "supernova", "image:imported_1.png", "").forEach {
            assertThat(resolveWallpaperId(it)).isEqualTo("sea_dusk")
        }
    }

    @Test fun knownIdsStay() {
        assertThat(resolveWallpaperId("sea_storm")).isEqualTo("sea_storm")
        assertThat(resolveWallpaperId("sea_night")).isEqualTo("sea_night")
    }

    @Test fun sceneFollowsTheSetting() {
        assertThat(sceneFor(XeSettings(wallpaperId = "sea_night"))).isEqualTo(SeaScene.NIGHT)
        assertThat(sceneFor(XeSettings(wallpaperId = "aurora"))).isEqualTo(SeaScene.DUSK)
    }

    @Test fun glassSeesTheWallpaperOnlyWhenItIsOnHome() {
        assertThat(glassCopyFor(XeSettings(liveOnHome = true))).isEqualTo(GlassCopy.WALLPAPER)
        assertThat(glassCopyFor(XeSettings(liveOnHome = false))).isEqualTo(GlassCopy.NONE)
    }

    @Test fun aPhotoIsKeptAndHasNoSea() {
        assertThat(resolveWallpaperId("photo:photo_17.jpg")).isEqualTo("photo:photo_17.jpg")
        assertThat(isPhoto("photo:photo_17.jpg")).isTrue()
        assertThat(isPhoto("sea_dusk")).isFalse()
        assertThat(sceneFor(XeSettings(wallpaperId = "photo:photo_17.jpg"))).isNull()
    }
}
