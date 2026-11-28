package com.xenoorigin.xelauncher.drawer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.design.GlassShapeSpec
import androidx.compose.ui.geometry.Offset
import com.xenoorigin.xelauncher.design.glassShape
import com.xenoorigin.xelauncher.design.LocalXeScheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val BarH = 66.dp
private val Bubble = 62.dp
private val Gap = 8.dp
private val LiftRoom = 46.dp

/**
 * The drawer's bottom bar as one piece of Liquid Glass, after the owner's reference clip: the category bar
 * and a round search bubble sit side by side and melt together. Press the bubble and it lifts out of the
 * bar, stretching a neck of glass that snaps; let go and search opens while the bubble drops back and merges
 * with a wobble. [lift] (0..1) is exposed for previews.
 */
@Composable
fun GooeyBar(onSearch: () -> Unit, modifier: Modifier = Modifier, lift: Float? = null, bar: @Composable (Modifier) -> Unit) {
    val d = LocalDensity.current
    val anim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val scheme = LocalXeScheme.current
    // Read only inside draw and placement lambdas, so the lift animates without recomposing.
    val liftNow: () -> Float = { lift ?: anim.value }
    BoxWithConstraints(
        modifier.fillMaxWidth().testTag("gooeyBar")
            // Lay out as tall as the bar only; the room above for the lifting bubble hangs over the content.
            .layout { m, c ->
                val extra = LiftRoom.roundToPx()
                val p = m.measure(c.copy(minHeight = BarH.roundToPx() + extra, maxHeight = BarH.roundToPx() + extra))
                layout(p.width, BarH.roundToPx()) { p.place(0, -extra) }
            },
    ) {
        val dp = d.density
        val liftPx = (LiftRoom.value - 4f) * dp
        // One piece of glass: the bar melted into the round search bubble, drawn by the GPU each frame.
        Box(
            Modifier.size(maxWidth, BarH + LiftRoom).testTag("gooeyGlass").glassShape({ size ->
                val l = liftNow()
                val r = Bubble.value * dp / 2f
                val barH = BarH.value * dp
                val barW = size.width - (Bubble + Gap).value * dp
                GlassShapeSpec(
                    rect = Rect(0f, size.height - barH, barW, size.height), corner = barH / 2f,
                    bubble = Offset(size.width - r, size.height - barH / 2f - l * liftPx), bubbleR = r,
                    melt = 34f * dp * (1f - .3f * l),
                )
            }),
        )
        bar(Modifier.align(Alignment.BottomStart).width(maxWidth - Bubble - Gap).height(BarH))
        val search = stringResource(R.string.search)
        Box(
            Modifier.align(Alignment.BottomEnd).offset { IntOffset(0, -(liftNow() * liftPx).roundToInt()) }.size(Bubble)
                .testTag("gooeySearch")
                .semantics { role = Role.Button; contentDescription = search; onClick { onSearch(); true } }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        com.xenoorigin.xelauncher.sound.XeSound.play(com.xenoorigin.xelauncher.sound.XeSound.Kind.OPEN)
                        scope.launch { anim.animateTo(1f, spring(dampingRatio = .7f, stiffness = 420f)) }
                        val up = waitForUpOrCancellation()
                        if (up != null) onSearch()
                        scope.launch { anim.animateTo(0f, spring(dampingRatio = .38f, stiffness = 260f)) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ti_search), null, Modifier.size(24.dp), tint = scheme.text) }
    }
}
