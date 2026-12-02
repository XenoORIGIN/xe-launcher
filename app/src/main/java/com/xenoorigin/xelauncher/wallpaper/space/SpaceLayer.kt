package com.xenoorigin.xelauncher.wallpaper.space

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.xenoorigin.xelauncher.design.rememberPowerSave
import com.xenoorigin.xelauncher.wallpaper.WALL_SCALE
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import com.xenoorigin.xelauncher.wallpaper.sea.GLASS_FRAME_MS
import com.xenoorigin.xelauncher.wallpaper.sea.awaitWallpaperFrame
import com.xenoorigin.xelauncher.wallpaper.sea.frameMsFor
import com.xenoorigin.xelauncher.wallpaper.sea.paintWithRetry
import com.xenoorigin.xelauncher.wallpaper.sea.seaLoopRuns
import com.xenoorigin.xelauncher.wallpaper.skyBucket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Which quarter hour of which day it is in [zone]: the sky is painted again when this changes. */
internal fun skyKey(at: Instant, zone: ZoneId): String {
    val local = at.atZone(zone)
    return "${local.toLocalDate()}|${skyBucket(local.hour * 60 + local.minute)}"
}

/** Milliseconds from [at] to the start of the next quarter hour (time zones are whole quarter hours from UTC). */
internal fun msToNextQuarter(at: Instant): Long = 15 * 60_000L - Math.floorMod(at.toEpochMilli(), 15 * 60_000L)

/**
 * A space wallpaper on Home, the same way [com.xenoorigin.xelauncher.wallpaper.sea.SeaLayer] draws a sea: painted
 * once off the main thread for the sky now (and again each new quarter hour), then, while it may move, the clouds
 * drift and the stars twinkle [fps] times a second. [onFrame] is called each time a new picture is due (for tests);
 * [now] is the clock (for tests).
 */
@Composable
fun SpaceLayer(
    scene: SpaceScene,
    zone: ZoneId,
    parallaxPx: () -> Offset,
    moving: Boolean,
    tint: AsciiTint,
    fps: Int,
    modifier: Modifier = Modifier,
    onFrame: () -> Unit = {},
    /** While it moves, a 720 px wide copy of each new picture for Liquid Glass; null when it stops. */
    onGlassFrame: (ImageBitmap?) -> Unit = {},
    now: () -> Instant = Instant::now,
) {
    val ctx = LocalContext.current
    BoxWithConstraints(modifier) {
        val cw = constraints.maxWidth
        val ch = constraints.maxHeight
        if (cw <= 0 || ch <= 0 || cw == Int.MAX_VALUE || ch == Int.MAX_VALUE) return@BoxWithConstraints
        val w = (cw * WALL_SCALE).roundToInt()
        val h = (ch * WALL_SCALE).roundToInt()
        val clock by rememberUpdatedState(now)
        val life by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val visible = life.isAtLeast(Lifecycle.State.STARTED)
        // the sky's quarter hour: looked at again just after each quarter hour while Xenion is on screen, and each
        // time it comes back
        var sky by remember(zone) { mutableStateOf(skyKey(clock(), zone)) }
        LaunchedEffect(zone, visible) {
            if (!visible) return@LaunchedEffect
            while (true) {
                sky = skyKey(clock(), zone)
                delay(msToNextQuarter(clock()) + 1_000)
            }
        }
        var repaint by remember { mutableIntStateOf(0) }
        var gaveUp by remember { mutableStateOf(false) }
        val layers by produceState<SpaceLayers?>(null, scene, zone, w, h, sky, repaint) {
            val at = clock()
            val made = withContext(Dispatchers.Default) { paintWithRetry { SpacePainter.layers(ctx, scene, w, h, at, zone) } }
            gaveUp = made == null
            value = made
            awaitDispose { value = null; made?.recycle() }
        }
        androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (gaveUp) { gaveUp = false; repaint++ } }
        var t by remember { mutableFloatStateOf(0f) }
        val frame by rememberUpdatedState(onFrame)
        LaunchedEffect(layers) { if (layers != null) frame() }
        val run = seaLoopRuns(moving, visible, rememberPowerSave())
        LaunchedEffect(run, layers, fps) {
            if (!run || layers == null) return@LaunchedEffect
            val frameMs = frameMsFor(fps)
            var last = withFrameNanos { it }
            while (true) {
                val n = awaitWallpaperFrame(frameMs)
                t = (t + (n - last) / 1e9f) % 3600f
                last = n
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
                withContext(Dispatchers.Default) { SpacePainter.drawGlassFrame(one, twin, at, tint) }
                glassOut(one.asImageBitmap())
                return@LaunchedEffect
            }
            val bufs = List(3) { android.graphics.Bitmap.createBitmap(gw, gh, android.graphics.Bitmap.Config.ARGB_8888) }
            var next = 0
            try {
                while (true) {
                    val at = t
                    val b = bufs[next]; next = (next + 1) % bufs.size
                    withContext(Dispatchers.Default) { SpacePainter.drawGlassFrame(b, twin, at, tint) }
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
            val at = t
            drawIntoCanvas { c ->
                val nc = c.nativeCanvas
                nc.save()
                nc.translate((size.width - l.w) / 2f, (size.height - l.h) / 2f)
                SpacePainter.drawFrame(nc, l, at, tint, if (nc.isHardwareAccelerated) motion else null)
                nc.restore()
            }
        }
    }
}
