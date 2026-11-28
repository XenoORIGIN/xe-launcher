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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * What Liquid Glass shows through: a frosted copy of the wallpaper ([image]), where the wallpaper
 * currently sits ([parallaxPx]) and the size of the screen it covers ([screen]).
 * Lambdas so the draw phase, not composition, reads them.
 */
class GlassBackdrop(val image: () -> ImageBitmap?, var parallaxPx: () -> Offset, var screen: () -> Size)

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** True when the icon style is Liquid Glass: the dock, folders and widgets turn clear too. */
val LocalLiquidGlass = compositionLocalOf { false }

/** The part of the backdrop bitmap that lies behind [tile] (window pixels), using the wallpaper's own mapping. */
fun backdropSource(tile: Rect, bmp: IntSize, screen: Size, parallaxPx: Offset): Rect {
    val m = com.xenoorigin.xelauncher.home.wallMapping(bmp, screen, parallaxPx)
    return Rect((tile.left - m.offset.x) / m.scale, (tile.top - m.offset.y) / m.scale, (tile.right - m.offset.x) / m.scale, (tile.bottom - m.offset.y) / m.scale)
}

/** How much to darken glass over a backdrop this bright (0..1), so white symbols stay readable on pale wallpapers. */
fun glassDim(luminance: Float): Float { val k = ((luminance - .6f) / .4f).coerceIn(0f, 1f); return k * k * .40f + k * (1f - k) * .30f }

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

/** The outline a glass node draws, in its local px: a rounded rect, optionally melted into a circle. */
data class GlassShapeSpec(val rect: Rect, val corner: Float, val bubble: Offset = Offset.Zero, val bubbleR: Float = 0f, val melt: Float = 0f)

/** Where the wallpaper copy sits under a panel: image coordinate of its top-left, and image px per local px. */
internal fun glassImageMap(origin: Offset, layerScale: Float, m: com.xenoorigin.xelauncher.home.WallMapping): Pair<Offset, Float> =
    (origin - m.offset) / m.scale to layerScale / m.scale

/** Direction the light comes from: top-left, swinging up to 40° as the phone tilts sideways. */
fun glassLight(tilt: Offset): Offset {
    val a = Math.toRadians((tilt.x.coerceIn(-1f, 1f) * 40f).toDouble())
    val x = -.6f; val y = -.8f
    val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
    return Offset(x * c - y * s, x * s + y * c)
}

/** The shader runs on Android 13+, on the GPU, outside battery-saver glass, and only with a wallpaper copy. */
fun glassUsesShader(sdk: Int, hardware: Boolean, lite: Boolean, hasCopy: Boolean): Boolean = sdk >= 33 && hardware && !lite && hasCopy

/** Makes the glass shader; null where it can't exist or fails to compile (then the frosted fallback draws). */
internal var glassShaderFactory: () -> android.graphics.RuntimeShader? = { if (android.os.Build.VERSION.SDK_INT >= 33) newGlassShader() else null }

@androidx.annotation.RequiresApi(33)
private fun newGlassShader(): android.graphics.RuntimeShader? = runCatching { android.graphics.RuntimeShader(GlassAgsl.SOURCE) }.getOrNull()

/** Test hooks: each glass draw (origin, layer scale, shader used) and each move that asked for a redraw. */
internal var glassDrawSpy: ((Offset, Float, Boolean) -> Unit)? = null
internal var glassInvalidateSpy: ((Offset) -> Unit)? = null

/**
 * Apple-style Clear Liquid Glass behind this element's content, bending the wallpaper that is really behind
 * it. Drawn every frame on the GPU from where the element is at that moment, so it stays exact while pages
 * swipe, the drawer slides and folders pop. Older phones get frosted glass from the same wallpaper copy.
 */
fun Modifier.liquidGlass(shape: Shape, film: Float = .06f): Modifier = glass(null, shape, film)

/** Glass in any [GlassShapeSpec] worked out from the element's size (the drawer's gooey bar). */
fun Modifier.glassShape(spec: (Size) -> GlassShapeSpec, film: Float = .06f): Modifier = glass(spec, null, film)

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
    override fun update(node: GlassNode) { node.spec = spec; node.shape = shape; node.film = film; tracker.node = node; node.invalidateDraw() }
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
    private var shader: android.graphics.RuntimeShader? = null
    private var shaderTried = false
    private var boundImg: ImageBitmap? = null
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)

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

    override fun onDetach() { coords = null; shader = null; shaderTried = false; boundImg = null; lastOrigin = Offset.Unspecified }

    private fun scaleOf(c: androidx.compose.ui.layout.LayoutCoordinates): Float {
        val w = c.size.width.toFloat()
        if (w <= 0f) return 1f
        return ((c.localToRoot(Offset(w, 0f)).x - c.localToRoot(Offset.Zero).x) / w).let { if (it.isFinite() && it > 0f) it else 1f }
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
        val outline = shape?.createOutline(size, layoutDirection, this)
        val sp = spec?.invoke(size) ?: specFor(outline!!, size)
        val clip = Path().apply {
            if (outline != null) addOutline(outline)
            else {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(sp.rect, androidx.compose.ui.geometry.CornerRadius(sp.corner)))
                if (sp.bubbleR > 0f) addOval(Rect(sp.bubble, sp.bubbleR))
            }
        }
        val dp = density
        // A soft shadow under the glass.
        for ((dy, a) in ShadowSteps) translate(0f, dy * dp) { drawPath(clip, Color.Black.copy(alpha = a)) }
        val nc = drawContext.canvas.nativeCanvas
        var usedShader = false
        if (img != null && glassUsesShader(android.os.Build.VERSION.SDK_INT, nc.isHardwareAccelerated, style.lite, hasCopy = true)) {
            val rs = ensureShader()
            if (rs != null && android.os.Build.VERSION.SDK_INT >= 33) {
                drawShader(rs, img, backdrop, origin, scale, sp, tilt, nc)
                usedShader = true
            }
        }
        if (!usedShader) drawFrosted(clip, img, backdrop, origin, scale, sp, tilt)
        glassDrawSpy?.invoke(origin, scale, usedShader)
        drawContent()
    }

    private fun ensureShader(): android.graphics.RuntimeShader? {
        if (!shaderTried) { shader = glassShaderFactory(); shaderTried = true }
        return shader
    }

    private fun androidx.compose.ui.graphics.drawscope.DrawScope.dimFor(img: ImageBitmap, backdrop: GlassBackdrop, origin: Offset, scale: Float): Float {
        val src = backdropSource(Rect(origin, Size(size.width * scale, size.height * scale)), IntSize(img.width, img.height), backdrop.screen(), backdrop.parallaxPx())
        return glassDim(lumGrid(img).average(src, img.width, img.height))
    }

    @androidx.annotation.RequiresApi(33)
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShader(
        rs: android.graphics.RuntimeShader, img: ImageBitmap, backdrop: GlassBackdrop, origin: Offset, scale: Float,
        sp: GlassShapeSpec, tilt: Offset, nc: android.graphics.Canvas,
    ) {
        if (boundImg !== img) {
            val bs = android.graphics.BitmapShader(img.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            bs.filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR
            rs.setInputShader("img", bs)
            boundImg = img
        }
        val m = com.xenoorigin.xelauncher.home.wallMapping(IntSize(img.width, img.height), backdrop.screen(), backdrop.parallaxPx())
        val (io, step) = glassImageMap(origin, scale, m)
        val (band, strength, chroma) = glassLens(density, minOf(sp.rect.width, sp.rect.height))
        GlassUniforms(
            rect = sp.rect, corner = sp.corner, bubble = sp.bubble, bubbleR = sp.bubbleR, melt = sp.melt,
            imgOrigin = io, imgStep = step, band = band, strength = strength, chroma = chroma,
            light = glassLight(tilt), film = film, dim = dimFor(img, backdrop, origin, scale), vibrancy = 1.2f, dp = density,
        ).applyTo(rs)
        paint.shader = rs
        nc.drawRect(0f, 0f, size.width, size.height, paint)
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
                val dim = dimFor(img, backdrop, origin, scale)
                if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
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

    private fun androidx.compose.ui.unit.Density.specFor(o: Outline, size: Size): GlassShapeSpec = when (o) {
        is Outline.Rounded -> GlassShapeSpec(Rect(Offset.Zero, size), o.roundRect.topLeftCornerRadius.x)
        is Outline.Rectangle -> GlassShapeSpec(Rect(Offset.Zero, size), 0f)
        is Outline.Generic -> GlassShapeSpec(Rect(Offset.Zero, size), size.minDimension * .22f)
    }
}

private val ShadowSteps = listOf(1.5f to .06f, 3f to .035f)

/** A panel (dock, folder, widget) that turns clear when Liquid Glass is on, and is the usual glass otherwise. */
@Composable
fun LiquidSurface(shape: Shape, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val style = LocalGlassStyle.current
    // 2.0: in Liquid Glass style, panels over the wallpaper are a real lens whenever a wallpaper copy is ready.
    val corner = (shape as? androidx.compose.foundation.shape.RoundedCornerShape)?.let { r -> lensCorner(r) }
    if (corner != null && LocalGlassBackdrop.current?.image() != null) return LensPanel(corner, modifier, content)
    if (!LocalLiquidGlass.current) return GlassSurface(shape, modifier, content = content)
    Box(modifier.liquidGlass(shape, film = .10f), content = content)
}

/** The corner radius of a rounded shape, read from a 100 dp square (shapes in Xe use fixed dp corners). */
@Composable
private fun lensCorner(shape: androidx.compose.foundation.shape.RoundedCornerShape): androidx.compose.ui.unit.Dp {
    val d = androidx.compose.ui.platform.LocalDensity.current
    val o = shape.createOutline(Size(1000f, 1000f), androidx.compose.ui.unit.LayoutDirection.Ltr, d)
    val px = (o as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
    return with(d) { px.toDp() }
}
