package com.xenoorigin.xelauncher.wallpaper.sea

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xenoorigin.xelauncher.settings.AsciiColor
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The three wallpapers side by side, for review (record mode only). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SeaShotTest {
    @Test fun renderAll() {
        if (System.getProperty("roborazzi.test.record") != "true") return
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val w = 360; val h = 780
        val out = Bitmap.createBitmap(w * 3 + 40, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        SeaScene.entries.forEachIndexed { i, s -> c.drawBitmap(SeaPainter.still(ctx, s, w, h, AsciiTint(AsciiColor.SKY, 0)), i * (w + 20f), 0f, null) }
        File("src/test/screenshots").mkdirs()
        File("src/test/screenshots/sea_wallpapers.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
