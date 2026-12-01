package com.xenoorigin.xelauncher.wallpaper.gpu

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Build

/**
 * Draws the moving parts of a wallpaper on the GPU. Each call returns false when it couldn't (then the caller draws
 * that part on the CPU as before). Only for hardware-accelerated canvases (the screen), never for bitmaps.
 */
interface MotionDraw {
    /** A painted sea row at [dst] with swells of [amp] and [wavelength] (canvas units) rolling at [speed] rad/s. */
    fun seaRow(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, amp: Float, wavelength: Float, speed: Float, glint: Float): Boolean

    /** A cloud bank painted twice side by side, shown over [dst] (one width), slid by [scroll] (0..1) of that width. */
    fun cloudBank(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, scroll: Float, billow: Float): Boolean

    /** White-alpha star glyphs (phase in red, pace in green) at [dst], inked [ink] (ARGB) and twinkling. */
    fun stars(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, ink: Int): Boolean

    /** Clouds painted over a globe at ([cx], [cy]) of radius [r], turned by [drift] radians. */
    fun globeClouds(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, cx: Float, cy: Float, r: Float, drift: Float): Boolean
}

/** The motion shaders: on Android 13+ when they compile; null everywhere else, and older phones never load them. */
object MotionShaders {
    /** For tests: whether anything that touches RuntimeShader was loaded in this process. */
    @Volatile var api33Touched = false
        internal set

    private var state = 0 // 0 not tried, 1 ready, 2 unavailable or broken

    /** True when the GPU motion can run here (Android 13+ and every shader compiles). */
    fun available(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        if (state == 0) state = if (MotionKind.entries.all { create(it) != null }) 1 else 2
        return state == 1
    }

    /** A compiled shader (a RuntimeShader) for [kind]; null below Android 13 or when it doesn't compile. */
    fun create(kind: MotionKind): Any? = if (Build.VERSION.SDK_INT >= 33) Api33.compile(kind) else null

    /** One drawer of GPU motion for a layer, or null where there is none (then everything is drawn on the CPU). */
    fun draw(): MotionDraw? = if (Build.VERSION.SDK_INT >= 33 && available()) Api33.Drawer() else null

    /** A shader threw while drawing: give up on GPU motion for this process (the launcher must not crash-loop). */
    internal fun markBroken() { state = 2 }

    /** Everything that touches RuntimeShader lives here, so older phones never load it. */
    @androidx.annotation.RequiresApi(33)
    private object Api33 {
        init { api33Touched = true }

        fun compile(kind: MotionKind): android.graphics.RuntimeShader? = runCatching { android.graphics.RuntimeShader(MotionAgsl.source(kind)) }.getOrNull()

        class Drawer : MotionDraw {
            private val shaders = HashMap<MotionKind, android.graphics.RuntimeShader>()
            private val bound = HashMap<MotionKind, Bitmap>()
            private val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)

            private fun shader(kind: MotionKind, bmp: Bitmap, dst: RectF, t: Float): android.graphics.RuntimeShader? {
                if (state == 2 || bmp.isRecycled) return null
                val rs = shaders.getOrPut(kind) { compile(kind) ?: return null }
                if (bound[kind] !== bmp) {
                    val bs = android.graphics.BitmapShader(bmp, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
                    bs.filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR
                    rs.setInputShader("layer", bs)
                    bound[kind] = bmp
                }
                rs.setFloatUniform("iTime", t)
                rs.setFloatUniform("iResolution", bmp.width.toFloat(), bmp.height.toFloat())
                rs.setFloatUniform("iRect", dst.left, dst.top, dst.width(), dst.height())
                return rs
            }

            private inline fun guarded(block: () -> Boolean): Boolean = try {
                block()
            } catch (e: Throwable) {
                markBroken(); false
            }

            override fun seaRow(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, amp: Float, wavelength: Float, speed: Float, glint: Float) = guarded {
                val rs = shader(MotionKind.SEA_WAVES, bmp, dst, t) ?: return@guarded false
                rs.setFloatUniform("iWave", amp, wavelength, speed)
                rs.setFloatUniform("iGlint", glint)
                paint.shader = rs
                c.drawRect(dst, paint)
                true
            }

            override fun cloudBank(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, scroll: Float, billow: Float) = guarded {
                val rs = shader(MotionKind.CLOUD_DRIFT, bmp, dst, t) ?: return@guarded false
                rs.setFloatUniform("iDrift", scroll, billow)
                paint.shader = rs
                c.drawRect(dst, paint)
                true
            }

            override fun stars(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, ink: Int) = guarded {
                val rs = shader(MotionKind.STAR_TWINKLE, bmp, dst, t) ?: return@guarded false
                rs.setFloatUniform("iInk", android.graphics.Color.red(ink) / 255f, android.graphics.Color.green(ink) / 255f, android.graphics.Color.blue(ink) / 255f)
                paint.shader = rs
                c.drawRect(dst, paint)
                true
            }

            override fun globeClouds(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, cx: Float, cy: Float, r: Float, drift: Float) = guarded {
                val rs = shader(MotionKind.EARTH_CLOUDS, bmp, dst, t) ?: return@guarded false
                rs.setFloatUniform("iGlobe", cx, cy, r)
                rs.setFloatUniform("iDrift", drift)
                paint.shader = rs
                c.drawRect(cx - r, cy - r, cx + r, cy + r, paint)
                true
            }
        }
    }
}
