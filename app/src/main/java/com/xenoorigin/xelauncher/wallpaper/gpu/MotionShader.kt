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

/** How a shader of type [S] is made for one painted bitmap, given its uniforms, and drawn (GPU on phones, fakes in tests). */
internal interface ShaderOps<S> {
    /** A compiled shader of [kind] with [bmp] bound as its `layer`; null when it can't be made. */
    fun make(kind: MotionKind, bmp: Bitmap): S?
    fun uniform(s: S, name: String, vararg v: Float)
    fun draw(c: Canvas, s: S, l: Float, t: Float, r: Float, b: Float)
}

/**
 * [MotionDraw] with one shader per painted bitmap (and kind), made the first time that bitmap is drawn and kept:
 * later frames only set uniforms, instead of binding a new bitmap shader for each of a sea's 15 layers every frame.
 */
internal class CachedMotionDraw<S : Any>(
    private val ops: ShaderOps<S>,
    private val broken: () -> Boolean = { false },
    private val onError: () -> Unit = {},
) : MotionDraw {
    private val cache = java.util.IdentityHashMap<Bitmap, java.util.EnumMap<MotionKind, S>>()

    /** For tests: how many bitmaps have a shader now. */
    internal val cached: Int get() = cache.size

    private fun shader(kind: MotionKind, bmp: Bitmap, dst: RectF, t: Float): S? {
        if (broken() || bmp.isRecycled) return null
        val byKind = cache[bmp] ?: java.util.EnumMap<MotionKind, S>(MotionKind::class.java).also {
            // a repainted wallpaper brings new bitmaps: forget the freed ones
            cache.keys.removeAll { b -> b.isRecycled }
            cache[bmp] = it
        }
        val s = byKind[kind] ?: (ops.make(kind, bmp) ?: return null).also { byKind[kind] = it }
        ops.uniform(s, "iTime", t)
        ops.uniform(s, "iResolution", bmp.width.toFloat(), bmp.height.toFloat())
        ops.uniform(s, "iRect", dst.left, dst.top, dst.width(), dst.height())
        return s
    }

    private inline fun guarded(block: () -> Boolean): Boolean = try {
        block()
    } catch (e: Throwable) {
        onError(); false
    }

    override fun seaRow(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, amp: Float, wavelength: Float, speed: Float, glint: Float) = guarded {
        val s = shader(MotionKind.SEA_WAVES, bmp, dst, t) ?: return@guarded false
        ops.uniform(s, "iWave", amp, wavelength, speed)
        ops.uniform(s, "iGlint", glint)
        ops.draw(c, s, dst.left, dst.top, dst.right, dst.bottom)
        true
    }

    override fun cloudBank(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, scroll: Float, billow: Float) = guarded {
        val s = shader(MotionKind.CLOUD_DRIFT, bmp, dst, t) ?: return@guarded false
        ops.uniform(s, "iDrift", scroll, billow)
        ops.draw(c, s, dst.left, dst.top, dst.right, dst.bottom)
        true
    }

    override fun stars(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, ink: Int) = guarded {
        val s = shader(MotionKind.STAR_TWINKLE, bmp, dst, t) ?: return@guarded false
        ops.uniform(s, "iInk", android.graphics.Color.red(ink) / 255f, android.graphics.Color.green(ink) / 255f, android.graphics.Color.blue(ink) / 255f)
        ops.draw(c, s, dst.left, dst.top, dst.right, dst.bottom)
        true
    }

    override fun globeClouds(c: Canvas, bmp: Bitmap, dst: RectF, t: Float, cx: Float, cy: Float, r: Float, drift: Float) = guarded {
        val s = shader(MotionKind.EARTH_CLOUDS, bmp, dst, t) ?: return@guarded false
        ops.uniform(s, "iGlobe", cx, cy, r)
        ops.uniform(s, "iDrift", drift)
        ops.draw(c, s, cx - r, cy - r, cx + r, cy + r)
        true
    }
}

/** The motion shaders: on Android 13+ when they compile; null everywhere else, and older phones never load them. */
object MotionShaders {
    /** For tests: whether anything that touches RuntimeShader was loaded in this process. */
    @Volatile var api33Touched = false
        internal set

    @Volatile private var state = 0 // 0 not tried, 1 ready, 2 unavailable or broken

    /** True when the GPU motion can run here (Android 13+ and every shader compiles). */
    fun available(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        if (state == 0) synchronized(this) { if (state == 0) state = if (MotionKind.entries.all { create(it) != null }) 1 else 2 }
        return state == 1
    }

    /** Compiles the shaders once, off the main thread, at start (so the first moving frame doesn't wait for it). */
    fun warmUp(): Boolean = available()

    /** For tests: whether the shaders were tried yet. */
    internal val tried: Boolean get() = state != 0

    /** A compiled shader (a RuntimeShader) for [kind]; null below Android 13 or when it doesn't compile. */
    fun create(kind: MotionKind): Any? = if (Build.VERSION.SDK_INT >= 33) Api33.compile(kind) else null

    /** One drawer of GPU motion for a layer, or null where there is none (then everything is drawn on the CPU). */
    fun draw(): MotionDraw? = if (Build.VERSION.SDK_INT >= 33 && available()) Api33.drawer() else null

    /** A shader threw while drawing: give up on GPU motion for this process (the launcher must not crash-loop). */
    internal fun markBroken() { state = 2 }

    /** Everything that touches RuntimeShader lives here, so older phones never load it. */
    @androidx.annotation.RequiresApi(33)
    private object Api33 {
        init { api33Touched = true }

        fun compile(kind: MotionKind): android.graphics.RuntimeShader? = runCatching { android.graphics.RuntimeShader(MotionAgsl.source(kind)) }.getOrNull()

        fun drawer(): MotionDraw = CachedMotionDraw(Ops(), { state == 2 }, { markBroken() })

        class Ops : ShaderOps<android.graphics.RuntimeShader> {
            private val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)

            override fun make(kind: MotionKind, bmp: Bitmap): android.graphics.RuntimeShader? {
                val rs = compile(kind) ?: return null
                val bs = android.graphics.BitmapShader(bmp, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
                bs.filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR
                rs.setInputShader("layer", bs)
                return rs
            }

            override fun uniform(s: android.graphics.RuntimeShader, name: String, vararg v: Float) = s.setFloatUniform(name, v)

            override fun draw(c: Canvas, s: android.graphics.RuntimeShader, l: Float, t: Float, r: Float, b: Float) {
                paint.shader = s
                c.drawRect(l, t, r, b, paint)
            }
        }
    }
}
