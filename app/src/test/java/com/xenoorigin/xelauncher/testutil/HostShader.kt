package com.xenoorigin.xelauncher.testutil

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.media.ImageReader
import java.util.Locale

/**
 * Renders an AGSL shader in Robolectric through the hardware pipeline (software canvases refuse
 * RuntimeShader). The host's older SkSL wants `sample(s, p)` instead of `s.eval(p)`, and uniforms set from
 * Java don't reach it, so the source is rewritten with the uniform values inlined as constants.
 */
object HostShader {
    fun hostSource(source: String, uniforms: Map<String, FloatArray>): String {
        var s = Regex("""(\w+)\.eval\(""").replace(source) { "sample(${it.groupValues[1]}, " }
        s = Regex("""uniform\s+(float[234]?(?:x[234])?)\s+(\w+)\s*;""").replace(s) { m ->
            val type = m.groupValues[1]; val name = m.groupValues[2]
            val v = uniforms[name] ?: error("no value for uniform $name")
            val parts = v.joinToString(", ") { String.format(Locale.US, "%.6f", it) }
            "const $type $name = $type($parts);"
        }
        return s
    }

    /** ARGB bitmap of [w]×[h] with the shader drawn over transparent. */
    fun render(source: String, uniforms: Map<String, FloatArray>, inputs: Map<String, Bitmap>, w: Int, h: Int): Bitmap {
        val shader = RuntimeShader(hostSource(source, uniforms))
        inputs.forEach { (name, bmp) -> shader.setInputShader(name, BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)) }
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        val node = RenderNode("host").apply { setPosition(0, 0, w, h) }
        val c = node.beginRecording()
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
        node.endRecording()
        val renderer = HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(node) }
        try {
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val img = reader.acquireNextImage()
            try {
                val pl = img.planes[0]; val buf = pl.buffer
                val px = IntArray(w * h)
                for (y in 0 until h) for (x in 0 until w) {
                    val o = y * pl.rowStride + x * pl.pixelStride
                    var b = buf.get(o).toInt() and 255; var g = buf.get(o + 1).toInt() and 255
                    var r = buf.get(o + 2).toInt() and 255; val a = buf.get(o + 3).toInt() and 255
                    // The surface holds premultiplied colour; Bitmap.createBitmap(int[]) expects straight colour.
                    if (a in 1..254) { r = minOf(255, r * 255 / a); g = minOf(255, g * 255 / a); b = minOf(255, b * 255 / a) }
                    px[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            } finally { img.close() }
        } finally { renderer.destroy(); reader.close() }
    }
}
