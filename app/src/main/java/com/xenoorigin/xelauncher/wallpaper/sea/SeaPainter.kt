package com.xenoorigin.xelauncher.wallpaper.sea

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.settings.AsciiColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The painted layers of one wallpaper at one size, made once by [SeaPainter.layers] and then drawn as often as
 * needed by [SeaPainter.drawFrame]. Everything is laid out in "design pixels": the short side of the screen is
 * 390 of them (a phone width on the website), so the website's numbers carry over unchanged.
 */
class SeaLayers internal constructor(
    val w: Int,
    val h: Int,
    val scene: SeaScene,
    internal val unit: Float,
    internal val dw: Float,
    internal val dh: Float,
    internal val horizon: Float,
    internal val sky: Bitmap?,
    /** Clouds in three banks at different depths: far at the horizon (slow), the middle bank, high and near (fast). */
    val banks: List<SeaBank>,
    internal val rows: List<SeaRow>,
    internal val ship: SeaShip?,
    /** x, y, speed, kind for each rain drop (four floats each). */
    internal val drops: FloatArray,
    /** x, y, twinkle speed, kind for each star (night only). */
    internal val stars: FloatArray,
    /** Shared with every twin: drawing and recycling take turns, and nothing is drawn once recycled. */
    internal val guard: SeaGuard = SeaGuard(),
) {
    internal val bmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    internal val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    internal val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.LEFT }
    internal val dst = RectF()

    /** The water's characters as one picture, for the screen at 60 a second (see [SeaPainter.drawFrame]). */
    internal var water: Bitmap? = null
    /** The water's body characters (the crests are in [water]); both kept as coverage only, inked when drawn. */
    internal var waterBody: Bitmap? = null
    internal val inkPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    internal var waterT = Float.NaN
    internal var waterTint: AsciiTint? = null
    /** For tests: how many times the cached water was drawn again. */
    internal var waterRedraws = 0

    /** The same layers with their own pens, for drawing on another thread at the same time. Never recycle a twin. */
    internal fun twin() = SeaLayers(w, h, scene, unit, dw, dh, horizon, sky, banks, rows, ship, drops, stars, guard)

    /** Frees the bitmaps; the layers can't be drawn afterwards. */
    fun recycle() = synchronized(guard) {
        guard.recycled = true
        water?.recycle(); water = null; waterBody?.recycle(); waterBody = null
        sky?.recycle(); banks.forEach { it.bitmap.recycle() }; rows.forEach { it.bmp.recycle() }; ship?.bmp?.recycle()
    }
}

/**
 * A bank of clouds painted twice side by side (so it loops), [top] and [height] in design pixels, drifting left at
 * [speed] design pixels a second.
 */
data class SeaBank(val bitmap: Bitmap, val top: Float, val speed: Float, val height: Float = 120f)

/** Whether a sea's bitmaps have been freed; also the lock drawing and freeing share. */
class SeaGuard internal constructor() { @Volatile internal var recycled = false }

internal class SeaRow(
    val bmp: Bitmap, val top: Float, val h: Float, val bob: Float, val bobPeriod: Float, val bobPhase: Float,
    val drift: Float, val reverse: Boolean,
)

internal class SeaShip(val bmp: Bitmap, val cx: Float, val top: Float, val width: Float, val height: Float, val afterRow: Int)

/**
 * The website's painted sea (website/sea.js), ported to android.graphics. The same seed gives the same
 * picture every time. [drawFrame] at t = 0 is the still picture; larger t rolls the waves, rocks the ship
 * and lets the rain fall, the way the website's CSS animations do.
 */
object SeaPainter {
    private const val DESIGN = 390f
    /** Painted pixels per design pixel: the screen's own density (1 painted pixel = 1 screen pixel), up to 3.5. */
    internal const val MAX_PK = 3.5f
    private const val WAVE = " .,-~:=+*#%"
    private const val CLOUD_RAMP = " .:-=+*#%"

    private class Pal(
        val skyTop: IntArray, val skyMid: IntArray, val skyLow: IntArray,
        val cloud: IntArray, val cloudShade: IntArray, val cloudInk: IntArray,
        val farCrest: IntArray, val farBody: IntArray, val nearCrest: IntArray, val nearBody: IntArray,
        val deep: IntArray,
    )

    private val DUSK = Pal(
        intArrayOf(184, 180, 203), intArrayOf(211, 201, 209), intArrayOf(233, 214, 190),
        intArrayOf(240, 224, 196), intArrayOf(196, 176, 168), intArrayOf(150, 128, 138),
        intArrayOf(160, 170, 192), intArrayOf(104, 118, 146), intArrayOf(220, 226, 224), intArrayOf(80, 100, 116),
        intArrayOf(0xFF77839F.toInt(), 0xFF4B5A70.toInt(), 0xFF2A2F3C.toInt()),
    )
    private val STORM = Pal(
        intArrayOf(96, 99, 117), intArrayOf(128, 130, 144), intArrayOf(158, 158, 166),
        intArrayOf(168, 168, 178), intArrayOf(96, 98, 112), intArrayOf(64, 66, 80),
        intArrayOf(138, 146, 162), intArrayOf(78, 88, 106), intArrayOf(228, 232, 234), intArrayOf(44, 56, 70),
        intArrayOf(0xFF5C6478.toInt(), 0xFF36404F.toInt(), 0xFF1C2028.toInt()),
    )

    private class Rnd(private var s: Long) {
        fun f(): Float { s = (s * 16807) % 2147483647; return ((s - 1).toDouble() / 2147483646.0).toFloat() }
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun mix(a: IntArray, b: IntArray, t: Float) = IntArray(3) { (a[it] + (b[it] - a[it]) * t).roundToInt().coerceIn(0, 255) }
    private fun rgb(c: IntArray, a: Float = 1f) = Color.argb((a.coerceIn(0f, 1f) * 255).roundToInt(), c[0], c[1], c[2])

    /** Painted pixels per screen pixel of each layer as it is drawn (for tests: about 1 = sharp). */
    internal fun density(l: SeaLayers): Map<String, Float> {
        val m = LinkedHashMap<String, Float>()
        val screen = { designW: Float -> designW * l.unit }
        l.sky?.let { m["sky"] = it.width / screen(l.dw) }
        l.banks.forEachIndexed { i, b -> m["bank$i"] = b.bitmap.width / screen(l.dw) }
        l.rows.forEachIndexed { i, r -> m["row$i"] = r.bmp.width / screen(l.dw) }
        l.ship?.let { m["ship"] = it.bmp.width / screen(it.width) }
        l.water?.let { m["water"] = it.width / screen(l.dw) }
        l.waterBody?.let { m["waterBody"] = it.width / screen(l.dw) }
        return m
    }

    /** A still picture of [scene] at [w]×[h] pixels. */
    fun still(ctx: Context, scene: SeaScene, w: Int, h: Int, ascii: AsciiTint): Bitmap {
        val l = layers(ctx, scene, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawFrame(Canvas(out), l, 0f, ascii)
        l.recycle()
        return out
    }

    /** Paints every layer of [scene] for a [w]×[h] screen. Slow (tens of ms): call it off the main thread. */
    fun layers(ctx: Context, scene: SeaScene, w: Int, h: Int): SeaLayers {
        val unit = min(w, h) / DESIGN
        val dw = w / unit
        val dh = h / unit
        val pk = min(unit, MAX_PK)
        val rnd = Rnd(if (scene == SeaScene.STORM) 13 else 7)
        val horizon = (dh * .42f).roundToInt().toFloat()
        if (scene == SeaScene.NIGHT) {
            val n = (dw * dh / 2600f).roundToInt().coerceAtLeast(40)
            val stars = FloatArray(n * 4)
            for (i in 0 until n) {
                stars[i * 4] = rnd.f() * dw; stars[i * 4 + 1] = rnd.f().pow(1.3f) * horizon * .94f
                stars[i * 4 + 2] = .6f + rnd.f(); stars[i * 4 + 3] = rnd.f()
            }
            return SeaLayers(w, h, scene, unit, dw, dh, horizon, null, emptyList(), emptyList(), null, FloatArray(0), stars)
        }
        val pal = if (scene == SeaScene.STORM) STORM else DUSK
        val storm = scene == SeaScene.STORM

        // the sky is opaque: 16 bits a pixel, its gradient dithered
        val sky = Bitmap.createBitmap((dw * pk).roundToInt(), ((horizon + 4) * pk).roundToInt(), Bitmap.Config.RGB_565)
        Canvas(sky).apply { scale(pk, pk); paintSky(this, dw, horizon, pal, rnd, storm, pk) }

        val banks = cloudBanks(dw, horizon, pal, rnd, pk, storm)

        val rows = ArrayList<SeaRow>()
        var ship: SeaShip? = null
        val count = 12
        for (i in 0 until count) {
            val z = ((i + if (i > 0) (rnd.f() - .5f) * .5f else 0f) / (count - 1)).coerceIn(0f, 1f)
            val top = horizon + (dh - horizon) * z.pow(1.5f) * .92f - 6
            val amp = lerp(3f, max(36f, dh * .07f), z.pow(1.4f)) * if (storm) 1.35f else 1f
            val (bmp, rh, base) = paintRow(dw, amp, z, pal, rnd, pk)
            rows += SeaRow(
                bmp, top - base + amp * .4f, rh, amp * .55f + 1.5f, lerp(5.5f, 3.2f, z) + rnd.f() * 1.2f, rnd.f() * 6f,
                lerp(if (storm) 50f else 80f, if (storm) 14f else 20f, z), i % 2 == 1,
            )
            val shipRow = if (storm) 0 else 1
            if (i == shipRow) {
                val sw = if (storm) min(dw * .22f, dh * .14f) else min(min(dw * .5f, 440f), dh * .42f)
                val cx = dw * if (storm) .28f else .55f
                ship = SeaShip(shipBitmap(ctx, sw * min(unit, MAX_PK), storm), cx, top - sw * .655f + amp * .5f, sw, sw * 400f / 520f, i)
            }
        }
        val drops = run {
            val n = (dw / if (storm) 3.2f else 7f).roundToInt()
            val zone = if (storm) dh else horizon
            FloatArray(n * 4).also { d ->
                for (i in 0 until n) { d[i * 4] = rnd.f() * dw; d[i * 4 + 1] = rnd.f() * zone; d[i * 4 + 2] = (if (storm) 110f else 40f) + rnd.f() * 70f; d[i * 4 + 3] = rnd.f() }
            }
        }
        return SeaLayers(w, h, scene, unit, dw, dh, horizon, sky, banks, rows, ship, drops, FloatArray(0))
    }

    /**
     * Draws the wallpaper at time [t] seconds onto [c], which covers [SeaLayers.w]×[SeaLayers.h] pixels. With
     * [motion] (the screen, Android 13+) the waves and clouds move on the GPU; without it, as painted.
     */
    fun drawFrame(
        c: Canvas, l: SeaLayers, t: Float, ascii: AsciiTint, motion: com.xenoorigin.xelauncher.wallpaper.gpu.MotionDraw? = null,
        /**
         * Draw the water's characters from a picture made again about 15 times a second, instead of hundreds of
         * characters every frame (the screen, at 60 a second; not for twins drawn on other threads).
         */
        cacheText: Boolean = false,
    ) {
        c.save()
        c.scale(l.unit, l.unit)
        if (l.scene == SeaScene.NIGHT) drawNight(c, l, t, ascii, cacheText) else drawSea(c, l, t, ascii, motion, cacheText)
        c.restore()
    }

    /**
     * Draws the sea at time [t] into [dst], a small copy of the whole picture for Liquid Glass to bend, so the glass
     * shows the waves and the ship where they are now. A touch brighter, like Clear glass. [l] should be a
     * [SeaLayers.twin] when the main thread is drawing the same layers.
     */
    fun drawGlassFrame(dst: Bitmap, l: SeaLayers, t: Float, ascii: AsciiTint) = synchronized(l.guard) {
        // drawn off the main thread, so the sea may have been put away meanwhile
        if (l.guard.recycled) return@synchronized
        val c = Canvas(dst)
        c.scale(dst.width / l.w.toFloat(), dst.height / l.h.toFloat())
        drawFrame(c, l, t, ascii)
        c.drawColor(Color.argb(10, 255, 255, 255))
    }

    // ---- frame ----

    private fun drawSea(c: Canvas, l: SeaLayers, t: Float, tint: AsciiTint, motion: com.xenoorigin.xelauncher.wallpaper.gpu.MotionDraw?, cacheText: Boolean) {
        val storm = l.scene == SeaScene.STORM
        val pal = if (storm) STORM else DUSK
        // under everything: the open sea, so no row edge ever shows a gap
        l.fill.shader = LinearGradient(0f, l.horizon, 0f, l.dh, pal.deep, floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, l.horizon - 1, l.dw, l.dh, l.fill)
        l.fill.shader = null
        l.sky?.let { l.dst.set(0f, 0f, l.dw, l.horizon + 4); c.drawBitmap(it, null, l.dst, l.bmp) }
        // far clouds first; each bank at its own pace, so the sky has depth
        for (b in l.banks) {
            val scroll = (t * b.speed / l.dw) % 1f
            l.dst.set(0f, b.top, l.dw, b.top + b.height)
            if (motion?.cloudBank(c, b.bitmap, l.dst, t, scroll, 1.5f) != true) {
                val x = -scroll * l.dw
                l.dst.set(x, b.top, x + l.dw, b.top + b.height); c.drawBitmap(b.bitmap, null, l.dst, l.bmp)
                l.dst.offset(l.dw, 0f); c.drawBitmap(b.bitmap, null, l.dst, l.bmp)
            }
        }
        if (!storm) drawRain(c, l, t, tint, l.horizon)
        l.rows.forEachIndexed { i, r ->
            val p = (t / r.drift) % 1f
            val x = if (r.reverse) -(1f - p) * l.dw else -p * l.dw
            val y = r.top - r.bob * cos(PI.toFloat() * t / r.bobPeriod + r.bobPhase)
            // two copies side by side; on the GPU the swell also rolls along the row (whole swells per copy, so the
            // copies join) and glints ride its crests
            val swell = l.dw / max(1f, (l.dw / (r.h * 1.7f)).roundToInt().toFloat())
            for (k in 0..1) {
                l.dst.set(x + k * l.dw, y, x + (k + 1) * l.dw, y + r.h)
                if (motion?.seaRow(c, r.bmp, l.dst, t, r.h * .05f, swell, 6.283f / r.bobPeriod, if (storm) .35f else .6f) != true) c.drawBitmap(r.bmp, null, l.dst, l.bmp)
            }
            val s = l.ship
            if (s != null && s.afterRow == i) drawShip(c, l, s, t)
        }
        // a gentle shade toward the bottom, so the dock and icons sit well
        l.fill.shader = LinearGradient(0f, l.dh * .55f, 0f, l.dh, Color.argb(0, 21, 19, 26), Color.argb(140, 21, 19, 26), Shader.TileMode.CLAMP)
        c.drawRect(0f, l.dh * .55f, l.dw, l.dh, l.fill)
        l.fill.shader = null
        water(c, l, t, tint, l.horizon - 4, l.dh, 9f, 22f, .9f * if (storm) .9f else 1f, masked = true, cacheText)
        if (storm) drawRain(c, l, t, tint, l.dh)
    }

    private fun drawShip(c: Canvas, l: SeaLayers, s: SeaShip, t: Float) {
        val k = s.width / 242f // the website's ship is about 242 px wide on a phone
        val rockT = (t / 4.4f) % 1f
        val ang = keyframe(rockT, floatArrayOf(0f, .3f, .55f, .8f, 1f), floatArrayOf(-3.2f, .6f, 2.8f, -.8f, -3.2f))
        val dy = keyframe(rockT, floatArrayOf(0f, .3f, .55f, .8f, 1f), floatArrayOf(-6f, 2f, 6f, 0f, -6f)) * k
        val dx = (-14f + 30f * (.5f - .5f * cos(2f * PI.toFloat() * t / 11f))) * k
        val left = s.cx - s.width / 2 + dx
        val top = s.top + dy
        c.save()
        c.rotate(ang, left + s.width * .5f, top + s.height * .88f)
        l.dst.set(left, top, left + s.width, top + s.height)
        c.drawBitmap(s.bmp, null, l.dst, l.bmp)
        c.restore()
    }

    /** Linear between keyframes with a smoothstep in each span, like CSS ease-in-out. */
    private fun keyframe(p: Float, at: FloatArray, v: FloatArray): Float {
        for (i in 0 until at.size - 1) if (p <= at[i + 1]) {
            val u = ((p - at[i]) / (at[i + 1] - at[i])).coerceIn(0f, 1f)
            return lerp(v[i], v[i + 1], u * u * (3 - 2 * u))
        }
        return v.last()
    }

    private fun drawRain(c: Canvas, l: SeaLayers, t: Float, tint: AsciiTint, zone: Float) {
        val storm = l.scene == SeaScene.STORM
        val col = colours(tint, l.scene).rain
        l.text.textSize = if (storm) 13f else 12f
        val d = l.drops
        var i = 0
        while (i < d.size) {
            val y = (d[i + 1] + t * d[i + 2]) % zone
            val x = ((d[i] - y * if (storm) .26f else .18f) % l.dw + l.dw) % l.dw
            val k = d[i + 3]
            val a = (if (storm) .25f + k * .35f else .22f + k * .3f) * min(1f, (zone - y) / 40f)
            l.text.color = rgb(col, a)
            c.drawText(if (k < .55f) "'" else if (k < .85f) "/" else ",", x, y + l.text.textSize * .8f, l.text)
            i += 4
        }
    }

    private class Ink(val crest: IntArray, val body: IntArray, val rain: IntArray, val star: IntArray)

    private fun colours(t: AsciiTint, scene: SeaScene): Ink {
        val storm = scene == SeaScene.STORM
        return when (t.mode) {
            AsciiColor.SKY -> Ink(intArrayOf(236, 228, 211), intArrayOf(157, 180, 200), if (storm) intArrayOf(220, 224, 232) else intArrayOf(92, 94, 128), intArrayOf(236, 228, 211))
            AsciiColor.MONO -> Ink(intArrayOf(232, 232, 232), intArrayOf(160, 160, 168), if (storm) intArrayOf(210, 210, 214) else intArrayOf(100, 100, 110), intArrayOf(232, 232, 232))
            AsciiColor.ACCENT -> {
                val a = intArrayOf(Color.red(t.accent), Color.green(t.accent), Color.blue(t.accent))
                val white = intArrayOf(255, 255, 255)
                Ink(mix(a, white, .55f), a, if (storm) mix(a, white, .3f) else mix(a, intArrayOf(0, 0, 0), .35f), mix(a, white, .6f))
            }
        }
    }

    /** Seconds between two drawings of the cached water (about 15 a second: slow water, easy on the main thread). */
    private const val WATER_FRAME = 1f / 15f

    /** The water's characters: straight onto [c], or from the cached picture, drawn again when it is due. */
    private fun water(c: Canvas, l: SeaLayers, t: Float, tint: AsciiTint, top: Float, bottom: Float, min: Float, max: Float, alpha: Float, masked: Boolean, cacheText: Boolean) {
        if (!cacheText) { waterText(c, l, t, tint, top, bottom, min, max, alpha, masked); return }
        val pk = min(l.unit, MAX_PK)
        val bw = (l.dw * pk).roundToInt().coerceAtLeast(1)
        val bh = ((bottom - top) * pk).roundToInt().coerceAtLeast(1)
        var crest = l.water
        var body = l.waterBody
        if (crest == null || body == null || crest.isRecycled || body.isRecycled || crest.width != bw || crest.height != bh) {
            crest?.recycle(); body?.recycle()
            // coverage only (1 byte a pixel): the two inks are put on when drawn
            crest = Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8)
            body = Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8)
            l.water = crest; l.waterBody = body; l.waterT = Float.NaN
        }
        if (l.waterT.isNaN() || abs(t - l.waterT) >= WATER_FRAME * .98f || l.waterTint != tint) {
            for ((b, only) in listOf(crest to 1, body to 2)) {
                b.eraseColor(Color.TRANSPARENT)
                val wc = Canvas(b)
                wc.scale(pk, pk); wc.translate(0f, -top)
                waterText(wc, l, t, tint, top, bottom, min, max, alpha, masked, only)
            }
            l.waterT = t; l.waterTint = tint; l.waterRedraws++
        }
        val ink = colours(tint, l.scene)
        l.dst.set(0f, top, l.dw, bottom)
        l.inkPaint.color = rgb(ink.body); c.drawBitmap(body, null, l.dst, l.inkPaint)
        l.inkPaint.color = rgb(ink.crest); c.drawBitmap(crest, null, l.dst, l.inkPaint)
    }

    /** Rows of characters that roll like the painted swell: far rows small, near rows large, crests heavier. */
    private fun waterText(
        c: Canvas, l: SeaLayers, t: Float, tint: AsciiTint, top: Float, bottom: Float, min: Float, max: Float, alpha: Float, masked: Boolean,
        /** 0: every character in its ink; 1: only the crests, 2: only the body, in white (coverage for the cache). */
        only: Int = 0,
    ) {
        val ink = colours(tint, l.scene)
        val white = intArrayOf(255, 255, 255)
        val h = bottom - top
        var y = 0f
        var r = 0
        while (y < h) {
            val z = y / h
            val size = lerp(min, max, z * z * .6f + z * .4f)
            val m = if (!masked) 1f else when {
                z < .1f -> z / .1f
                z < .62f -> 1f
                z < .94f -> lerp(1f, .3f, (z - .62f) / .32f)
                else -> .3f
            }
            l.text.textSize = size
            val cw = size * .62f
            val speed = lerp(4f, 22f, z)
            val shift = (t * speed) % cw
            var x = -shift
            while (x < l.dw) {
                val v = swell(x + t * speed, z, r, t)
                // the characters get heavier and brighter where the light falls on the water
                val lit = waterLight(l.scene, x / l.dw, z)
                val k = floor((v - .06f) * 1.12f * WAVE.length + lit * 1.6f).toInt().coerceIn(0, WAVE.length - 1)
                val crest = k >= WAVE.length - 3
                if (k > 0 && (only == 0 || (only == 1) == crest)) {
                    val la = .7f + .55f * lit
                    l.text.color = if (crest) rgb(if (only == 0) ink.crest else white, alpha * m * la * (.6f + z * .3f))
                    else rgb(if (only == 0) ink.body else white, alpha * m * la * (.3f + v * .45f))
                    c.drawText(WAVE, k, k + 1, x, top + y + size * .8f, l.text)
                }
                x += cw
            }
            y += size * 1.05f; r++
        }
    }

    /**
     * How much light falls on the water at [fx] across the screen (0..1) and [z] down from the horizon (0..1): a
     * path under the bright part of the sky, widening towards the viewer, plus the sheen near the horizon. 0..1.
     */
    internal fun waterLight(scene: SeaScene, fx: Float, z: Float): Float {
        val (cx, k) = when (scene) { SeaScene.DUSK -> .62f to 1f; SeaScene.STORM -> .38f to .6f; SeaScene.NIGHT -> .68f to .8f }
        val width = lerp(.08f, .34f, z)
        val path = kotlin.math.exp(-((fx - cx) / width).pow(2)) * lerp(1f, .45f, z)
        val sheen = (1 - z).pow(3) * .35f
        return ((path + sheen) * k).coerceIn(0f, 1f)
    }

    private fun swell(x: Float, z: Float, r: Int, t: Float): Float {
        val len = lerp(46f, 190f, z)
        return .5f + .38f * sin(x / len * 6.283f - t * lerp(.9f, 1.6f, z) + r * 1.9f) + .12f * sin(x / (len * .37f) + t * 2.1f + r * 3.3f)
    }

    private fun drawNight(c: Canvas, l: SeaLayers, t: Float, tint: AsciiTint, cacheText: Boolean) {
        val hz = l.horizon
        l.fill.shader = LinearGradient(0f, 0f, 0f, l.dh, intArrayOf(0xFF1E2233.toInt(), 0xFF3A3B52.toInt(), 0xFF141621.toInt()), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, l.dw, l.dh, l.fill)
        l.fill.shader = null
        val ink = colours(tint, l.scene)
        val fs = l.dw / 30f
        l.text.textSize = fs
        val s = l.stars
        var i = 0
        while (i < s.size) {
            val tw = .35f + .65f * abs(sin(t * s[i + 2] + i))
            val k = s[i + 3]
            l.text.color = rgb(ink.star, .25f + .6f * tw)
            c.drawText(if (k < .15f) "*" else if (k < .4f) "+" else ".", s[i], s[i + 1], l.text)
            i += 4
        }
        l.text.textSize = fs * 1.8f
        l.text.color = rgb(ink.star, .9f)
        c.drawText("( )", l.dw * .68f, hz * .3f, l.text)
        // the moon's path on the water
        l.text.textSize = fs
        for (row in 0 until 6) {
            l.text.color = rgb(ink.star, (.45f - row * .06f) * (.7f + .3f * sin(t * 1.3f + row)))
            c.drawText(if (row % 2 == 0) "~=~" else "-~-", l.dw * .68f + fs * .15f * sin(t + row), hz + fs * (1.6f + row * 1.3f), l.text)
        }
        l.text.color = rgb(ink.star, .35f)
        var x = 0f
        while (x < l.dw) { c.drawText("_", x, hz - fs * .2f, l.text); x += fs * .62f }
        water(c, l, t, tint, hz, l.dh, fs * .7f, fs * 1.6f, 1f, masked = false, cacheText)
    }

    // ---- painting (once) ----

    private fun paintSky(c: Canvas, w: Float, horizon: Float, pal: Pal, rnd: Rnd, storm: Boolean, pk: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, horizon, intArrayOf(rgb(pal.skyTop), rgb(pal.skyMid), rgb(pal.skyLow)), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, horizon + 4, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = .6f
        val streaks = (w * if (storm) 2.2f else .7f).toInt()
        for (i in 0 until streaks) {
            val x = rnd.f() * w; val y = rnd.f() * horizon * .8f; val len = 20 + rnd.f() * 90
            p.color = if (rnd.f() < .5f) Color.argb(if (storm) 46 else 26, 255, 255, 255) else Color.argb(if (storm) 40 else 18, 120, 112, 140)
            c.drawLine(x, y, x - len * if (storm) .12f else .04f, y + len, p)
        }
        // brush grain: short strokes in the sky's own colours, lighter and darker, along the light
        p.strokeCap = Paint.Cap.ROUND
        // (its own random numbers, so the clouds and waves stay the website's)
        val g = Rnd(97)
        repeat((w * horizon / 40f).toInt()) {
            val x = g.f() * w; val y = g.f() * horizon
            val f = y / horizon
            val base = if (f < .6f) mix(pal.skyTop, pal.skyMid, f / .6f) else mix(pal.skyMid, pal.skyLow, (f - .6f) / .4f)
            val k = if (g.f() < .5f) 1.06f else .94f
            p.color = rgb(IntArray(3) { (base[it] * k).roundToInt().coerceIn(0, 255) }, .18f + g.f() * .14f)
            p.strokeWidth = .5f + g.f() * 1.4f
            val len = 3 + g.f() * 10
            c.drawLine(x, y, x + len, y + len * (g.f() - .5f) * .25f, p)
        }
        // clouds high up, written over in characters
        val layer = Bitmap.createBitmap((w * pk).roundToInt(), (horizon * pk).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val lc = Canvas(layer).apply { scale(pk, pk) }
        if (storm) {
            var x = -30f
            while (x < w + 30) { puff(lc, x, horizon * (.1f + rnd.f() * .22f), 46 + rnd.f() * 40, pal.cloudShade, .85f, 30, rnd); x += 44 + rnd.f() * 40 }
            asciiCloud(layer, pk, if (w < 700) 9f else 11f, pal.cloudInk, null)
        } else {
            val pink = intArrayOf(242, 205, 198)
            puff(lc, w * .12f, horizon * .06f, w * .1f, pink, .7f, 60, rnd)
            puff(lc, w * .74f, horizon * .14f, w * .14f, pink, .7f, 60, rnd)
            asciiCloud(layer, pk, if (w < 700) 9f else 11f, intArrayOf(176, 132, 140), null)
        }
        c.drawBitmap(layer, null, RectF(0f, 0f, w, horizon), Paint(Paint.FILTER_BITMAP_FLAG))
        layer.recycle()
    }

    /** A cluster of soft puffs, lit from above, cut flat at [floor] when given. */
    private fun puff(c: Canvas, cx: Float, cy: Float, r: Float, col: IntArray, alpha: Float, n: Int, rnd: Rnd, floor: Float? = null) {
        c.save()
        if (floor != null) c.clipRect(cx - r * 4, cy - r * 4, cx + r * 4, floor)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val warm = intArrayOf(255, 250, 240)
        repeat(n) {
            val a = rnd.f() * PI.toFloat(); val d = sqrt(rnd.f()) * r
            val x = cx + cos(a) * d * 1.8f
            val y = cy - sin(a) * d * .55f + r * .15f
            val rr = r * (.18f + rnd.f() * .3f)
            val lit = (.35f + (1 - (y - (cy - r)) / (r * 1.6f)) * .45f).coerceAtLeast(0f)
            p.shader = RadialGradient(
                x - rr * .25f, y - rr * .35f, rr * 1.15f,
                intArrayOf(rgb(mix(col, warm, lit), alpha * .75f), rgb(col, alpha * .45f), rgb(col, 0f)), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawCircle(x, y, rr, p)
        }
        c.restore()
    }

    /**
     * Three banks of cloud: far and hazy along the horizon (slowest), the middle bank just above it, and a high bank
     * of loose clouds near the top (fastest, it is closest). Each is lit from above and warmer where the low sun
     * reaches it (dusk), and written over in characters like the website's clouds.
     */
    private fun cloudBanks(dw: Float, horizon: Float, pal: Pal, rnd: Rnd, pk: Float, storm: Boolean): List<SeaBank> {
        val cell = if (dw < 700) 8f else 10f
        // the new banks take their own random numbers, so the middle bank, the waves and the ship stay the website's
        val extra = Rnd(if (storm) 131 else 71)
        // one width each: the clouds are painted again one width either side, so two copies join without a seam
        fun bitmap(h: Float) = Bitmap.createBitmap((dw * pk).roundToInt(), (h * pk).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        // far: low, small and hazy (mixed with the sky near the horizon)
        val farH = 70f
        val far = bitmap(farH)
        val haze = Pal(pal.skyTop, pal.skyMid, pal.skyLow, mix(pal.cloud, pal.skyLow, .45f), mix(pal.cloudShade, pal.skyLow, .45f), pal.cloudInk,
            pal.farCrest, pal.farBody, pal.nearCrest, pal.nearBody, pal.deep)
        Canvas(far).apply { scale(pk, pk); paintCloudBank(this, dw, farH - 10, haze, extra, size = .75f, gap = .7f, band = false) }
        asciiCloud(far, pk, cell * .8f, mix(pal.cloudInk, pal.skyLow, .35f), farH - 16)
        // middle: the bank the seas always had
        val midH = 120f
        val mid = bitmap(midH)
        Canvas(mid).apply { scale(pk, pk); paintCloudBank(this, dw, midH - 22, pal, rnd) }
        asciiCloud(mid, pk, cell, pal.cloudInk, midH - 34)
        // high: loose clouds over our heads, floating (no flat base)
        val highH = 130f
        val high = bitmap(highH)
        Canvas(high).apply { scale(pk, pk); paintHighClouds(this, dw, highH, pal, extra, storm) }
        asciiCloud(high, pk, cell * 1.1f, pal.cloudInk, null)
        return listOf(
            // far: its tops peek over the middle bank, hazy with distance
            SeaBank(far, horizon - 120f - 4f, if (storm) 2.6f else 1.0f, farH),
            SeaBank(mid, horizon - midH + 22, if (storm) 4.2f else dw / 240f, midH),
            SeaBank(high, horizon * .16f, if (storm) 9f else 3.4f, highH),
        )
    }

    private fun paintHighClouds(c: Canvas, w: Float, h: Float, pal: Pal, rnd: Rnd, storm: Boolean) {
        val clusters = ArrayList<Pair<Float, Float>>()
        var x = rnd.f() * 60
        while (x < w) { clusters += x to (18 + rnd.f().pow(1.5f) * 34); x += (if (storm) 70f else 120f) + rnd.f() * 140 }
        // dusk light comes low from the horizon: the clouds' undersides glow warm, their tops stay cool
        val warm = if (storm) mix(pal.cloud, pal.cloudShade, .3f) else intArrayOf(246, 214, 200)
        for ((cx, r) in clusters) {
            val cy = h * (.35f + rnd.f() * .3f)
            // the same cloud (same random puffs) one width either side too, so the band loops
            for (off in floatArrayOf(-w, 0f, w)) {
                val seed = Rnd(((cx * 997 + r * 31).toLong() and 0x7fffffff) % 2147483646 + 1)
                puff(c, cx + off, cy + r * .25f, r * 1.2f, if (storm) pal.cloudShade else mix(pal.cloudShade, pal.skyMid, .3f), .4f, 16, seed)
                puff(c, cx + off, cy, r, pal.cloud, if (storm) .8f else .7f, 30, seed)
                puff(c, cx + off, cy + r * .35f, r * .8f, warm, .35f, 14, seed)
            }
        }
    }

    private fun paintCloudBank(c: Canvas, w: Float, base: Float, pal: Pal, rnd: Rnd, size: Float = 1f, gap: Float = 1f, band: Boolean = true) {
        val clusters = ArrayList<Pair<Float, Float>>()
        var x = 0f
        while (x < w) { clusters += x to (16 + rnd.f().pow(1.8f) * 60) * size; x += (50 + rnd.f() * 90) * gap }
        // each cluster with its own puffs, painted again one width either side so the bank loops without a seam
        for ((cx, h) in clusters) for (off in floatArrayOf(-w, 0f, w)) {
            val seed = Rnd(((cx * 997 + h * 31).toLong() and 0x7fffffff) % 2147483646 + 1)
            puff(c, cx + off, base - h * .3f, h * 1.1f, pal.cloudShade, .45f, 14, seed, base + 2)
            puff(c, cx + off, base - h * .62f, h, pal.cloud, .9f, 40, seed, base - 1)
        }
        if (!band) return
        val p = Paint().apply { shader = LinearGradient(0f, base - 10, 0f, base + 18, Color.argb(0, 150, 150, 182), Color.argb(230, 120, 128, 164), Shader.TileMode.CLAMP) }
        c.drawRect(0f, base - 10, w * 2, base + 20, p)
    }

    /**
     * Writes characters over the clouds already painted in [b]: denser cloud, heavier character. The grid divides
     * the width exactly, so a bank painted twice side by side still loops without a seam.
     */
    private fun asciiCloud(b: Bitmap, pk: Float, cell: Float, ink: IntArray, yMax: Float?) {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val cssW = w / pk
        val cols = (cssW / (cell * .62f)).roundToInt().coerceAtLeast(1)
        val cw = cssW / cols
        val ch = cell * 1.05f
        val lim = yMax ?: (h / pk)
        val c = Canvas(b).apply { scale(pk, pk) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = cell }
        var y = 0f
        while (y + ch <= lim) {
            for (col in 0 until cols) {
                val x = col * cw
                val sx = ((x + cw / 2) * pk).toInt().coerceIn(0, w - 1)
                val sy = ((y + ch / 2) * pk).toInt().coerceIn(0, h - 1)
                val a = Color.alpha(px[sy * w + sx]) / 255f
                if (a < .22f) continue
                val k = min(CLOUD_RAMP.length - 1, 1 + ((a - .22f) / .78f * (CLOUD_RAMP.length - 1)).toInt())
                p.color = rgb(ink, .3f + a * .45f)
                c.drawText(CLOUD_RAMP, k, k + 1, x, y + cell * .8f, p)
            }
            y += ch
        }
    }

    private class RowPaint(val bmp: Bitmap, val h: Float, val base: Float)
    private operator fun RowPaint.component1() = bmp
    private operator fun RowPaint.component2() = h
    private operator fun RowPaint.component3() = base

    /** One row of waves over twice the width, so it can roll without a seam. */
    private fun paintRow(w: Float, amp: Float, depth: Float, pal: Pal, rnd: Rnd, pk: Float): RowPaint {
        val h = amp * 2.6f + 40
        // one width only: the swell repeats every width (whole waves), and anything painted over the right edge is
        // painted again at the left, so two copies side by side join without a seam
        val bmp = Bitmap.createBitmap((w * pk).roundToInt(), (h * pk).roundToInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { scale(pk, pk) }
        val crest = mix(pal.farCrest, pal.nearCrest, depth)
        val body = mix(pal.farBody, pal.nearBody, depth)
        val n = max(2, (w / lerp(70f, 300f, depth)).roundToInt())
        val k0 = (PI * 2 / w).toFloat()
        val m = intArrayOf(n, (n * 1.7f).roundToInt().coerceAtLeast(1), (n * 2.6f).roundToInt(), (n * 4.3f).roundToInt())
        val wt = floatArrayOf(.55f, .25f, .14f, .06f)
        val ph = FloatArray(4) { rnd.f() * 6.283f }
        val q = 1 + floor(rnd.f() * 3).toInt()
        val qp = rnd.f() * 6.283f
        val base = amp * 1.3f
        fun sAt(x: Float): Float { var s = 0f; for (j in 0..3) s += wt[j] * sin(m[j] * k0 * x + ph[j]); return s }
        fun yAt(x: Float): Float = base - amp * 1.25f * (.62f + .38f * sin(q * k0 * x + qp)) * ((sAt(x) + 1) / 2).coerceAtLeast(0f).pow(2.2f)
        val path = Path().apply {
            moveTo(-2f, h)
            var x = -2f
            while (x <= w + 2) { lineTo(x, yAt(x)); x += 1f }
            lineTo(w + 2, h); close()
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, base - amp * 1.2f, 0f, h, intArrayOf(rgb(crest), rgb(mix(crest, body, .7f)), rgb(body)), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null
        c.save(); c.clipPath(path)
        // a mark at x, and again one width to the left when it runs over the right edge
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) { c.drawLine(x0, y0, x1, y1, p); if (maxOf(x0, x1) > w) c.drawLine(x0 - w, y0, x1 - w, y1, p) }
        fun rect(l: Float, t: Float, r: Float, b: Float) { c.drawRect(l, t, r, b, p); if (r > w) c.drawRect(l - w, t, r - w, b, p) }
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        val strokes = (w * (1.2f + depth * 1.5f) / 6).toInt()
        val foam = intArrayOf(240, 238, 228)
        repeat(strokes) {
            val x = rnd.f() * w
            val y0 = yAt(x)
            val y = y0 + rnd.f().pow(2) * (h - y0)
            val len = 4 + rnd.f() * lerp(10f, 34f, depth)
            val slope = (yAt(x + 2) - y0) / 2
            val near = y - y0 < amp * .35f
            p.color = if (near) rgb(foam, .18f + rnd.f() * .35f) else if (rnd.f() < .5f) rgb(mix(crest, body, .3f), .25f) else rgb(mix(body, intArrayOf(20, 24, 34), .4f), .25f)
            p.strokeWidth = lerp(.6f, 2.2f, depth) * (.5f + rnd.f())
            line(x, y, x + len, y + slope * len)
        }
        val shade = mix(body, intArrayOf(18, 22, 32), .5f)
        val cap = intArrayOf(248, 246, 238)
        var x = 0f
        while (x < w) {
            val y = yAt(x); val sv = sAt(x)
            if (sv > .35f) {
                p.style = Paint.Style.FILL; p.color = rgb(shade, .1f + rnd.f() * .12f)
                val top = y + amp * (.25f + rnd.f() * .3f)
                rect(x, top, x + 2.4f, top + lerp(1f, 4f, depth))
            }
            if (sv > .55f && rnd.f() < .7f) {
                p.style = Paint.Style.STROKE; p.color = rgb(cap, .35f + rnd.f() * .5f); p.strokeWidth = lerp(.5f, 1.8f, depth)
                val len = 2 + rnd.f() * lerp(4f, 16f, depth)
                line(x, y + rnd.f() * 2, x + len, yAt(x + len) + rnd.f() * amp * .15f)
            }
            x += 2
        }
        c.restore()
        return RowPaint(bmp, h, base)
    }

    private fun shipBitmap(ctx: Context, px: Float, storm: Boolean): Bitmap {
        val src = BitmapFactory.decodeResource(ctx.resources, R.drawable.sea_ship, BitmapFactory.Options().apply { inScaled = false })
        val w = px.roundToInt().coerceAtLeast(8)
        val h = (w * src.height.toFloat() / src.width).roundToInt().coerceAtLeast(6)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cm = ColorMatrix().apply { setSaturation(if (storm) .55f else .85f) }
        if (storm) cm.postConcat(ColorMatrix().apply { setScale(.7f, .72f, .78f, 1f) })
        Canvas(out).drawBitmap(src, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
        src.recycle()
        return out
    }
}
