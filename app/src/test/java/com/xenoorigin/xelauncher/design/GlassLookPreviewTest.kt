package com.xenoorigin.xelauncher.design

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.home.wallMapping
import com.xenoorigin.xelauncher.testutil.HostShader
import com.xenoorigin.xelauncher.testutil.xeWall
import com.xenoorigin.xelauncher.wallpaper.WallpaperRenderer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Review pictures of the real glass shader over real wallpapers (build/glass_preview). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class GlassLookPreviewTest {
    private val W = 1080; private val H = 2340; private val dp = 2.625f
    private val out = File("build/glass_preview").apply { mkdirs() }

    private class Scene(val wall: Bitmap, val copy: Bitmap, val screen: Size)

    private fun scene(id: String): Scene {
        val wall = xeWall(id, W, H)
        return Scene(wall, WallpaperRenderer.glassBackdrop(wall), Size(W.toFloat(), H.toFloat()))
    }

    private fun background(s: Scene): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val m = wallMapping(IntSize(s.wall.width, s.wall.height), s.screen, Offset.Zero)
        Canvas(b).drawBitmap(s.wall, null, RectF(m.offset.x, m.offset.y, m.offset.x + s.wall.width * m.scale, m.offset.y + s.wall.height * m.scale), Paint(Paint.FILTER_BITMAP_FLAG))
        return b
    }

    /** One glass panel at [at] (screen px) of [size], with an optional bubble in its local px. */
    private fun panel(s: Scene, c: Canvas, at: Offset, size: Size, corner: Float, rect: Rect = Rect(Offset.Zero, size), bubble: Offset = Offset.Zero, bubbleR: Float = 0f, melt: Float = 0f) {
        val m = wallMapping(IntSize(s.copy.width, s.copy.height), s.screen, Offset.Zero)
        val (band, strength, chroma) = glassLens(dp, minOf(rect.width, rect.height))
        val u = GlassUniforms(
            rect = rect, corner = corner, bubble = bubble, bubbleR = bubbleR, melt = melt,
            toImg = glassAffine((at - m.offset) / m.scale, 1f / m.scale),
            band = band, strength = strength, chroma = chroma, light = Offset(-.6f, -.8f),
            film = .06f, dim = 0f, vibrancy = 1.2f, dp = dp,
        )
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((dy, a) in listOf(1.5f to .06f, 3f to .035f)) {
            shadow.color = android.graphics.Color.argb((a * 255).toInt(), 0, 0, 0)
            c.drawRoundRect(RectF(at.x + rect.left, at.y + rect.top + dy * dp, at.x + rect.right, at.y + rect.bottom + dy * dp), corner, corner, shadow)
        }
        val img = HostShader.render(GlassAgsl.SOURCE, u.toMap(), mapOf("img" to s.copy), size.width.toInt(), size.height.toInt())
        c.drawBitmap(img, at.x, at.y, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun icons(c: Canvas, y: Float, x0: Float, x1: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val n = 4; val step = (x1 - x0) / n
        repeat(n) { i -> c.drawRoundRect(RectF(x0 + step * i + step * .2f, y - step * .3f, x0 + step * (i + 1) - step * .2f, y + step * .3f), 16 * dp, 16 * dp, p.apply { alpha = 235 }) }
    }

    private fun home(id: String) {
        val s = scene(id); val b = background(s); val c = Canvas(b)
        val side = 16 * dp
        // 4×2 clock widget, two 2×2 widgets, the dock.
        panel(s, c, Offset(side, 150 * dp), Size(W - 2 * side, 170 * dp), 28 * dp)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 64 * dp; isFakeBoldText = true }
        c.drawText("18:30", side + 24 * dp, 150 * dp + 100 * dp, text)
        c.drawText("Saturday 28", side + 26 * dp, 150 * dp + 140 * dp, text.apply { textSize = 18 * dp; isFakeBoldText = false })
        val half = (W - 3 * side) / 2f
        panel(s, c, Offset(side, 340 * dp), Size(half, 170 * dp), 28 * dp)
        panel(s, c, Offset(2 * side + half, 340 * dp), Size(half, 170 * dp), 28 * dp)
        val dockH = 96 * dp; val dockY = H - dockH - 28 * dp
        panel(s, c, Offset(12 * dp, dockY), Size(W - 24 * dp, dockH), 36 * dp)
        icons(c, dockY + dockH / 2, 12 * dp + 12 * dp, W - 24 * dp)
        File(out, "home_$id.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun bar(id: String) {
        val s = scene(id); val full = background(s)
        val crop = Bitmap.createBitmap(full, 0, H - 600, W, 600); val b = crop.copy(Bitmap.Config.ARGB_8888, true); val c = Canvas(b)
        val barH = 66 * dp; val r = 31 * dp; val gap = 8 * dp; val lift = 42 * dp
        val areaH = barH + 46 * dp; val w = W - 2 * 16 * dp
        listOf(0f to 40f, .6f to 330f).forEach { (l, top) ->
            val at = Offset(16 * dp, top)
            val barW = w - 2 * r - gap
            val barRect = Rect(0f, areaH - barH, barW, areaH)
            val bub = Offset(w - r, areaH - barH / 2 - l * lift)
            // Draw in screen coordinates of the full screen so the copy lines up, then shift into the crop.
            val screenAt = Offset(at.x, at.y + H - 600)
            val tmp = Bitmap.createBitmap(W, 600, Bitmap.Config.ARGB_8888)
            panelInto(s, tmp, screenAt, Offset(at.x, at.y), Size(w, areaH), barH / 2, barRect, bub, r, 34 * dp * (1 - .3f * l))
            c.drawBitmap(tmp, 0f, 0f, null)
        }
        File(out, "bar_$id.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun panelInto(s: Scene, target: Bitmap, screenAt: Offset, drawAt: Offset, size: Size, corner: Float, rect: Rect, bubble: Offset, bubbleR: Float, melt: Float) {
        val m = wallMapping(IntSize(s.copy.width, s.copy.height), s.screen, Offset.Zero)
        val (band, strength, chroma) = glassLens(dp, minOf(rect.width, rect.height))
        val u = GlassUniforms(rect = rect, corner = corner, bubble = bubble, bubbleR = bubbleR, melt = melt, toImg = glassAffine((screenAt - m.offset) / m.scale, 1f / m.scale), band = band, strength = strength, chroma = chroma, light = Offset(-.6f, -.8f), film = .06f, dim = 0f, vibrancy = 1.2f, dp = dp)
        val img = HostShader.render(GlassAgsl.SOURCE, u.toMap(), mapOf("img" to s.copy), size.width.toInt(), size.height.toInt())
        Canvas(target).drawBitmap(img, drawAt.x, drawAt.y, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    @Test fun previews() {
        listOf("bokeh_garden", "liquid_azure", "sunset").forEach { home(it); bar(it) }
        assertThat(File(out, "home_bokeh_garden.png").exists()).isTrue()
    }
}
