package com.xenoorigin.xelauncher.wallpaper

import android.content.Context
import android.graphics.Bitmap
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import com.xenoorigin.xelauncher.wallpaper.sea.SeaPainter

/** Draws Xenion's wallpapers as still pictures, and the softened copies glass and panels show through. */
object WallpaperRenderer {
    /** [p] as a still picture of [w]×[h] pixels; a space wallpaper shows the sky at [at] for [zone]. */
    fun render(
        ctx: Context, p: WallpaperPreset, w: Int, h: Int, ascii: AsciiTint,
        at: java.time.Instant = java.time.Instant.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): Bitmap = when (p) {
        is WallpaperPreset.Sea -> SeaPainter.still(ctx, p.scene, w, h, ascii)
        is WallpaperPreset.Space -> com.xenoorigin.xelauncher.wallpaper.space.SpacePainter.still(ctx, p.scene, w, h, ascii, at, zone)
    }

    /** A tiny, heavily blurred copy of the wallpaper, drawn behind full-screen panels instead of live blur. */
    fun backdrop(src: Bitmap): Bitmap {
        val w = 120; val h = (src.height * w / src.width.toFloat()).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
        boxBlur(small, 5)
        return small
    }

    /** The wallpaper as Liquid Glass sees it: 720 px wide, barely blurred and a touch brighter (Clear glass). */
    fun glassBackdrop(src: Bitmap): Bitmap {
        val w = 720; val h = (src.height * w / src.width.toFloat()).toInt().coerceAtLeast(1)
        val out = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
        boxBlur(out, 1)
        val px = IntArray(w * h); out.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            fun up(v: Int) = v + ((255 - v) * 4) / 100
            px[i] = (c and 0xFF000000.toInt()) or (up((c shr 16) and 255) shl 16) or (up((c shr 8) and 255) shl 8) or up(c and 255)
        }
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Three-pass box blur (close to Gaussian), in place. */
    fun boxBlur(b: Bitmap, radius: Int) {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(px.size)
        repeat(3) {
            pass(px, tmp, w, h, radius, horizontal = true)
            pass(tmp, px, w, h, radius, horizontal = false)
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (line in 0 until lines) {
            fun idx(i: Int) = if (horizontal) line * w + i.coerceIn(0, len - 1) else i.coerceIn(0, len - 1) * w + line
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) { val p = src[idx(i)]; sa += p ushr 24; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF }
            for (i in 0 until len) {
                dst[idx(i)] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[idx(i + r + 1)]; val rem = src[idx(i - r)]
                sa += (add ushr 24) - (rem ushr 24)
                sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
    }


    /** [src] scaled to cover [w]×[h] and cut to it from the middle, like a photo set as wallpaper. */
    fun centerCrop(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
        val sw = (w / scale).toInt().coerceIn(1, src.width)
        val sh = (h / scale).toInt().coerceIn(1, src.height)
        val x = (src.width - sw) / 2; val y = (src.height - sh) / 2
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).drawBitmap(src, android.graphics.Rect(x, y, x + sw, y + sh), android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
