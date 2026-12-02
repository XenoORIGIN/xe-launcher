package com.xenoorigin.xelauncher.wallpaper.sea

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.xenoorigin.xelauncher.design.rememberPowerSave
import com.xenoorigin.xelauncher.wallpaper.WALL_SCALE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The sea only moves while it is wanted, Xenion is on screen, and the battery saver is off. */
fun seaLoopRuns(moving: Boolean, visible: Boolean, powerSave: Boolean): Boolean = moving && visible && !powerSave

/** Milliseconds between pictures for the Smoothness setting: 30 (battery saver) or 60 (smooth, also anything else). */
fun frameMsFor(fps: Int): Long = if (fps == 30) 33L else 16L

/**
 * Liquid Glass copies are drawn on the CPU, so they keep a calm 15 a second whatever the screen's rate: the glass
 * bends a blurred, small picture, where more would only cost battery.
 */
internal const val GLASS_FRAME_MS = 66L

/**
 * Waits for the next picture: [frameMs] after the last one, on the screen's own beat (vsync), so 60 a second lands
 * on every refresh and 30 on every other one.
 */
internal suspend fun awaitWallpaperFrame(frameMs: Long): Long {
    delay((frameMs - 12).coerceAtLeast(0))
    return withFrameNanos { it }
}

/**
 * The sea on Home. Its layers are painted once off the main thread (at the enlarged size the parallax needs);
 * then, while [seaLoopRuns], the waves roll, the ship rocks and the rain falls [fps] times a second. When it
 * stops, the last picture stays. [onFrame] is called each time a new picture is due (for tests).
 */
@Composable
fun SeaLayer(
    scene: SeaScene,
    parallaxPx: () -> Offset,
    moving: Boolean,
    tint: AsciiTint,
    modifier: Modifier = Modifier,
    /** Pictures a second while moving (the Smoothness setting): 30 or 60. */
    fps: Int = 60,
    onFrame: () -> Unit = {},
    /**
     * While the sea moves, a 720 px wide copy of each new picture for Liquid Glass to bend (so the glass shows the
     * sea as it is now); null when it stops, and the glass goes back to the still copy.
     */
    onGlassFrame: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit = {},
) {
    val ctx = LocalContext.current
    BoxWithConstraints(modifier) {
        val cw = constraints.maxWidth
        val ch = constraints.maxHeight
        if (cw <= 0 || ch <= 0 || cw == Int.MAX_VALUE || ch == Int.MAX_VALUE) return@BoxWithConstraints
        val w = (cw * WALL_SCALE).roundToInt()
        val h = (ch * WALL_SCALE).roundToInt()
        // Painting can fail for a moment (memory): it is tried again a few times, and once more each time Home is
        // back, instead of leaving the sea still for good.
        var repaint by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var gaveUp by remember { androidx.compose.runtime.mutableStateOf(false) }
        val layers by produceState<SeaLayers?>(null, scene, w, h, repaint) {
            val made = withContext(Dispatchers.Default) { paintWithRetry { SeaPainter.layers(ctx, scene, w, h) } }
            gaveUp = made == null
            value = made
            // the old sea is no longer shown before its bitmaps are freed (the new one may take a moment)
            awaitDispose { value = null; made?.recycle() }
        }
        androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (gaveUp) { gaveUp = false; repaint++ } }
        var t by remember { mutableFloatStateOf(0f) }
        val frame by rememberUpdatedState(onFrame)
        LaunchedEffect(layers) { if (layers != null) frame() }
        val life by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val run = seaLoopRuns(moving, life.isAtLeast(Lifecycle.State.STARTED), rememberPowerSave())
        LaunchedEffect(run, layers, fps) {
            if (!run || layers == null) return@LaunchedEffect
            val frameMs = frameMsFor(fps)
            var last = withFrameNanos { it }
            while (true) {
                val now = awaitWallpaperFrame(frameMs)
                // keep a modest number so the float never loses precision
                t = (t + (now - last) / 1e9f) % 3600f
                last = now
                frame()
            }
        }
        val glassOut by rememberUpdatedState(onGlassFrame)
        LaunchedEffect(run, layers, tint) {
            val l = layers
            if (l == null) { glassOut(null); return@LaunchedEffect }
            val twin = l.twin()
            val gw = 720
            val gh = (gw * l.h / l.w.toFloat()).roundToInt().coerceAtLeast(1)
            if (!run) {
                // still (motion off, battery saver): glass gets one picture of exactly this scene, so it never shows
                // another wallpaper's still copy
                val one = android.graphics.Bitmap.createBitmap(gw, gh, android.graphics.Bitmap.Config.ARGB_8888)
                val at = t
                withContext(Dispatchers.Default) { SeaPainter.drawGlassFrame(one, twin, at, tint) }
                glassOut(one.asImageBitmap())
                return@LaunchedEffect
            }
            // three pictures in turn, so one is never drawn into while the screen still shows it
            val bufs = List(3) { android.graphics.Bitmap.createBitmap(gw, gh, android.graphics.Bitmap.Config.ARGB_8888) }
            var next = 0
            try {
                while (true) {
                    val now = t
                    val b = bufs[next]; next = (next + 1) % bufs.size
                    withContext(Dispatchers.Default) { SeaPainter.drawGlassFrame(b, twin, now, tint) }
                    glassOut(b.asImageBitmap())
                    delay(GLASS_FRAME_MS)
                }
            } finally {
                glassOut(null)
            }
        }
        // GPU motion on Android 13+ (null elsewhere: the CPU draws everything as before)
        val motion = remember { com.xenoorigin.xelauncher.wallpaper.gpu.MotionShaders.draw() }
        Canvas(Modifier.fillMaxSize().graphicsLayer { val p = parallaxPx(); translationX = p.x; translationY = p.y }) {
            val l = layers ?: return@Canvas
            if (l.guard.recycled) return@Canvas
            val now = t
            drawIntoCanvas { c ->
                val nc = c.nativeCanvas
                nc.save()
                nc.translate((size.width - l.w) / 2f, (size.height - l.h) / 2f)
                SeaPainter.drawFrame(nc, l, now, tint, if (nc.isHardwareAccelerated) motion else null, cacheText = true)
                nc.restore()
            }
        }
    }
}

/**
 * Paints with [paint], trying again (up to [attempts] times, [waitMs] apart) when it fails or gives nothing, e.g.
 * out of memory for a moment while another app was big. Null only when every attempt failed.
 */
suspend fun <T> paintWithRetry(attempts: Int = 3, waitMs: Long = 600, paint: () -> T?): T? {
    repeat(attempts) { i ->
        try {
            paint()?.let { return it }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (_: Throwable) {
        }
        if (i < attempts - 1) delay(waitMs)
    }
    return null
}
