package com.xenoorigin.xelauncher.drawer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * A vertical swipe on Home that pulls the drawer up with the finger. The drawer's position moves in coroutines
 * ([Animatable.snapTo]); [stop] decides whether the drawer has to settle open or closed (null: the drawer was not
 * moved, the swipe is one of Home's gestures).
 */
class HomeSwipe(
    private val drawer: Animatable<Float, AnimationVector1D>,
    private val scope: CoroutineScope,
    private val heightPx: () -> Float,
) {
    /** How far the finger has moved this swipe (negative = up). */
    var totalDy = 0f
        private set

    /**
     * Where this swipe has put the drawer, ahead of the moves still waiting to run: on a phone the last move and
     * the lift arrive together, and the drawer's own value does not have that move yet when the swipe stops.
     */
    private var pos = 0f

    fun start() { totalDy = 0f; pos = drawer.value }

    /** [follow]: the drawer may follow this swipe (swipe up opens the drawer, one finger, not editing). */
    fun delta(d: Float, follow: Boolean) {
        totalDy += d
        if (follow && (pos > 0f || totalDy < 0f)) {
            pos = (pos - d / heightPx()).coerceIn(0f, 1f)
            val to = pos
            scope.launch { drawer.snapTo(to) }
        }
    }

    /** Open (true) or closed (false) for a drawer this swipe moved; null when it did not move it. */
    fun stop(velocity: Float, flingPx: Float): Boolean? {
        val p = maxOf(pos, drawer.value)
        if (p <= 0f) return null
        return velocity < -flingPx * .6f || (p > .35f && velocity < flingPx * .6f)
    }
}
