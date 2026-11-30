package com.xenoorigin.xelauncher.design

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush

/** One 128 px tile of faint grain, made once: the fibres of old chart paper. */
private val grainTile: Bitmap by lazy {
    val n = 128
    val px = IntArray(n * n)
    var s = 1234567L
    for (i in px.indices) {
        s = (s * 16807) % 2147483647
        val v = (s % 255).toInt()
        // brown-grey specks at 5 % strength, most of them barely there
        val a = if (v < 200) (v % 7) else 13
        px[i] = (a shl 24) or (0x8C shl 16) or (0x78 shl 8) or 0x5A
    }
    Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
}

/** The website's chart paper: parchment with a faint grain, the page background in light mode. */
fun Modifier.paper(): Modifier = drawBehind {
    drawRect(XeColors.Parch)
    drawRect(ShaderBrush(BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)))
}
