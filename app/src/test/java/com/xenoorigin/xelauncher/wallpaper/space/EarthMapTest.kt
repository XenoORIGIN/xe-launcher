package com.xenoorigin.xelauncher.wallpaper.space

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class EarthMapTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun bangkokIsLand_gulfIsSea() {
        val m = EarthMaps.load(ctx)
        assertThat(m.isLand(13.75, 100.5)).isTrue()
        assertThat(m.isLand(10.0, 101.5)).isFalse()
    }

    @Test fun pacificIsSea() = assertThat(EarthMaps.load(ctx).isLand(0.0, -150.0)).isFalse()

    @Test fun edgesWrap() {
        val m = EarthMaps.load(ctx)
        assertThat(m.isLand(-89.9, 180.0)).isTrue() // Antarctica, at the seam
        assertThat(m.isLand(0.0, -180.0)).isFalse()
    }

    @Test fun citiesIncludeBigOnes() = assertThat(EarthMaps.load(ctx).cities.count { it.rank <= 2 }).isAtLeast(50)

    @Test fun cachedPerProcess() = assertThat(EarthMaps.load(ctx)).isSameInstanceAs(EarthMaps.load(ctx))

    @Test fun assetIsSmall() = assertThat(File("src/main/assets/earth").walk().filter { it.isFile }.sumOf { it.length() }).isLessThan(300_000L)
}
