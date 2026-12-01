package com.xenoorigin.xelauncher.wallpaper.space

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.nio.ByteBuffer
import kotlin.math.floor

/** A town for the night side's lights: [rank] 1 = a megacity, 4 = a small one. */
data class City(val lat: Float, val lon: Float, val rank: Int)

/**
 * Earth's land and towns from Natural Earth (public domain, see assets/earth/LICENSE.txt). [land] is an
 * equirectangular mask (ALPHA_8, opaque = land): x = (lon + 180) / 360, y = (90 - lat) / 180.
 */
class EarthMap(val land: Bitmap, val cities: List<City>) {
    internal val mw = land.width
    internal val mh = land.height
    /** The mask as bytes (0 = sea, 1 = land), for painting without a bitmap call per pixel. */
    internal val mask: ByteArray = ByteArray(mw * mh).also { out ->
        val buf = ByteBuffer.allocate(land.byteCount)
        land.copyPixelsToBuffer(buf)
        val row = land.rowBytes
        for (y in 0 until mh) for (x in 0 until mw) out[y * mw + x] = if ((buf.get(y * row + x).toInt() and 0xFF) > 127) 1 else 0
    }

    /** Land at the mask cell nearest [lat]/[lon] (longitude wraps). */
    fun isLand(lat: Double, lon: Double): Boolean = landAt(lat, lon)

    internal fun landAt(lat: Double, lon: Double): Boolean {
        val u = ((lon + 180.0) / 360.0).let { it - floor(it) }
        val x = (u * mw).toInt().coerceIn(0, mw - 1)
        val y = ((90.0 - lat) / 180.0 * mh).toInt().coerceIn(0, mh - 1)
        return mask[y * mw + x].toInt() != 0
    }
}

object EarthMaps {
    @Volatile private var cached: EarthMap? = null

    /** Reads the asset once per process (about 2 MB in memory). */
    fun load(ctx: Context): EarthMap = cached ?: synchronized(this) {
        cached ?: read(ctx).also { cached = it }
    }

    private fun read(ctx: Context): EarthMap {
        val src = ctx.assets.open("earth/land.png").use { BitmapFactory.decodeStream(it) }
        val w = src.width; val h = src.height
        val px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        src.recycle()
        val alpha = ByteArray(w * h) { i -> if ((px[i] and 0xFF) > 127) 255.toByte() else 0 }
        val land = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        land.copyPixelsFromBuffer(ByteBuffer.wrap(packRows(alpha, w, h, land.rowBytes)))
        val cities = ctx.assets.open("earth/cities.csv").bufferedReader().useLines { lines ->
            lines.drop(1).mapNotNull { l ->
                val p = l.split(',')
                if (p.size < 3) null else runCatching { City(p[0].toFloat(), p[1].toFloat(), p[2].trim().toInt()) }.getOrNull()
            }.toList()
        }
        return EarthMap(land, cities)
    }

    private fun packRows(a: ByteArray, w: Int, h: Int, row: Int): ByteArray {
        if (row == w) return a
        val out = ByteArray(row * h)
        for (y in 0 until h) System.arraycopy(a, y * w, out, y * row, w)
        return out
    }
}
