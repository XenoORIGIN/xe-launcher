package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.xenoorigin.xelauncher.design.AnimationSpeed
import com.xenoorigin.xelauncher.design.LocalGlassMotion
import com.xenoorigin.xelauncher.design.XeMotion

/** Where a page is while it grows out of the tile [from] to [full]: each edge moves in a straight line. Not clamped, so a spring's overshoot shows. */
fun pageBounds(progress: Float, from: Rect, full: Rect): Rect = Rect(
    from.left + (full.left - from.left) * progress,
    from.top + (full.top - from.top) * progress,
    from.right + (full.right - from.right) * progress,
    from.bottom + (full.bottom - from.bottom) * progress,
)

/** The growing page's corner, in dp: the tile's corner at the start, square once it fills the screen. */
fun pageCorner(progress: Float, tileCornerDp: Float = TILE_CORNER_DP): Float = (tileCornerDp * (1f - progress)).coerceAtLeast(0f)

/** The spring pages grow and shrink on (Off = no motion; the caller snaps instead). */
fun tileSpring(speed: AnimationSpeed) = XeMotion.spring<Float>(speed, dampingRatio = .82f, stiffness = 420f)

/** Tests watch the page's bounds (null when it has no tile) and progress each time it draws. */
internal var tileTransformSpy: ((bounds: Rect?, progress: Float) -> Unit)? = null

/** One page on the Settings stack: where it came from, how far it has grown, and whether it is on its way out. */
internal class SettingsPageEntry(val route: String, val from: Rect?, start: Float) {
    val progress = Animatable(start)
    var closing by mutableStateOf(false)
}

private class RoundRectShape(private val r: Rect, private val cornerPx: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(r, CornerRadius(cornerPx)))
}

/**
 * Draws [entry]'s page growing out of its tile: clipped to [pageBounds] with [pageCorner] corners, a film of the
 * tile's glass filling the frame while the page's own content fades in over the first 40 %. A page without a
 * tile fades and scales in. [below] is the page above this one, if any: as it grows this one fades back.
 * [origin] is where the host sits in the window (tile bounds are window coordinates).
 */
@Composable
internal fun TransformedPage(entry: SettingsPageEntry, above: SettingsPageEntry?, covered: Boolean, origin: () -> Offset, tint: Color, content: @Composable () -> Unit) {
    val p = entry.progress
    val from = entry.from
    var m = Modifier.fillMaxSize()
    // The page under the one growing sinks back and fades, so its tiles don't show through the new page.
    m = m.graphicsLayer {
        if (covered) { alpha = 0f; return@graphicsLayer }
        val q = above?.progress?.value?.coerceIn(0f, 1f) ?: 0f
        alpha = 1f - q
        val s = 1f - .04f * q
        scaleX = s; scaleY = s
    }
    if (from == null) {
        m = m.graphicsLayer {
            val v = p.value
            tileTransformSpy?.invoke(null, v)
            alpha = v.coerceIn(0f, 1f)
            val s = .94f + .06f * v
            scaleX = s; scaleY = s
        }
    } else {
        m = m
            .graphicsLayer {
                val v = p.value
                val o = origin()
                val b = pageBounds(v, from, Rect(o, size))
                tileTransformSpy?.invoke(b, v)
                clip = true
                shape = RoundRectShape(b.translate(-o.x, -o.y), pageCorner(v) * density)
            }
            .drawBehind {
                // The tile's glass, stretched: strong at the start, gone once the page has arrived.
                val v = p.value.coerceIn(0f, 1f)
                if (v < 1f) drawRect(tint.copy(alpha = tint.alpha * (1f - v)))
            }
            .graphicsLayer {
                val v = p.value
                alpha = (v / .4f).coerceIn(0f, 1f)
                val s = .92f + .08f * v.coerceAtMost(1.05f)
                scaleX = s; scaleY = s
                val o = origin()
                if (size.width > 0f && size.height > 0f) transformOrigin = TransformOrigin((from.center.x - o.x) / size.width, (from.center.y - o.y) / size.height)
            }
    }
    // Glass inside redraws in the same frame the page moves.
    CompositionLocalProvider(LocalGlassMotion provides { p.value; above?.progress?.value }) {
        Box(m) { content() }
    }
}
