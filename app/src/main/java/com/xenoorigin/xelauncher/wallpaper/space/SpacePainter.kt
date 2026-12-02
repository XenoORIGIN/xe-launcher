package com.xenoorigin.xelauncher.wallpaper.space

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import com.xenoorigin.xelauncher.wallpaper.sea.SeaGuard
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How a painted piece is drawn each frame. */
internal enum class SpriteKind {
    /** As painted. */
    PAINT,
    /** White characters, coloured with the ASCII ink at draw time. */
    INK,
    /** White characters, coloured with the warm light of towns (and the sun's rays). */
    LIGHTS,
    /** Clouds over a globe: drift a little, clipped to the globe. */
    CLOUDS,
}

/** One painted bitmap and where it goes, in design pixels. [clipR] > 0 clips it to that circle. */
internal class Sprite(
    val bmp: Bitmap, val rect: RectF, val kind: SpriteKind,
    val clipX: Float = 0f, val clipY: Float = 0f, val clipR: Float = 0f,
)

/**
 * The painted layers of one space wallpaper at one size and one moment of the sky, made by [SpacePainter.layers]
 * and drawn as often as needed by [SpacePainter.drawFrame]. Laid out in design pixels like the seas: the short side
 * of the screen is 390 of them.
 */
class SpaceLayers internal constructor(
    val w: Int,
    val h: Int,
    val scene: SpaceScene,
    internal val unit: Float,
    internal val dw: Float,
    internal val dh: Float,
    internal val bg: Bitmap,
    internal val sprites: List<Sprite>,
    /** x, y, twinkle speed, kind for each star. */
    internal val stars: FloatArray,
    /** The same stars as white glyphs (phase in red, pace in green) for the GPU to twinkle; null without GPU motion. */
    internal val starBmp: Bitmap?,
    /** Orbit map only: the sun, the moon and the middle of the dial, in design pixels. */
    internal val sun: PointF?,
    internal val moon: PointF?,
    internal val centre: PointF?,
    /** Shared with every twin: drawing and recycling take turns, and nothing is drawn once recycled. */
    val guard: SeaGuard = SeaGuard(),
) {
    internal val bmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    internal val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    internal val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    internal val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    internal val dst = RectF()
    internal val clip = Path()
    internal var inkKey = 0L

    /** The same layers with their own pens, for drawing on another thread at the same time. Never recycle a twin. */
    internal fun twin() = SpaceLayers(w, h, scene, unit, dw, dh, bg, sprites, stars, starBmp, sun, moon, centre, guard)

    /** Frees the bitmaps; the layers can't be drawn afterwards. */
    fun recycle() = synchronized(guard) {
        guard.recycled = true
        bg.recycle(); starBmp?.recycle(); sprites.forEach { it.bmp.recycle() }
    }
}

/**
 * Xenion's space wallpapers, painted like the seas: soft painted light with ASCII written over it. Everything comes
 * from the real sky at one moment ([Astro]): where the sun lights Earth, where the towns are dark, the moon's phase
 * and the side it is lit from. [drawFrame] at t = 0 is the still picture; larger t lets the clouds drift and the
 * stars twinkle.
 */
object SpacePainter {
    private const val DESIGN = 390f

    /** Where Earth's middle sits on the Earth wallpaper (fraction of the height). */
    const val EARTH_CY = .5f
    private const val EARTH_R = .44f // of the width
    private const val MOON_CY = .34f
    private const val MOON_R = .34f // of the width
    private const val LIMB_TOP = .74f // of the height
    private const val ORBIT_CY = .45f
    private const val SUN_RING = .41f // of the width
    private const val MOON_RING = .25f

    private const val CLOUD_RAMP = " .:-=+*#%"
    private const val FOREST = ",;*+"
    private const val MOON_RAMP = " .:-=+*#%@"

    private class Rnd(private var s: Long) {
        fun f(): Float { s = (s * 16807) % 2147483647; return ((s - 1).toDouble() / 2147483646.0).toFloat() }
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }
    private fun argb(a: Float, r: Float, g: Float, b: Float) =
        Color.argb((a * 255).roundToInt().coerceIn(0, 255), r.roundToInt().coerceIn(0, 255), g.roundToInt().coerceIn(0, 255), b.roundToInt().coerceIn(0, 255))

    // ---- noise (seamless on the sphere: sampled at 3-D points) ----

    private fun hash(i: Int, j: Int, k: Int, seed: Int): Float {
        var h = i * 374761393 + j * 668265263 + k * 1274126177 + seed * 144665
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun vnoise(x: Float, y: Float, z: Float, seed: Int): Float {
        val xi = floor(x).toInt(); val yi = floor(y).toInt(); val zi = floor(z).toInt()
        val xf = x - xi; val yf = y - yi; val zf = z - zi
        val u = xf * xf * (3 - 2 * xf); val v = yf * yf * (3 - 2 * yf); val w = zf * zf * (3 - 2 * zf)
        fun h(a: Int, b: Int, c: Int) = hash(xi + a, yi + b, zi + c, seed)
        val x00 = lerp(h(0, 0, 0), h(1, 0, 0), u); val x10 = lerp(h(0, 1, 0), h(1, 1, 0), u)
        val x01 = lerp(h(0, 0, 1), h(1, 0, 1), u); val x11 = lerp(h(0, 1, 1), h(1, 1, 1), u)
        return lerp(lerp(x00, x10, v), lerp(x01, x11, v), w)
    }

    private fun fbm(x: Float, y: Float, z: Float, octaves: Int, seed: Int): Float {
        var a = .5f; var f = 1f; var s = 0f; var n = 0f
        for (o in 0 until octaves) { s += a * vnoise(x * f, y * f, z * f, seed + o * 31); n += a; a *= .5f; f *= 2.03f }
        return s / n
    }

    // ---- public ----

    /** A still picture of [scene] at [w]×[h] pixels, for the sky at [at] seen from [zone]. */
    fun still(ctx: Context, scene: SpaceScene, w: Int, h: Int, ascii: AsciiTint, at: Instant, zone: ZoneId): Bitmap {
        // a still picture is drawn on the CPU: no GPU star layer
        val l = layers(ctx, scene, w, h, at, zone, gpu = false)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawFrame(Canvas(out), l, 0f, ascii)
        l.recycle()
        return out
    }

    /** The big moon's disc on the Moon wallpaper, in pixels of a [w]×[h] picture. */
    fun moonDisc(w: Int, h: Int): RectF {
        val unit = min(w, h) / DESIGN
        val dw = w / unit; val dh = h / unit
        val r = dw * MOON_R; val cx = dw / 2; val cy = dh * MOON_CY
        return RectF((cx - r) * unit, (cy - r) * unit, (cx + r) * unit, (cy + r) * unit)
    }

    /** Orbit map: where the sun and the moon markers are, in pixels. */
    internal fun markerPositions(l: SpaceLayers): Pair<PointF, PointF> =
        PointF(l.sun!!.x * l.unit, l.sun.y * l.unit) to PointF(l.moon!!.x * l.unit, l.moon.y * l.unit)

    /** Orbit map: the middle of the dial (Earth), in pixels. */
    internal fun orbitCentre(l: SpaceLayers): PointF = PointF(l.centre!!.x * l.unit, l.centre.y * l.unit)

    /** Paints every layer of [scene] for a [w]×[h] screen and the sky at [at]. Slow: call it off the main thread. */
    fun layers(
        ctx: Context, scene: SpaceScene, w: Int, h: Int, at: Instant, zone: ZoneId,
        /** Also paint what the GPU motion needs (the star glyphs). */
        gpu: Boolean = gpuDefault(),
    ): SpaceLayers {
        val unit = min(w, h) / DESIGN
        val dw = w / unit
        val dh = h / unit
        val pkBg = min(unit, 1.5f)
        val pk = min(unit, 2f)
        val rnd = Rnd(when (scene) { SpaceScene.EARTH -> 23L; SpaceScene.MOON -> 29L; SpaceScene.ORBIT -> 31L })
        val place = placeFor(zone, at)
        val bg = paintBackground(dw, dh, pkBg, rnd, chart = scene == SpaceScene.ORBIT)
        val stars = starField(dw, dh, rnd)
        val sprites = ArrayList<Sprite>()
        var sunAt: PointF? = null; var moonAt: PointF? = null; var centre: PointF? = null
        when (scene) {
            SpaceScene.EARTH -> {
                val map = EarthMaps.load(ctx)
                val r = dw * EARTH_R; val cx = dw / 2; val cy = dh * EARTH_CY
                val sun = vec(Astro.subsolar(at))
                sprites += globe(map, place, sun, cx, cy, r, RectF(cx - r * 1.08f, cy - r * 1.08f, cx + r * 1.08f, cy + r * 1.08f), pk, rnd, lights = true)
                // the moon, small, high in the corner, at its real phase
                val mr = 15f; val mx = dw * .8f; val my = dh * .115f
                sprites += moon(mx, my, mr, Astro.moonElongationDeg(at), limbDir(Astro.moonBrightLimbDeg(at)), pk, rnd, glyphs = false)
            }
            SpaceScene.MOON -> {
                val r = dw * MOON_R; val cx = dw / 2; val cy = dh * MOON_CY
                sprites += moon(cx, cy, r, Astro.moonElongationDeg(at), limbDir(Astro.moonBrightLimbDeg(at)), pk, rnd, glyphs = true)
                // Earth below, its limb across the screen, the zone's city a little under the edge
                val map = EarthMaps.load(ctx)
                val er = dw * 1.3f; val top = dh * LIMB_TOP
                val ecx = dw / 2; val ecy = top + er
                val view = GeoPoint((place.lat - 58).coerceAtLeast(-89.0), place.lon)
                sprites += globe(map, view, vec(Astro.subsolar(at)), ecx, ecy, er, RectF(0f, top - 26f, dw, dh), pk, rnd, lights = true)
            }
            SpaceScene.ORBIT -> {
                val cx = dw / 2; val cy = dh * ORBIT_CY
                centre = PointF(cx, cy)
                val sunR = dw * SUN_RING; val moonR = dw * MOON_RING
                // a 24-hour dial: local solar noon at the top, midnight at the bottom, the sun going clockwise
                val sunA = Math.toRadians(Astro.localSunAngleDeg(at, place) - 90)
                val elong = Astro.moonElongationDeg(at)
                // the moon trails the sun across the sky by its elongation
                val moonA = sunA - Math.toRadians(elong)
                sunAt = PointF(cx + sunR * cos(sunA).toFloat(), cy + sunR * sin(sunA).toFloat())
                moonAt = PointF(cx + moonR * cos(moonA).toFloat(), cy + moonR * sin(moonA).toFloat())
                val toSun = PointF(sunAt.x - moonAt.x, sunAt.y - moonAt.y).also { val n = sqrt(it.x * it.x + it.y * it.y).coerceAtLeast(1e-3f); it.set(it.x / n, it.y / n) }
                sprites += dayNightRing(cx, cy, sunR, pk)
                sprites += chart(dw, dh, cx, cy, sunR, moonR, sunAt, moonAt, Astro.moonPhase(at), cityName(zone), pk)
                // Earth in the middle, lit from the sun marker's side
                val er = dw * .085f
                val sx = (sunAt.x - cx) / sunR; val sy = -(sunAt.y - cy) / sunR
                val sunView = floatArrayOf(sx * .97f, sy * .97f, .25f)
                val map = EarthMaps.load(ctx)
                sprites += globe(map, place, viewToWorld(place, sunView), cx, cy, er, RectF(cx - er * 1.2f, cy - er * 1.2f, cx + er * 1.2f, cy + er * 1.2f), pk, rnd, lights = false)
                sprites += moon(moonAt.x, moonAt.y, 10f, elong, toSun, pk, rnd, glyphs = false)
                sprites += sunMarker(sunAt.x, sunAt.y, pk)
            }
        }
        val starBmp = if (gpu) starGlyphs(dw, dh, pkBg, stars) else null
        return SpaceLayers(w, h, scene, unit, dw, dh, bg, sprites, stars, starBmp, sunAt, moonAt, centre)
    }

    /**
     * Draws the wallpaper at time [t] seconds onto [c], which covers [SpaceLayers.w]×[SpaceLayers.h] pixels. With
     * [motion] (the screen, Android 13+) the stars twinkle and the clouds turn on the GPU.
     */
    fun drawFrame(c: Canvas, l: SpaceLayers, t: Float, ascii: AsciiTint, motion: com.xenoorigin.xelauncher.wallpaper.gpu.MotionDraw? = null) {
        val ink = colours(ascii)
        c.save()
        c.scale(l.unit, l.unit)
        l.dst.set(0f, 0f, l.dw, l.dh)
        c.drawBitmap(l.bg, null, l.dst, l.bmp)
        val starsOnGpu = l.starBmp != null && motion?.stars(c, l.starBmp, l.dst, t, Color.rgb(ink.star[0], ink.star[1], ink.star[2])) == true
        if (!starsOnGpu) drawStars(c, l, t, ink)
        for (s in l.sprites) {
            when (s.kind) {
                SpriteKind.PAINT -> c.drawBitmap(s.bmp, null, s.rect, l.bmp)
                SpriteKind.INK, SpriteKind.LIGHTS -> {
                    val col = if (s.kind == SpriteKind.INK) ink.ink else ink.lights
                    l.ink.colorFilter = PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN)
                    c.drawBitmap(s.bmp, null, s.rect, l.ink)
                }
                SpriteKind.CLOUDS -> {
                    // the GPU turns the clouds with the globe; the CPU sways them
                    if (motion?.globeClouds(c, s.bmp, s.rect, t, s.clipX, s.clipY, s.clipR, .035f * sin(2f * PI.toFloat() * t / 120f)) == true) continue
                    c.save()
                    l.clip.reset(); l.clip.addCircle(s.clipX, s.clipY, s.clipR, Path.Direction.CW)
                    c.clipPath(l.clip)
                    // slow weather: the clouds sway east and west over the globe
                    val dx = s.clipR * .018f * sin(2f * PI.toFloat() * t / 120f)
                    val dy = s.clipR * .004f * sin(2f * PI.toFloat() * t / 75f + 1f)
                    l.dst.set(s.rect.left + dx, s.rect.top + dy, s.rect.right + dx, s.rect.bottom + dy)
                    c.drawBitmap(s.bmp, null, l.dst, l.bmp)
                    c.restore()
                }
            }
        }
        l.sun?.let { sun ->
            // the sun's glow breathes slowly
            val k = .82f + .18f * sin(2f * PI.toFloat() * t / 6f)
            l.fill.shader = RadialGradient(sun.x, sun.y, 46f, intArrayOf(argb(.32f * k, 255f, 196f, 110f), argb(0f, 255f, 160f, 80f)), null, Shader.TileMode.CLAMP)
            c.drawCircle(sun.x, sun.y, 46f, l.fill)
            l.fill.shader = null
        }
        c.restore()
    }

    /**
     * Draws the wallpaper at time [t] into [dst], a small copy for Liquid Glass to bend. A touch brighter, like Clear
     * glass. [l] should be a [SpaceLayers.twin] when the main thread is drawing the same layers.
     */
    fun drawGlassFrame(dst: Bitmap, l: SpaceLayers, t: Float, ascii: AsciiTint) = synchronized(l.guard) {
        if (l.guard.recycled) return@synchronized
        val c = Canvas(dst)
        c.scale(dst.width / l.w.toFloat(), dst.height / l.h.toFloat())
        drawFrame(c, l, t, ascii)
        c.drawColor(Color.argb(10, 255, 255, 255))
    }

    // ---- frame ----

    private class Ink(val ink: Int, val lights: Int, val star: IntArray)

    private fun colours(t: AsciiTint): Ink = when (t.mode) {
        AsciiColor.SKY -> Ink(Color.rgb(226, 222, 236), Color.rgb(255, 196, 118), intArrayOf(236, 228, 211))
        AsciiColor.MONO -> Ink(Color.rgb(222, 222, 226), Color.rgb(250, 222, 176), intArrayOf(232, 232, 232))
        AsciiColor.ACCENT -> {
            val r = Color.red(t.accent); val g = Color.green(t.accent); val b = Color.blue(t.accent)
            fun m(c: Int, to: Int, k: Float) = (c + (to - c) * k).roundToInt()
            Ink(Color.rgb(m(r, 255, .5f), m(g, 255, .5f), m(b, 255, .5f)), Color.rgb(m(r, 255, .35f), m(g, 214, .35f), m(b, 150, .35f)), intArrayOf(m(r, 255, .6f), m(g, 255, .6f), m(b, 255, .6f)))
        }
    }

    private fun drawStars(c: Canvas, l: SpaceLayers, t: Float, ink: Ink) {
        val s = l.stars
        l.text.textAlign = Paint.Align.CENTER
        var i = 0
        while (i < s.size) {
            val k = s[i + 3]
            val tw = .35f + .65f * abs(sin(t * s[i + 2] + i))
            l.text.textSize = if (k < .12f) 10f else if (k < .4f) 8.5f else 7.5f
            l.text.color = Color.argb(((.2f + .6f * tw) * (if (k < .4f) 1f else .7f) * 255).roundToInt(), ink.star[0], ink.star[1], ink.star[2])
            c.drawText(if (k < .12f) "*" else if (k < .4f) "+" else ".", s[i], s[i + 1], l.text)
            i += 4
        }
    }

    // ---- painting (once) ----

    /** Whether layers are painted for GPU motion unless told otherwise (a seam for tests). */
    internal var gpuDefault: () -> Boolean = { com.xenoorigin.xelauncher.wallpaper.gpu.MotionShaders.available() }

    /** For tests: how many GPU star layers were painted. */
    @Volatile internal var starLayersMade = 0

    /** The stars as white glyphs for the GPU: each one's twinkle phase in red, its pace in green. */
    private fun starGlyphs(dw: Float, dh: Float, pk: Float, s: FloatArray): Bitmap {
        starLayersMade++
        val b = Bitmap.createBitmap((dw * pk).roundToInt().coerceAtLeast(1), (dh * pk).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(pk, pk) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
        var i = 0
        while (i < s.size) {
            val k = s[i + 3]
            p.textSize = if (k < .12f) 10f else if (k < .4f) 8.5f else 7.5f
            val phase = ((i / 4) * .618f) % 1f
            val pace = ((s[i + 2] - .4f) / 1.4f).coerceIn(0f, 1f)
            p.color = Color.argb(((if (k < .4f) .8f else .56f) * 255).roundToInt(), (phase * 255).roundToInt(), (pace * 255).roundToInt(), 0)
            c.drawText(if (k < .12f) "*" else if (k < .4f) "+" else ".", s[i], s[i + 1], p)
            i += 4
        }
        return b
    }

    private fun starField(dw: Float, dh: Float, rnd: Rnd): FloatArray {
        val n = (dw * dh / 2300f).roundToInt().coerceAtLeast(40)
        return FloatArray(n * 4).also { s ->
            for (i in 0 until n) { s[i * 4] = rnd.f() * dw; s[i * 4 + 1] = rnd.f() * dh; s[i * 4 + 2] = .4f + rnd.f() * 1.4f; s[i * 4 + 3] = rnd.f() }
        }
    }

    /** Deep space: a dark painted gradient, a faint band of the Milky Way, dust of tiny stars; a chart grid for the map. */
    private fun paintBackground(dw: Float, dh: Float, pk: Float, rnd: Rnd, chart: Boolean): Bitmap {
        val b = Bitmap.createBitmap((dw * pk).roundToInt().coerceAtLeast(1), (dh * pk).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(pk, pk) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, dh, intArrayOf(0xFF0A0C17.toInt(), 0xFF141829.toInt(), 0xFF1B1D30.toInt(), 0xFF0C0E17.toInt()), floatArrayOf(0f, .45f, .7f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, dw, dh, p)
        p.shader = null
        // the Milky Way: soft puffs along a diagonal, lavender and dusty blue like the night sea
        val n = 70
        for (i in 0 until n) {
            val f = rnd.f()
            val x = lerp(-dw * .2f, dw * 1.2f, f) + (rnd.f() - .5f) * dw * .25f
            val y = lerp(dh * .05f, dh * .62f, f) + (rnd.f() - .5f) * dh * .12f
            val r = dw * (.08f + rnd.f() * .18f)
            val warm = rnd.f() < .35f
            p.shader = RadialGradient(x, y, r, intArrayOf(if (warm) argb(.07f, 150f, 120f, 160f) else argb(.07f, 96f, 112f, 168f), argb(0f, 60f, 70f, 120f)), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
        p.shader = null
        // star dust, painted
        val dust = (dw * dh / 260f).roundToInt()
        for (i in 0 until dust) {
            val x = rnd.f() * dw; val y = rnd.f() * dh
            p.color = argb(.12f + rnd.f().pow(3) * .55f, 220f, 222f, 240f)
            c.drawCircle(x, y, .25f + rnd.f().pow(4) * .6f, p)
        }
        // brush texture: faint strokes, like the seas' sky
        p.style = Paint.Style.STROKE; p.strokeWidth = .6f
        repeat((dw * .5f).toInt()) {
            val x = rnd.f() * dw; val y = rnd.f() * dh; val len = 20 + rnd.f() * 70
            p.color = if (rnd.f() < .5f) argb(.035f, 200f, 200f, 240f) else argb(.05f, 10f, 10f, 20f)
            c.drawLine(x, y, x + len * .9f, y + len * .25f, p)
        }
        if (chart) {
            p.strokeWidth = .5f
            p.color = argb(.05f, 180f, 190f, 230f)
            var x = dw / 2 % 30f
            while (x < dw) { c.drawLine(x, 0f, x, dh, p); x += 30f }
            var y = (dh * ORBIT_CY) % 30f
            while (y < dh) { c.drawLine(0f, y, dw, y, p); y += 30f }
        }
        return b
    }

    private fun vec(g: GeoPoint): FloatArray {
        val la = Math.toRadians(g.lat); val lo = Math.toRadians(g.lon)
        return floatArrayOf((cos(la) * cos(lo)).toFloat(), (cos(la) * sin(lo)).toFloat(), sin(la).toFloat())
    }

    /** East, north and towards-the-viewer unit vectors for a globe seen from straight above [c]. */
    private fun basis(c: GeoPoint): Array<FloatArray> {
        val la = Math.toRadians(c.lat); val lo = Math.toRadians(c.lon)
        val e = floatArrayOf((-sin(lo)).toFloat(), cos(lo).toFloat(), 0f)
        val n = floatArrayOf((-sin(la) * cos(lo)).toFloat(), (-sin(la) * sin(lo)).toFloat(), cos(la).toFloat())
        return arrayOf(e, n, vec(c))
    }

    private fun viewToWorld(c: GeoPoint, v: FloatArray): FloatArray {
        val (e, n, z) = basis(c)
        val out = FloatArray(3) { v[0] * e[it] + v[1] * n[it] + v[2] * z[it] }
        val len = sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
        return FloatArray(3) { out[it] / len }
    }

    /** Screen direction (y down) of a bright limb at position angle [chi] with north up and east on the left. */
    private fun limbDir(chi: Double): PointF {
        val a = Math.toRadians(chi)
        return PointF((-sin(a)).toFloat(), (-cos(a)).toFloat())
    }

    private fun cityName(zone: ZoneId): String = zone.id.substringAfterLast('/').replace('_', ' ')

    /** Land in a softened form, for shallow seas near coasts and dry inland plains (per process). */
    private class Terrain(val near: FloatArray, val inland: FloatArray, val w: Int, val h: Int)
    @Volatile private var terrain: Pair<EarthMap, Terrain>? = null

    private fun terrainOf(map: EarthMap): Terrain {
        terrain?.let { if (it.first === map) return it.second }
        val w = 512; val h = 256
        val sx = map.mw / w; val sy = map.mh / h
        val base = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0
            for (j in 0 until sy) for (i in 0 until sx) s += map.mask[(y * sy + j) * map.mw + x * sx + i]
            base[y * w + x] = s / (sx * sy).toFloat()
        }
        val near = blur(base, w, h, 3)
        val inland = blur(base, w, h, 10)
        return Terrain(near, inland, w, h).also { terrain = map to it }
    }

    private fun blur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        var a = src.copyOf(); val b = FloatArray(src.size)
        repeat(2) {
            for (y in 0 until h) { var s = 0f; for (i in -r..r) s += a[y * w + Math.floorMod(i, w)]; for (x in 0 until w) { b[y * w + x] = s / (2 * r + 1); s += a[y * w + Math.floorMod(x + r + 1, w)] - a[y * w + Math.floorMod(x - r, w)] } }
            for (x in 0 until w) { var s = 0f; for (i in -r..r) s += b[i.coerceIn(0, h - 1) * w + x]; for (y in 0 until h) { a[y * w + x] = s / (2 * r + 1); s += b[(y + r + 1).coerceIn(0, h - 1) * w + x] - b[(y - r).coerceIn(0, h - 1) * w + x] } }
        }
        return a
    }

    private fun sampleT(t: Terrain, arr: FloatArray, lat: Float, lon: Float): Float {
        val u = ((lon + 180f) / 360f).let { it - floor(it) } * t.w
        val v = ((90f - lat) / 180f * t.h).coerceIn(0f, t.h - 1f)
        val x0 = floor(u).toInt(); val y0 = floor(v).toInt().coerceIn(0, t.h - 1)
        val fx = u - x0; val fy = v - y0
        val x1 = (x0 + 1) % t.w; val y1 = (y0 + 1).coerceAtMost(t.h - 1)
        val xa = Math.floorMod(x0, t.w)
        return lerp(lerp(arr[y0 * t.w + xa], arr[y0 * t.w + x1], fx), lerp(arr[y1 * t.w + xa], arr[y1 * t.w + x1], fx), fy)
    }

    /** Land at [lat]/[lon] with the coast smoothed over one cell (0..1). */
    private fun landSoft(m: EarthMap, lat: Float, lon: Float): Float {
        val u = ((lon + 180f) / 360f).let { it - floor(it) } * m.mw - .5f
        val v = ((90f - lat) / 180f * m.mh - .5f).coerceIn(0f, m.mh - 1f)
        val x0 = floor(u).toInt(); val y0 = floor(v).toInt()
        val fx = u - x0; val fy = v - y0
        fun at(x: Int, y: Int) = m.mask[y.coerceIn(0, m.mh - 1) * m.mw + Math.floorMod(x, m.mw)].toFloat()
        return lerp(lerp(at(x0, y0), at(x0 + 1, y0), fx), lerp(at(x0, y0 + 1), at(x0 + 1, y0 + 1), fx), fy)
    }

    private fun box(lat: Float, lon: Float, la0: Float, la1: Float, lo0: Float, lo1: Float, soft: Float = 5f) =
        smooth(la0 - soft, la0 + soft, lat) * (1 - smooth(la1 - soft, la1 + soft, lat)) * smooth(lo0 - soft, lo0 + soft, lon) * (1 - smooth(lo1 - soft, lo1 + soft, lon))

    /** The colour of land seen in daylight (0..255 per channel into [out]). */
    private fun landColour(lat: Float, lon: Float, n: Float, inland: Float, out: FloatArray) {
        val al = abs(lat)
        // forest and grass by latitude
        var r: Float; var g: Float; var b: Float
        if (al < 14) { r = 52f; g = 86f; b = 48f } else if (al < 45) { r = lerp(70f, 92f, (al - 14) / 31); g = lerp(94f, 104f, (al - 14) / 31); b = 58f } else { r = 62f; g = 80f; b = 60f }
        // dry country: the great deserts, softly edged and broken by noise
        val dry = max(
            max(box(lat, lon, 14f, 34f, -17f, 60f), box(lat, lon, 22f, 32f, 44f, 72f) * .9f),
            max(max(box(lat, lon, 36f, 48f, 75f, 112f) * .8f, box(lat, lon, -32f, -18f, 114f, 146f) * .9f),
                max(max(box(lat, lon, -30f, -18f, 12f, 27f) * .7f, box(lat, lon, 24f, 40f, -118f, -104f) * .7f), box(lat, lon, -50f, -20f, -73f, -66f, 3f) * .5f)),
        ) * (.55f + .45f * inland) * (.7f + .6f * (n - .5f)).coerceIn(0f, 1f)
        r = lerp(r, 196f, dry); g = lerp(g, 164f, dry); b = lerp(b, 116f, dry)
        // tundra and ice
        val cold = smooth(55f, 70f, al)
        r = lerp(r, 120f, cold * .7f); g = lerp(g, 116f, cold * .7f); b = lerp(b, 104f, cold * .7f)
        val ice = max(smooth(-60f, -66f, lat), max(box(lat, lon, 60f, 84f, -73f, -12f, 3f), smooth(74f, 80f, lat)))
        r = lerp(r, 236f, ice); g = lerp(g, 240f, ice); b = lerp(b, 244f, ice)
        val k = .82f + .36f * n
        out[0] = r * k; out[1] = g * k; out[2] = b * k
    }

    /**
     * A globe of [r] design pixels centred at ([cx], [cy]), seen from straight above [view], lit by the sun at world
     * direction [sun]. Only the part inside [area] is painted. Returns the painted ground (with its atmosphere), the
     * ASCII written over it, the clouds, and the towns' lights.
     */
    private fun globe(map: EarthMap, view: GeoPoint, sun: FloatArray, cx: Float, cy: Float, r: Float, area: RectF, pk: Float, rnd: Rnd, lights: Boolean): List<Sprite> {
        val bw = (area.width() * pk).roundToInt().coerceAtLeast(1)
        val bh = (area.height() * pk).roundToInt().coerceAtLeast(1)
        val (e, nn, cz) = basis(view)
        val ter = terrainOf(map)
        val rp = r * pk
        val ox = (cx - area.left) * pk; val oy = (cy - area.top) * pk
        val ground = IntArray(bw * bh)
        val cloud = IntArray(bw * bh)
        val kind = ByteArray(bw * bh) // 0 space, 1 sea, 2 land
        val dayArr = FloatArray(bw * bh)
        val sv = floatArrayOf(dot(sun, e), dot(sun, nn), dot(sun, cz))
        val hv = floatArrayOf(sv[0], sv[1], sv[2] + 1f).also { val l = sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2]); for (i in 0..2) it[i] /= l }
        val atm = (7f / r).coerceIn(.012f, .07f)
        val col = FloatArray(3)
        val nrm = FloatArray(3)
        for (py in 0 until bh) {
            val yUp = -(py + .5f - oy) / rp
            for (px in 0 until bw) {
                val x = (px + .5f - ox) / rp
                val rho2 = x * x + yUp * yUp
                val i = py * bw + px
                val rho = sqrt(rho2)
                if (rho > 1f) {
                    // the atmosphere: a thin blue line, bright where the sun is behind it
                    if (rho < 1 + atm) {
                        val lx = x / rho; val ly = yUp / rho
                        val lit = smooth(-.3f, .35f, lx * sv[0] + ly * sv[1] + .2f * sv[2])
                        val a = (1 - (rho - 1) / atm).pow(2.2f) * (.12f + .78f * lit)
                        ground[i] = argb(a, lerp(70f, 140f, lit), lerp(110f, 190f, lit), 255f)
                    }
                    continue
                }
                val z = sqrt(max(0f, 1 - rho2))
                for (k in 0..2) nrm[k] = x * e[k] + yUp * nn[k] + z * cz[k]
                val lat = Math.toDegrees(asin(nrm[2].coerceIn(-1f, 1f).toDouble())).toFloat()
                val lon = Math.toDegrees(atan2(nrm[1].toDouble(), nrm[0].toDouble())).toFloat()
                val d = dot(nrm, sun)
                val day = smooth(-.1f, .14f, d)
                dayArr[i] = day
                val land = landSoft(map, lat, lon)
                val tone = fbm(nrm[0] * 6f, nrm[1] * 6f, nrm[2] * 6f, 4, 11)
                // sea: deep blue, lighter and greener over the shelves near coasts
                val near = sampleT(ter, ter.near, lat, lon)
                val shelf = smooth(.05f, .5f, near) * (1 - land)
                var r0 = lerp(20f, 38f, shelf) * (.9f + .2f * tone)
                var g0 = lerp(52f, 100f, shelf) * (.9f + .2f * tone)
                var b0 = lerp(100f, 132f, shelf) * (.9f + .2f * tone)
                val polar = smooth(70f, 82f, abs(lat)) * (1 - land) // sea ice
                r0 = lerp(r0, 214f, polar * .8f); g0 = lerp(g0, 224f, polar * .8f); b0 = lerp(b0, 232f, polar * .8f)
                if (land > 0f) {
                    landColour(lat, lon, tone, sampleT(ter, ter.inland, lat, lon), col)
                    r0 = lerp(r0, col[0], land); g0 = lerp(g0, col[1], land); b0 = lerp(b0, col[2], land)
                }
                kind[i] = if (land > .5f) 2 else 1
                // daylight, a warm band at the line between day and night, the sun's glint on open sea
                val lam = max(d, 0f)
                val lit = .12f + 1.08f * lam.pow(.6f)
                var dr = r0 * lit; var dg = g0 * lit; var db = b0 * lit
                // the warm line only on the lit edge, never as a brown band on the dark side
                val tw = exp(-((d - .03f) / .06f).pow(2)) * smooth(-.04f, .04f, d)
                dr += 110f * tw * .16f; dg += 50f * tw * .16f; db += 14f * tw * .16f
                val nh = (x * hv[0] + yUp * hv[1] + z * hv[2]).coerceAtLeast(0f)
                val sea = (1 - land) * (1 - polar)
                val spec = sea * (nh.pow(90f) * .9f + nh.pow(9f) * .1f) * smooth(0f, .2f, d)
                dr += 255f * spec; dg += 236f * spec; db += 204f * spec
                // haze near the rim on the day side
                val haze = (1 - z).pow(2.6f) * smooth(-.15f, .35f, d) * .6f
                dr = lerp(dr, 118f, haze); dg = lerp(dg, 166f, haze); db = lerp(db, 236f, haze)
                // night: dark ground, coasts faintly seen in starlight
                val nr = 7f + 10f * land; val ng = 10f + 11f * land; val nb = 24f + 8f * land
                val rimA = (rho * rp).let { (rp - it).coerceIn(0f, 1f) } // antialiased edge
                val rimAtm = 1 - rimA
                val fr = lerp(nr, dr, day); val fg = lerp(ng, dg, day); val fb = lerp(nb, db, day)
                ground[i] = if (rimA >= 1f) argb(1f, fr, fg, fb) else argb(1f, lerp(fr, 100f, rimAtm * .5f), lerp(fg, 150f, rimAtm * .5f), lerp(fb, 255f, rimAtm * .5f)).let { c -> (c and 0xFFFFFF) or ((rimA * 255).roundToInt() shl 24) }
                // clouds: swirling bands, more over the tropics' rain belt and the stormy middle latitudes
                val wx = fbm(nrm[0] * 2.2f + 5f, nrm[1] * 2.2f, nrm[2] * 2.2f, 3, 3) - .5f
                val wy = fbm(nrm[0] * 2.2f, nrm[1] * 2.2f + 7f, nrm[2] * 2.2f, 3, 5) - .5f
                val cn = fbm(nrm[0] * 3.1f + wx * 1.6f, nrm[1] * 3.1f + wy * 1.6f, nrm[2] * 4.2f + (wx - wy), 5, 21)
                val al = abs(lat)
                val band = .07f * exp(-(lat / 7f).pow(2)) - .06f * exp(-((al - 24f) / 7f).pow(2)) + .06f * exp(-((al - 55f) / 10f).pow(2))
                val dens = smooth(.5f, .72f, cn + band) * rimA
                if (dens > .01f) {
                    // lit clouds are white; towards the night they thin out instead of turning to grey mud
                    val litc = smooth(-.05f, .3f, d)
                    val ca = dens * lerp(.12f, .92f, litc)
                    cloud[i] = argb(ca, lerp(58f, 242f, litc) + 50f * tw, lerp(64f, 240f, litc) + 20f * tw, lerp(92f, 248f, litc))
                }
            }
        }
        val gb = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).apply { setPixels(ground, 0, bw, 0, 0, bw, bh) }
        val cb = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).apply { setPixels(cloud, 0, bw, 0, 0, bw, bh) }
        // town glow, painted warm under the lights
        val towns = ArrayList<FloatArray>() // x, y (design px, in area), size, alpha
        if (lights) {
            val gc = Canvas(gb).apply { scale(pk, pk) }
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            gc.save()
            gc.clipPath(Path().apply { addCircle(cx - area.left, cy - area.top, r, Path.Direction.CW) })
            for (city in map.cities) {
                val v = vec(GeoPoint(city.lat.toDouble(), city.lon.toDouble()))
                val z = dot(v, cz)
                if (z < .04f) continue
                val night = smooth(.03f, -.12f, dot(v, sun))
                if (night < .02f) continue
                val x = cx - area.left + dot(v, e) * r
                val y = cy - area.top - dot(v, nn) * r
                if (x < -4 || y < -4 || x > area.width() + 4 || y > area.height() + 4) continue
                val size = when (city.rank) { 1 -> 4.6f; 2 -> 3.2f; 3 -> 2.3f; else -> 1.7f } * sqrt(z) * (r / 170f).coerceIn(.6f, 1.6f)
                val a = night * when (city.rank) { 1 -> .5f; 2 -> .38f; 3 -> .28f; else -> .2f }
                p.shader = RadialGradient(x, y, size * 1.8f, intArrayOf(argb(a, 255f, 182f, 96f), argb(a * .35f, 240f, 130f, 60f), argb(0f, 200f, 100f, 40f)), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)
                gc.drawCircle(x, y, size * 1.8f, p)
                // the town itself: a tiny bright core
                p.shader = null
                p.color = argb(night * .8f, 255f, 226f, 170f)
                gc.drawCircle(x, y, (size * .16f).coerceIn(.25f, 1f), p)
                towns += floatArrayOf(x, y, size, night, city.rank.toFloat())
            }
            gc.restore()
        }
        brushStrokes(gb, pk, cx - area.left, cy - area.top, r, rnd, (r * r / 22f).toInt().coerceIn(60, 4000))
        val out = ArrayList<Sprite>()
        out += Sprite(gb, RectF(area), SpriteKind.PAINT)
        // ASCII over the day side: the sea in ripples, the land in heavier marks
        if (r > 40) out += Sprite(groundGlyphs(bw, bh, pk, ground, kind, dayArr, r), RectF(area), SpriteKind.INK)
        asciiOver(cb, pk, if (r > 40) 6.5f else 4f, intArrayOf(214, 222, 238), CLOUD_RAMP)
        out += Sprite(cb, RectF(area), SpriteKind.CLOUDS, cx, cy, r)
        if (lights && towns.isNotEmpty()) out += Sprite(townGlyphs(bw, bh, pk, towns), RectF(area), SpriteKind.LIGHTS)
        return out
    }

    private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    /** Short strokes in the colours already there, so the paint has a hand-made grain. Clipped to the disc. */
    private fun brushStrokes(b: Bitmap, pk: Float, cx: Float, cy: Float, r: Float, rnd: Rnd, n: Int) {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val c = Canvas(b).apply { scale(pk, pk) }
        c.clipPath(Path().apply { addCircle(cx, cy, r * .995f, Path.Direction.CW) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        repeat(n) {
            val a = rnd.f() * 2 * PI.toFloat(); val d = sqrt(rnd.f()) * r
            val x = cx + cos(a) * d; val y = cy + sin(a) * d
            val sx = (x * pk).toInt().coerceIn(0, w - 1); val sy = (y * pk).toInt().coerceIn(0, h - 1)
            val src = px[sy * w + sx]
            if (Color.alpha(src) < 200) return@repeat
            val k = .82f + rnd.f() * .36f
            p.color = argb(.22f + rnd.f() * .2f, Color.red(src) * k, Color.green(src) * k, Color.blue(src) * k)
            p.strokeWidth = (.5f + rnd.f() * 1.3f) * (r / 170f).coerceIn(.5f, 1.5f)
            // strokes follow the curve of the globe a little
            val tx = -(y - cy); val ty = x - cx
            val tl = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-3f)
            val len = (3f + rnd.f() * 9f) * (r / 170f).coerceIn(.5f, 1.5f)
            c.drawLine(x, y, x + tx / tl * len, y + ty / tl * len, p)
        }
    }

    /** White characters over the lit ground: ripples on the sea, marks on land, heavier where it is brighter. */
    private fun groundGlyphs(bw: Int, bh: Int, pk: Float, ground: IntArray, kind: ByteArray, day: FloatArray, r: Float): Bitmap {
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(pk, pk) }
        val cell = if (r > 120) 6.5f else 5f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = cell }
        val cw = cell * .62f; val ch = cell * 1.05f
        var y = 0f
        var row = 0
        while (y < bh / pk) {
            var x = if (row % 2 == 0) 0f else cw * .5f
            while (x < bw / pk) {
                val sx = ((x + cw / 2) * pk).toInt().coerceIn(0, bw - 1); val sy = ((y + ch / 2) * pk).toInt().coerceIn(0, bh - 1)
                val i = sy * bw + sx
                val k = kind[i].toInt()
                val d = day[i]
                if (k != 0 && d > .15f) {
                    val c0 = ground[i]
                    val lum = (.299f * Color.red(c0) + .587f * Color.green(c0) + .114f * Color.blue(c0)) / 255f
                    val rr = Color.red(c0); val gg = Color.green(c0); val bb = Color.blue(c0)
                    val jit = hash(sx, sy, row, 5)
                    val ch0 = if (k == 1) {
                        if (lum > .55f) '=' else if (jit < .45f) '~' else if (jit < .6f) '-' else ' '
                    } else if (rr > 200 && gg > 200 && bb > 200) {
                        if (jit < .6f) '=' else '-' // ice
                    } else if (gg >= rr) {
                        // forest and grass: scattered marks, heavier where it is darker green
                        if (jit > .62f) ' ' else FOREST[((1 - lum * 2.2f) * FOREST.length + (jit - .3f) * 3f).toInt().coerceIn(0, FOREST.length - 1)]
                    } else {
                        if (jit < .55f) '.' else if (jit < .8f) ':' else ' ' // dry country
                    }
                    if (ch0 != ' ') {
                        p.color = argb((if (k == 1) .14f else .2f) * d * (.6f + lum * .6f), 255f, 255f, 255f)
                        c.drawText(ch0.toString(), x, y + cell * .8f, p)
                    }
                }
                x += cw
            }
            y += ch; row++
        }
        return b
    }

    /** The towns at night as characters: the biggest heaviest (. : * #). */
    private fun townGlyphs(bw: Int, bh: Int, pk: Float, towns: List<FloatArray>): Bitmap {
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(pk, pk) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
        for (t in towns) {
            val rank = t[4].toInt()
            val ch = when (rank) { 1 -> "#"; 2 -> "*"; 3 -> ":"; else -> "." }
            p.textSize = when (rank) { 1 -> 7.5f; 2 -> 6.2f; 3 -> 5.2f; else -> 4.6f } * (t[2] / when (rank) { 1 -> 4.6f; 2 -> 3.2f; 3 -> 2.3f; else -> 1.7f }).coerceIn(.5f, 1.4f)
            p.color = argb(t[3] * when (rank) { 1 -> .95f; 2 -> .8f; 3 -> .6f; else -> .45f }, 255f, 255f, 255f)
            c.drawText(ch, t[0], t[1] + p.textSize * .32f, p)
        }
        return b
    }

    /** Characters written over what is already painted in [b], heavier where it is denser (like the seas' clouds). */
    private fun asciiOver(b: Bitmap, pk: Float, cell: Float, ink: IntArray, ramp: String) {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val cw = cell * .62f; val ch = cell * 1.05f
        val c = Canvas(b).apply { scale(pk, pk) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = cell }
        var y = 0f
        while (y + ch <= h / pk) {
            var x = 0f
            while (x + cw <= w / pk) {
                val sx = ((x + cw / 2) * pk).toInt().coerceIn(0, w - 1); val sy = ((y + ch / 2) * pk).toInt().coerceIn(0, h - 1)
                val c0 = px[sy * w + sx]
                val a = Color.alpha(c0) / 255f
                val lum = (.299f * Color.red(c0) + .587f * Color.green(c0) + .114f * Color.blue(c0)) / 255f
                if (a > .25f && lum > .35f) {
                    val k = min(ramp.length - 1, 1 + ((a - .25f) / .75f * (ramp.length - 1)).toInt())
                    p.color = argb((.22f + a * .4f) * lum, ink[0].toFloat(), ink[1].toFloat(), ink[2].toFloat())
                    c.drawText(ramp, k, k + 1, x, y + cell * .8f, p)
                }
                x += cw
            }
            y += ch
        }
    }

    /** The near side's seas (maria) in disc coordinates (x right, y up, radius 1): x, y, rx, ry, depth. */
    private val MARIA = floatArrayOf(
        -.55f, .12f, .27f, .46f, .9f, // Oceanus Procellarum
        -.28f, .5f, .25f, .18f, 1f, // Imbrium
        .16f, .44f, .14f, .13f, 1f, // Serenitatis
        .34f, .17f, .18f, .15f, 1f, // Tranquillitatis
        .72f, .3f, .1f, .09f, 1f, // Crisium
        .6f, -.12f, .12f, .16f, .9f, // Fecunditatis
        .41f, -.27f, .08f, .09f, .85f, // Nectaris
        -.2f, -.33f, .18f, .12f, .85f, // Nubium
        -.5f, -.38f, .09f, .09f, .9f, // Humorum
        .0f, .76f, .42f, .06f, .7f, // Frigoris
        .05f, .25f, .08f, .06f, .8f, // Vaporum
        -.08f, .02f, .07f, .06f, .6f, // Sinus Medii
    )

    /**
     * The moon, [r] design pixels at ([cx], [cy]), [elong] degrees east of the sun (0 new, 180 full), its lit side
     * towards [toSun] (screen direction, y down). Craters, seas, Tycho's rays; ASCII over it when [glyphs].
     */
    private fun moon(cx: Float, cy: Float, r: Float, elong: Double, toSun: PointF, pk: Float, rnd: Rnd, glyphs: Boolean): List<Sprite> {
        val m = r * .18f + 3f
        val area = RectF(cx - r - m, cy - r - m, cx + r + m, cy + r + m)
        val bw = (area.width() * pk).roundToInt().coerceAtLeast(1)
        val bh = bw
        val rp = r * pk
        val ox = (cx - area.left) * pk; val oy = (cy - area.top) * pk
        val e = Math.toRadians(elong)
        val lat = abs(sin(e)).toFloat()
        // sun direction in the view: across towards the bright limb, and from behind the moon at new, in front at full
        val sx = lat * toSun.x; val sy = -lat * toSun.y; val sz = (-cos(e)).toFloat()
        val px = IntArray(bw * bh)
        val craters = ArrayList<FloatArray>()
        // big named craters first, then many small ones
        craters += floatArrayOf(-.14f, -.72f, .055f, 1.6f) // Tycho
        craters += floatArrayOf(-.32f, .18f, .05f, 1.4f) // Copernicus
        craters += floatArrayOf(-.62f, .12f, .03f, 1.3f) // Kepler
        craters += floatArrayOf(-.82f, .38f, .03f, 1.2f) // Aristarchus
        repeat(if (r > 60) 110 else 16) {
            val a = rnd.f() * 2 * PI.toFloat(); val d = sqrt(rnd.f()) * .95f
            craters += floatArrayOf(cos(a) * d, sin(a) * d, .008f + rnd.f().pow(4) * .05f, .7f)
        }
        val lumArr = FloatArray(bw * bh)
        val albArr = FloatArray(bw * bh)
        for (py in 0 until bh) {
            val y = -(py + .5f - oy) / rp
            for (pxx in 0 until bw) {
                val x = (pxx + .5f - ox) / rp
                val rho2 = x * x + y * y
                val i = py * bw + pxx
                val rho = sqrt(rho2)
                if (rho > 1f) {
                    // a faint glow around the lit moon
                    val g = (1 - (rho - 1) / .18f).coerceIn(0f, 1f).pow(2) * .18f * (1 - sz) / 2
                    if (g > 0) px[i] = argb(g, 230f, 226f, 210f)
                    continue
                }
                val z = sqrt(max(0f, 1 - rho2))
                // albedo: bright highlands, dark seas with ragged shores, Tycho's rays
                val n = fbm(x * 5f + 3f, y * 5f, z * 5f, 4, 41)
                val shore = fbm(x * 11f, y * 11f + 4f, z * 11f, 3, 47)
                var alb = .82f + .16f * (n - .5f)
                // the seas' shores wander: their outlines are warped by noise before the test
                val wx = (fbm(x * 3f, y * 3f, z * 3f + 9f, 3, 51) - .5f) * .3f
                val wy = (fbm(x * 3f + 5f, y * 3f, z * 3f, 3, 53) - .5f) * .3f
                var sea = 0f
                var i5 = 0
                while (i5 < MARIA.size) {
                    val dx = (x + wx - MARIA[i5]) / MARIA[i5 + 2]; val dy = (y + wy - MARIA[i5 + 1]) / MARIA[i5 + 3]
                    val q = dx * dx + dy * dy + (shore - .5f) * .7f
                    sea = max(sea, MARIA[i5 + 4] * smooth(1.3f, .3f, q))
                    i5 += 5
                }
                alb -= sea * (.28f + .1f * (n - .5f))
                val tdx = x + .14f; val tdy = y + .72f
                val td = sqrt(tdx * tdx + tdy * tdy)
                val ang = atan2(tdy, tdx)
                val ray = vnoise(ang * 7f, td * 2f, 0f, 77).pow(3) * smooth(1.0f, .12f, td) * smooth(.04f, .14f, td)
                alb += .09f * ray
                alb = alb.coerceIn(.2f, 1f)
                // the line between day and night is rough: mountains catch the sun, craters keep the dark
                val mu0 = x * sx + y * sy + z * sz + (shore - .5f) * .05f
                val term = smooth(-.03f, .09f, mu0)
                val shade = max(mu0, 0f)
                val bright = alb * (.3f * shade + .85f * shade / (shade + z + .06f)) * term
                val earthshine = alb * .028f * (1 - term)
                val lum = (bright * 1.42f).coerceIn(0f, 1.02f)
                lumArr[i] = lum
                albArr[i] = alb
                val a = (rp - rho * rp).coerceIn(0f, 1f)
                px[i] = argb(a, 232f * lum + 140f * earthshine, 224f * lum + 150f * earthshine, 206f * lum + 190f * earthshine).let { c ->
                    if (a < 1f) c else c
                }
            }
        }
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).apply { setPixels(px, 0, bw, 0, 0, bw, bh) }
        val c = Canvas(b).apply { scale(pk, pk) }
        val mx = cx - area.left; val my = cy - area.top
        c.save()
        c.clipPath(Path().apply { addCircle(mx, my, r, Path.Direction.CW) })
        // craters: shadow on the wall nearest the sun, light on the far wall; only where the sun reaches
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val ux = toSun.x; val uy = toSun.y
        for (k in craters) {
            val kx = mx + k[0] * r; val ky = my - k[1] * r; val kr = k[2] * r
            if (kr < .6f) continue
            val kz = sqrt(max(0f, 1 - k[0] * k[0] - k[1] * k[1]))
            val mu = k[0] * sx + k[1] * sy + kz * sz
            val lit = smooth(-.02f, .12f, mu)
            if (lit <= .01f) continue
            val sq = .4f + .6f * kz // foreshortened towards the edge
            c.save(); c.translate(kx, ky)
            c.rotate(Math.toDegrees(atan2(ky - my, kx - mx).toDouble()).toFloat())
            c.scale(sq, 1f)
            c.rotate(-Math.toDegrees(atan2(ky - my, kx - mx).toDouble()).toFloat())
            val sl = 1f - lat * .3f
            // low sun (near the line between day and night) shows the relief most
            val relief = (.45f + .9f * (1 - smooth(.1f, .7f, mu))) * k[3]
            p.shader = RadialGradient(ux * kr * .25f * sl, uy * kr * .25f * sl, kr * .9f, intArrayOf(argb(.3f * lit * relief, 36f, 34f, 40f), argb(0f, 36f, 34f, 40f)), null, Shader.TileMode.CLAMP)
            c.drawCircle(ux * kr * .25f * sl, uy * kr * .25f * sl, kr * .9f, p)
            p.shader = RadialGradient(-ux * kr * .45f, -uy * kr * .45f, kr * .6f, intArrayOf(argb(.22f * lit * relief, 255f, 250f, 236f), argb(0f, 255f, 250f, 236f)), null, Shader.TileMode.CLAMP)
            c.drawCircle(-ux * kr * .45f, -uy * kr * .45f, kr * .6f, p)
            p.shader = null
            c.restore()
        }
        if (r > 30) {
            // young bright craters: little white specks, the most visible detail at full moon
            p.shader = null
            repeat(220) {
                val a = rnd.f() * 2 * PI.toFloat(); val d = sqrt(rnd.f()) * .97f
                val kx = cos(a) * d; val ky = sin(a) * d
                val kz = sqrt(max(0f, 1 - kx * kx - ky * ky))
                val mu = kx * sx + ky * sy + kz * sz
                val lit = smooth(0f, .15f, mu)
                if (lit <= .01f) return@repeat
                p.color = argb(lit * (.15f + rnd.f() * .35f), 255f, 252f, 240f)
                c.drawCircle(mx + kx * r, my - ky * r, (.25f + rnd.f().pow(3) * 1.4f) * (r / 130f), p)
            }
        }
        c.restore()
        if (r > 30) brushStrokes(b, pk, mx, my, r, rnd, (r * r / 14f).toInt().coerceIn(40, 3000))
        val out = arrayListOf(Sprite(b, area, SpriteKind.PAINT))
        if (glyphs) {
            val g = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val gc = Canvas(g).apply { scale(pk, pk) }
            val cell = 8.5f
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = cell }
            val cw = cell * .62f; val ch = cell * 1.05f
            val all = IntArray(bw * bh).also { b.getPixels(it, 0, bw, 0, 0, bw, bh) }
            var y = 0f
            var row = 0
            while (y < area.height()) {
                var x = if (row % 2 == 0) 0f else cw * .5f
                while (x < area.width()) {
                    val sxp = ((x + cw / 2) * pk).toInt().coerceIn(0, bw - 1); val syp = ((y + ch / 2) * pk).toInt().coerceIn(0, bh - 1)
                    val dxp = (x + cw / 2 - mx); val dyp = (y + ch / 2 - my)
                    if (dxp * dxp + dyp * dyp < r * r * .97f) {
                        val c0 = all[syp * bw + sxp]
                        val lum = (.299f * Color.red(c0) + .587f * Color.green(c0) + .114f * Color.blue(c0)) / 255f
                        if (lum > .12f) {
                            // heavier characters on the bright highlands, light ones on the seas; a little jitter so it isn't a grid
                            // the seas in light marks, the bright highlands in heavy ones
                            val jit = (hash(sxp, syp, 0, 9) - .5f) * 1.6f
                            val a0 = albArr[syp * bw + sxp]
                            val k = ((a0 - .42f) / .5f * (MOON_RAMP.length - 1) + jit).toInt().coerceIn(1, MOON_RAMP.length - 1)
                            tp.color = argb((.06f + lum * .2f) * (.6f + .4f * hash(sxp, syp, 1, 9)), 255f, 255f, 255f)
                            gc.drawText(MOON_RAMP, k, k + 1, x, y + cell * .8f, tp)
                        } else if (lumArr[syp * bw + sxp] < .05f && (sxp + syp) % 5 == 0) {
                            tp.color = argb(.07f, 255f, 255f, 255f)
                            gc.drawText(".", x, y + cell * .8f, tp)
                        }
                    }
                    x += cw
                }
                y += ch; row++
            }
            out += Sprite(g, area, SpriteKind.INK)
        }
        return out
    }

    /** The orbit map's chart: the two rings dashed, hour marks, labels — white, inked at draw time. */
    private fun chart(dw: Float, dh: Float, cx: Float, cy: Float, sunR: Float, moonR: Float, sun: PointF, moon: PointF, phase: MoonPhase, city: String, pk: Float): Sprite {
        val area = RectF(0f, cy - sunR - 40f, dw, cy + sunR + 52f)
        val b = Bitmap.createBitmap((area.width() * pk).roundToInt(), (area.height() * pk).roundToInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(pk, pk); translate(0f, -area.top) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = argb(.34f, 255f, 255f, 255f) }
        p.strokeWidth = .8f
        p.pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        c.drawCircle(cx, cy, sunR, p)
        p.pathEffect = DashPathEffect(floatArrayOf(2f, 4f), 0f)
        p.color = argb(.3f, 255f, 255f, 255f)
        c.drawCircle(cx, cy, moonR, p)
        p.pathEffect = null
        // a faint line from Earth to each of them
        p.color = argb(.14f, 255f, 255f, 255f); p.pathEffect = DashPathEffect(floatArrayOf(1f, 3f), 0f)
        c.drawLine(cx, cy, sun.x, sun.y, p); c.drawLine(cx, cy, moon.x, moon.y, p)
        p.pathEffect = null
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER; color = argb(.5f, 255f, 255f, 255f) }
        // hour ticks every hour, numbers every six
        for (hr in 0 until 24) {
            val a = Math.toRadians(hr * 15.0 - 270)
            val big = hr % 6 == 0
            t.textSize = if (big) 7f else 6f
            t.color = argb(if (big) .5f else .3f, 255f, 255f, 255f)
            val rr = sunR + 9f
            c.drawText(if (big) "+" else "·", cx + rr * cos(a).toFloat(), cy + rr * sin(a).toFloat() + 2.2f, t)
            val sunAt = atan2((sun.y - cy).toDouble(), (sun.x - cx).toDouble())
            val near = abs(((Math.toDegrees(a - sunAt) % 360) + 540) % 360 - 180) < 14
            if (big && !near) {
                t.textSize = 9f; t.color = argb(.55f, 255f, 255f, 255f)
                val r2 = sunR + 22f
                c.drawText(String.format(java.util.Locale.ROOT, "%02d", hr), cx + r2 * cos(a).toFloat(), cy + r2 * sin(a).toFloat() + 3f, t)
            }
        }
        t.textSize = 9f; t.color = argb(.7f, 255f, 255f, 255f)
        // the sun's name inside the ring, towards Earth, so it never sits on an hour number
        val sl = sqrt((cx - sun.x) * (cx - sun.x) + (cy - sun.y) * (cy - sun.y)).coerceAtLeast(1f)
        c.drawText("sun", sun.x + (cx - sun.x) / sl * 30f, sun.y + (cy - sun.y) / sl * 30f + 3f, t)
        c.drawText("moon ${(phase.illumination * 100).roundToInt()}%", moon.x, moon.y + 21f, t)
        t.color = argb(.55f, 255f, 255f, 255f); t.textSize = 8.5f
        c.drawText(city.lowercase(), cx, cy + dw * .085f + 16f, t)
        t.textSize = 8f; t.color = argb(.35f, 255f, 255f, 255f)
        c.drawText(if (phase.waxing) "waxing" else "waning", moon.x, moon.y + 31f, t)
        return Sprite(b, area, SpriteKind.INK)
    }

    /** The sun's ring washed warm over the day half (06 to 18 through noon) and cool over the night half. */
    private fun dayNightRing(cx: Float, cy: Float, r: Float, pk: Float): Sprite {
        val m = 8f
        val area = RectF(cx - r - m, cy - r - m, cx + r + m, cy + r + m)
        val n = (area.width() * pk).roundToInt()
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(pk, pk) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; strokeCap = Paint.Cap.ROUND }
        val o = RectF(m, m, m + 2 * r, m + 2 * r)
        p.shader = android.graphics.SweepGradient(r + m, r + m,
            intArrayOf(argb(.16f, 120f, 140f, 255f), argb(.2f, 255f, 170f, 110f), argb(.24f, 255f, 210f, 140f), argb(.2f, 255f, 170f, 110f), argb(.16f, 120f, 140f, 255f), argb(.16f, 120f, 140f, 255f)),
            floatArrayOf(0f, .02f, .25f, .48f, .5f, 1f))
        // sweep 0 is at 3 o'clock (18 h); rotate so the warm half sits over the top
        c.save(); c.rotate(180f, r + m, r + m)
        c.drawArc(o, 0f, 360f, false, p)
        c.restore()
        return Sprite(b, area, SpriteKind.PAINT)
    }

    /** The sun on the map: a painted glowing disc with rays written around it in characters. */
    private fun sunMarker(x: Float, y: Float, pk: Float): List<Sprite> {
        val s = 40f
        val area = RectF(x - s, y - s, x + s, y + s)
        val n = (area.width() * pk).roundToInt()
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(pk, pk) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(s, s, 24f, intArrayOf(argb(.6f, 255f, 210f, 140f), argb(0f, 255f, 170f, 90f)), null, Shader.TileMode.CLAMP)
        c.drawCircle(s, s, 24f, p)
        p.shader = RadialGradient(s - 2.5f, s - 2.5f, 10f, intArrayOf(argb(1f, 255f, 246f, 222f), argb(1f, 255f, 210f, 122f), argb(1f, 240f, 160f, 80f)), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(s, s, 9f, p)
        val g = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val gc = Canvas(g).apply { scale(pk, pk) }
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER; textSize = 8.5f }
        for (k in 0 until 12) {
            val a = k * PI / 6
            val rr = if (k % 2 == 0) 18f else 15.5f
            t.color = argb(if (k % 2 == 0) .85f else .55f, 255f, 255f, 255f)
            gc.drawText(if (k % 3 == 0) (if (k % 6 == 0) "|" else "-") else if (k % 2 == 0) "/" else "*", s + rr * cos(a).toFloat(), s + rr * sin(a).toFloat() + 2.4f, t)
        }
        return listOf(Sprite(b, area, SpriteKind.PAINT), Sprite(g, RectF(area), SpriteKind.LIGHTS))
    }
}
