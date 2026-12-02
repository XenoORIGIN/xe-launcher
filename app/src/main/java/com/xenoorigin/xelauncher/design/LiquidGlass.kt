package com.xenoorigin.xelauncher.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * What Liquid Glass shows through: a frosted copy of the wallpaper ([image]), where the wallpaper
 * currently sits ([parallaxPx]) and the size of the screen it covers ([screen]).
 * Lambdas so the draw phase, not composition, reads them.
 */
class GlassBackdrop(private val still: () -> ImageBitmap?, var parallaxPx: () -> Offset, var screen: () -> Size) {
    /** A copy of the moving sea as it is now (set by the sea on Home while it moves); null = use the still copy. */
    var live: ImageBitmap? by androidx.compose.runtime.mutableStateOf(null)

    /** What the glass bends: the moving sea while it moves, else the still copy of the wallpaper. */
    fun image(): ImageBitmap? = still()?.let { live ?: it }
}

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** True when the icon style is Liquid Glass: the dock, folders and widgets turn clear too. */
val LocalLiquidGlass = compositionLocalOf { false }

/** The part of the backdrop bitmap that lies behind [tile] (window pixels), using the wallpaper's own mapping. */
fun backdropSource(tile: Rect, bmp: IntSize, screen: Size, parallaxPx: Offset): Rect {
    val m = com.xenoorigin.xelauncher.home.wallMapping(bmp, screen, parallaxPx)
    return Rect((tile.left - m.offset.x) / m.scale, (tile.top - m.offset.y) / m.scale, (tile.right - m.offset.x) / m.scale, (tile.bottom - m.offset.y) / m.scale)
}

/** How much to darken glass over a backdrop this bright (0..1), so white symbols stay readable on pale wallpapers. */
fun glassDim(luminance: Float): Float { val k = ((luminance - .6f) / .4f).coerceIn(0f, 1f); return k * k * .20f + k * (1f - k) * .15f }

/** Brightness of each backdrop, kept as a coarse grid so a tile can look up what is behind it cheaply. */
private class LumGrid(val w: Int, val h: Int, val v: FloatArray) {
    fun average(r: Rect, bw: Int, bh: Int): Float {
        val x0 = (r.left / bw * w).toInt().coerceIn(0, w - 1); val x1 = (r.right / bw * w).toInt().coerceIn(x0, w - 1)
        val y0 = (r.top / bh * h).toInt().coerceIn(0, h - 1); val y1 = (r.bottom / bh * h).toInt().coerceIn(y0, h - 1)
        var t = 0f; var n = 0
        for (y in y0..y1) for (x in x0..x1) { t += v[y * w + x]; n++ }
        return t / n
    }
}
private val lumGrids = java.util.WeakHashMap<ImageBitmap, LumGrid>()
private fun lumGrid(img: ImageBitmap): LumGrid = synchronized(lumGrids) {
    lumGrids.getOrPut(img) {
        val w = 24; val h = (24f * img.height / img.width).toInt().coerceAtLeast(1)
        val small = android.graphics.Bitmap.createScaledBitmap(img.asAndroidBitmap(), w, h, true)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        LumGrid(w, h, FloatArray(w * h) { i -> val c = px[i]; (((c shr 16) and 255) * .299f + ((c shr 8) and 255) * .587f + (c and 255) * .114f) / 255f })
    }
}

/**
 * The outline a glass node draws, in its local px: a rounded rect with its own radius per corner (clockwise
 * from [corner] = top-left), optionally melted into a circle.
 */
data class GlassShapeSpec(
    val rect: Rect, val corner: Float, val bubble: Offset = Offset.Zero, val bubbleR: Float = 0f, val melt: Float = 0f,
    val tr: Float = corner, val br: Float = corner, val bl: Float = corner,
)

/**
 * Fills [out] (column-major 3×3) with the map from a local point to the wallpaper copy: [local] takes it to the
 * screen (any translation, scale, rotation or perspective of the layers above), then the wallpaper's mapping.
 */
internal fun glassHomography(local: androidx.compose.ui.graphics.Matrix, m: com.xenoorigin.xelauncher.home.WallMapping, out: FloatArray) {
    val v = local.values
    val ox = m.offset.x; val oy = m.offset.y; val k = m.scale
    // Screen point = (X / W, Y / W): X = v0·x + v4·y + v12, Y = v1·x + v5·y + v13, W = v3·x + v7·y + v15.
    out[0] = (v[0] - ox * v[3]) / k; out[1] = (v[1] - oy * v[3]) / k; out[2] = v[3]
    out[3] = (v[4] - ox * v[7]) / k; out[4] = (v[5] - oy * v[7]) / k; out[5] = v[7]
    out[6] = (v[12] - ox * v[15]) / k; out[7] = (v[13] - oy * v[15]) / k; out[8] = v[15]
}

/** Free-form outlines (the squircle) are drawn as a rounded rect and clipped to the real outline. */
fun glassClipsToOutline(o: Outline): Boolean = o is Outline.Generic

/** Direction the light comes from: top-left, swinging up to 40° as the phone tilts sideways. */
fun glassLight(tilt: Offset): Offset {
    val a = Math.toRadians((tilt.x.coerceIn(-1f, 1f) * 40f).toDouble())
    val x = -.6f; val y = -.8f
    val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
    return Offset(x * c - y * s, x * s + y * c)
}

/** The shader runs on Android 13+, on the GPU, outside battery-saver glass, and only with a wallpaper copy. */
fun glassUsesShader(sdk: Int, hardware: Boolean, lite: Boolean, hasCopy: Boolean): Boolean = sdk >= 33 && hardware && !lite && hasCopy

/** Makes the glass shader (a RuntimeShader); null where it can't exist or fails to compile. */
internal var glassShaderFactory: () -> Any? = { if (android.os.Build.VERSION.SDK_INT >= 33) GlassGpu.compile() else null }

private var sharedShader: Any? = null
private var shaderState = 0 // 0 not tried yet, 1 ready, 2 failed or broken: frosted glass from then on

/** The one glass shader of the process, compiled the first time it is needed (main thread only). */
internal fun glassShader(): Any? {
    if (shaderState == 0) {
        sharedShader = runCatching { glassShaderFactory() }.getOrNull()
        shaderState = if (sharedShader != null) 1 else 2
    }
    return if (shaderState == 1) sharedShader else null
}

/** The shader threw while drawing: never use it again in this process (the launcher must not crash-loop). */
internal fun markGlassShaderBroken() { shaderState = 2; sharedShader = null }

internal fun resetGlassShader() { shaderState = 0; sharedShader = null; if (android.os.Build.VERSION.SDK_INT >= 33) GlassGpu.unbind() }

/** Everything that touches RuntimeShader lives here, so older phones never load it. */
@androidx.annotation.RequiresApi(33)
private object GlassGpu {
    private var bound: ImageBitmap? = null

    fun compile(): Any? = runCatching { android.graphics.RuntimeShader(GlassAgsl.SOURCE) }.getOrNull()

    fun unbind() { bound = null }

    fun draw(
        shader: Any, paint: android.graphics.Paint, nc: android.graphics.Canvas, img: ImageBitmap, w: Float, h: Float,
        sp: GlassShapeSpec, toImg: FloatArray, band: Float, strength: Float, chroma: Float, light: Offset, film: Float, dim: Float, dp: Float,
    ) {
        val rs = shader as android.graphics.RuntimeShader
        if (bound !== img) {
            val bs = android.graphics.BitmapShader(img.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            bs.filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR
            rs.setInputShader("img", bs)
            bound = img
        }
        with(GlassUniformNames) {
            rs.setFloatUniform(RECT, sp.rect.center.x, sp.rect.center.y, sp.rect.width / 2f, sp.rect.height / 2f)
            rs.setFloatUniform(RADII, sp.corner, sp.tr, sp.br, sp.bl)
            rs.setFloatUniform(BUBBLE, sp.bubble.x, sp.bubble.y, sp.bubbleR)
            rs.setFloatUniform(MELT, sp.melt)
            rs.setFloatUniform(TO_IMG, toImg)
            rs.setFloatUniform(LENS, band, strength, chroma)
            rs.setFloatUniform(LIGHT, light.x, light.y)
            rs.setFloatUniform(TONE, film, dim, 1.2f)
            rs.setFloatUniform(DP, dp)
        }
        paint.shader = rs
        nc.drawRect(0f, 0f, w, h, paint)
    }
}

/** Test hooks: each glass draw (origin, layer scale, shader used) and each move that asked for a redraw. */
internal var glassDrawSpy: ((Offset, Float, Boolean) -> Unit)? = null
internal var glassInvalidateSpy: ((Offset) -> Unit)? = null

/**
 * Apple-style Clear Liquid Glass behind this element's content, bending the wallpaper that is really behind
 * it. Drawn every frame on the GPU from where the element is at that moment, so it stays exact while pages
 * swipe, the drawer slides and folders pop. Older phones get frosted glass from the same wallpaper copy.
 */
fun Modifier.liquidGlass(shape: Shape, film: Float = .03f): Modifier = glass(null, shape, film)

/** Glass in any [GlassShapeSpec] worked out from the element's size (the drawer's gooey bar). */
fun Modifier.glassShape(spec: (Size) -> GlassShapeSpec, film: Float = .03f): Modifier = glass(spec, null, film)

/**
 * Something an ancestor animates with a layer (the drawer sliding up, a folder popping): glass reads it while
 * drawing, so it redraws in the same frame the layer moves. Provide `{ progress() }`.
 */
val LocalGlassMotion = staticCompositionLocalOf<() -> Unit> { {} }

/** Lets the layout-rect callback (which also sees layer moves, a frame later) reach the node. */
private class GlassTracker { var node: GlassNode? = null }

private fun Modifier.glass(spec: ((Size) -> GlassShapeSpec)?, shape: Shape?, film: Float): Modifier {
    val tracker = GlassTracker()
    return this
        .onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) { tracker.node?.moved() }
        .then(GlassElement(spec, shape, film, tracker))
}

private class GlassElement(val spec: ((Size) -> GlassShapeSpec)?, val shape: Shape?, val film: Float, val tracker: GlassTracker) :
    androidx.compose.ui.node.ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(spec, shape, film).also { tracker.node = it }
    override fun update(node: GlassNode) { node.spec = spec; node.shape = shape; node.film = film; tracker.node = node; node.invalidateShape(); node.invalidateDraw() }
    override fun equals(other: Any?) = other is GlassElement && other.spec === spec && other.shape == shape && other.film == film && other.tracker === tracker
    override fun hashCode() = (shape?.hashCode() ?: 0) * 31 + film.hashCode() + (spec?.hashCode() ?: 0)
}

private class GlassNode(var spec: ((Size) -> GlassShapeSpec)?, var shape: Shape?, var film: Float) :
    Modifier.Node(),
    androidx.compose.ui.node.DrawModifierNode,
    androidx.compose.ui.node.GlobalPositionAwareModifierNode,
    androidx.compose.ui.node.CompositionLocalConsumerModifierNode {

    private var coords: androidx.compose.ui.layout.LayoutCoordinates? = null
    private var lastOrigin = Offset.Unspecified
    private var lastScale = 1f
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    private val toRoot = androidx.compose.ui.graphics.Matrix()
    private val toImg = FloatArray(9)

    // Built once per size/shape and reused every frame.
    private var cacheSize = Size.Unspecified
    private var cacheShape: Shape? = null
    private var cacheDir: androidx.compose.ui.unit.LayoutDirection? = null
    private var outline: Outline? = null
    private var shapeSpec: GlassShapeSpec? = null
    private val clip = Path()
    private var lensSide = -1f
    private var band = 0f; private var strength = 0f; private var chroma = 0f
    private var dimKey = Long.MIN_VALUE; private var dimImg: ImageBitmap? = null; private var dim = 0f

    fun invalidateShape() { cacheShape = null; shapeSpec = null }

    override fun onGloballyPositioned(coordinates: androidx.compose.ui.layout.LayoutCoordinates) {
        coords = coordinates
        moved()
    }

    /** Asks for a redraw when the element sits somewhere new on screen (placement now, layer moves via the tracker). */
    fun moved() {
        val coordinates = coords?.takeIf { it.isAttached } ?: return
        val o = coordinates.localToRoot(Offset.Zero); val s = scaleOf(coordinates)
        if (o != lastOrigin || s != lastScale) {
            lastOrigin = o; lastScale = s
            glassInvalidateSpy?.invoke(o)
            invalidateDraw()
        }
    }

    override fun onDetach() { coords = null; lastOrigin = Offset.Unspecified; invalidateShape() }

    private fun scaleOf(c: androidx.compose.ui.layout.LayoutCoordinates): Float {
        val w = c.size.width.toFloat()
        if (w <= 0f) return 1f
        return ((c.localToRoot(Offset(w, 0f)).x - c.localToRoot(Offset.Zero).x) / w).let { if (it.isFinite() && it > 0f) it else 1f }
    }

    /** The shape for this size, rebuilt only when the size, shape or (for the gooey bar) its spec changes. */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.currentSpec(): GlassShapeSpec {
        val sh = shape
        if (sh != null) {
            if (size != cacheSize || sh !== cacheShape || layoutDirection != cacheDir || shapeSpec == null) {
                val o = sh.createOutline(size, layoutDirection, this)
                outline = o; shapeSpec = specFor(o, size)
                clip.rewind(); clip.addOutline(o)
                cacheSize = size; cacheShape = sh; cacheDir = layoutDirection
            }
            return shapeSpec!!
        }
        val sp = spec!!.invoke(size)
        if (sp != shapeSpec) {
            shapeSpec = sp; outline = null
            clip.rewind()
            clip.addRoundRect(androidx.compose.ui.geometry.RoundRect(sp.rect, androidx.compose.ui.geometry.CornerRadius(sp.corner)))
            if (sp.bubbleR > 0f) clip.addOval(Rect(sp.bubble, sp.bubbleR))
        }
        return sp
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        if (size.width < 1f || size.height < 1f) { drawContent(); return }
        val c = coords?.takeIf { it.isAttached }
        val origin = c?.localToRoot(Offset.Zero) ?: Offset.Zero
        val scale = c?.let { scaleOf(it) } ?: 1f
        val backdrop = currentValueOf(LocalGlassBackdrop)
        val style = currentValueOf(LocalGlassStyle)
        val tilt = GlassTilt.value.value
        currentValueOf(LocalGlassMotion)()
        val img = backdrop?.image()
        val sp = currentSpec()
        val dp = density
        // A soft shadow under the glass.
        translate(0f, 1.5f * dp) { drawPath(clip, ShadowNear) }
        translate(0f, 3f * dp) { drawPath(clip, ShadowFar) }
        val nc = drawContext.canvas.nativeCanvas
        var usedShader = false
        if (img != null && backdrop != null && c != null && android.os.Build.VERSION.SDK_INT >= 33 &&
            glassUsesShader(android.os.Build.VERSION.SDK_INT, nc.isHardwareAccelerated, style.lite, hasCopy = true)
        ) {
            val shader = glassShader()
            if (shader != null) {
                try {
                    c.findRootCoordinates().transformFrom(c, toRoot)
                    glassHomography(toRoot, com.xenoorigin.xelauncher.home.wallMapping(IntSize(img.width, img.height), backdrop.screen(), backdrop.parallaxPx()), toImg)
                    val side = minOf(sp.rect.width, sp.rect.height)
                    if (side != lensSide) { lensSide = side; val l = glassLens(dp, side); band = l.first; strength = l.second; chroma = l.third }
                    val d = dimFor(img, backdrop, origin, scale)
                    val o = outline
                    if (o != null && glassClipsToOutline(o)) clipPath(clip) { GlassGpu.draw(shader, paint, nc, img, size.width, size.height, sp, toImg, band, strength, chroma, glassLight(tilt), film, d, dp) }
                    else GlassGpu.draw(shader, paint, nc, img, size.width, size.height, sp, toImg, band, strength, chroma, glassLight(tilt), film, d, dp)
                    usedShader = true
                } catch (t: Throwable) {
                    markGlassShaderBroken()
                }
            }
        }
        if (!usedShader) drawFrosted(clip, img, backdrop, origin, scale, sp, tilt)
        glassDrawSpy?.invoke(origin, scale, usedShader)
        drawContent()
    }

    /** Darkening for bright wallpapers, looked up again only when the panel moves to another 24 px cell. */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.dimFor(img: ImageBitmap, backdrop: GlassBackdrop, origin: Offset, scale: Float): Float {
        val key = ((origin.x / 24f).toInt().toLong() shl 32) or ((origin.y / 24f).toInt().toLong() and 0xffffffffL)
        if (key != dimKey || img !== dimImg) {
            val src = backdropSource(Rect(origin, Size(size.width * scale, size.height * scale)), IntSize(img.width, img.height), backdrop.screen(), backdrop.parallaxPx())
            dim = glassDim(lumGrid(img).average(src, img.width, img.height)); dimKey = key; dimImg = img
        }
        return dim
    }

    /** Frosted glass for phones without the shader: the soft wallpaper copy, a film, a thin directional rim. */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFrosted(
        clip: Path, img: ImageBitmap?, backdrop: GlassBackdrop?, origin: Offset, scale: Float, sp: GlassShapeSpec, tilt: Offset,
    ) {
        clipPath(clip) {
            if (img != null && backdrop != null) {
                val src = backdropSource(Rect(origin, Size(size.width * scale, size.height * scale)), IntSize(img.width, img.height), backdrop.screen(), backdrop.parallaxPx())
                drawImage(
                    img,
                    srcOffset = IntOffset(src.left.roundToInt().coerceIn(0, img.width - 1), src.top.roundToInt().coerceIn(0, img.height - 1)),
                    srcSize = IntSize(src.width.roundToInt().coerceIn(1, img.width), src.height.roundToInt().coerceIn(1, img.height)),
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.Low,
                )
                val d = dimFor(img, backdrop, origin, scale)
                if (d > 0f) drawRect(Color.Black.copy(alpha = d))
                drawRect(Color.White.copy(alpha = film + .04f))
            } else {
                drawRect(Color.White.copy(alpha = .16f))
            }
            val l = glassLight(tilt)
            val from = sp.rect.center + Offset(l.x, l.y) * (sp.rect.maxDimension / 2f)
            val to = sp.rect.center - Offset(l.x, l.y) * (sp.rect.maxDimension / 2f)
            val rim = Brush.linearGradient(0f to Color.White.copy(alpha = .9f), .35f to Color.White.copy(alpha = .14f), .65f to Color.White.copy(alpha = .14f), 1f to Color.White.copy(alpha = .5f), start = from, end = to)
            drawPath(clip, rim, style = Stroke(1.3.dp.toPx() * 2f))
            drawPath(clip, Brush.linearGradient(0f to Color.White.copy(alpha = .16f), .3f to Color.Transparent, start = from, end = to), style = Stroke(7.dp.toPx() * 2f))
        }
    }

    private fun specFor(o: Outline, size: Size): GlassShapeSpec = when (o) {
        is Outline.Rounded -> o.roundRect.let { r ->
            GlassShapeSpec(Rect(Offset.Zero, size), r.topLeftCornerRadius.x, tr = r.topRightCornerRadius.x, br = r.bottomRightCornerRadius.x, bl = r.bottomLeftCornerRadius.x)
        }
        is Outline.Rectangle -> GlassShapeSpec(Rect(Offset.Zero, size), 0f)
        is Outline.Generic -> GlassShapeSpec(Rect(Offset.Zero, size), size.minDimension * .22f)
    }
}

private val ShadowNear = Color.Black.copy(alpha = .06f)
private val ShadowFar = Color.Black.copy(alpha = .035f)

/** Tests count how often [LiquidSurface] composes. */
internal var liquidSurfaceSpy: (() -> Unit)? = null

/** A panel (dock, folder, widget): clear Liquid Glass over the wallpaper, the usual glass over app content. */
@Composable
fun LiquidSurface(shape: Shape, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    liquidSurfaceSpy?.invoke()
    // Whether there is a copy to bend, not which frame of the moving sea it is (that only redraws the glass).
    val backdrop = LocalGlassBackdrop.current
    val hasCopy by remember(backdrop) { androidx.compose.runtime.derivedStateOf { backdrop?.image() != null } }
    if (!hasCopy && !LocalLiquidGlass.current) return GlassSurface(shape, modifier, content = content)
    Box(modifier.liquidGlass(shape, film = .03f), content = content)
}
