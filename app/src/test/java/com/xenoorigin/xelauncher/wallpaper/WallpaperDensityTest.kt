package com.xenoorigin.xelauncher.wallpaper

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertWithMessage
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter
import com.xenoorigin.xelauncher.wallpaper.sea.SeaScene
import com.xenoorigin.xelauncher.wallpaper.space.SpacePainter
import com.xenoorigin.xelauncher.wallpaper.space.SpaceScene
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneId

/**
 * A (beta1, "the picture is very pixelated"): on a 1080×2400 phone the moving wallpaper is painted for the enlarged
 * 1210×2690 canvas; every painted layer must have about one painted pixel per screen pixel.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WallpaperDensityTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val w = 1210
    private val h = 2690

    private fun check(name: String, density: Map<String, Float>) {
        check(density.isNotEmpty())
        density.forEach { (layer, d) -> assertWithMessage("$name $layer").that(d).isAtLeast(.95f) }
    }

    @Test fun seasArePaintedAtScreenDensity() = SeaScene.entries.forEach { s ->
        val l = SeaPainter.layers(ctx, s, w, h)
        // the water's characters too: the cached picture is made on the first frame
        SeaPainter.drawFrame(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)), l, 1f, AsciiTint(AsciiColor.MONO, 0), null, cacheText = true)
        check(s.name, SeaPainter.density(l))
        l.recycle()
    }

    @Test fun spaceIsPaintedAtScreenDensity() = SpaceScene.entries.forEach { s ->
        val l = SpacePainter.layers(ctx, s, w, h, Instant.parse("2026-12-02T05:00:00Z"), ZoneId.of("Asia/Bangkok"))
        check(s.name, SpacePainter.density(l))
        l.recycle()
    }
}
