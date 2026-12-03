package com.xenoorigin.xelauncher.drawer

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.CoroutineScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "Tapping an app does nothing / Home doesn't respond, then it comes back": a short, slow nudge upwards on Home.
 * On a phone the last move and the lift reach the swipe together, so it stops before the drawer has taken that
 * move. It then judged the drawer untouched (no settle), the move landed afterwards and the drawer stayed open a
 * hair: invisible, but laid over Home and taking every tap until the next swipe.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DrawerSettleTest {
    @get:Rule val rule = createComposeRule()
    private val drawer = Animatable(0f)
    private lateinit var swipe: HomeSwipe
    private lateinit var scope: CoroutineScope

    private fun show() {
        rule.setContent {
            // On a phone Home's scope runs on AndroidUiDispatcher, which always posts: a launched move runs later,
            // not inside the call that launched it (the test's own dispatcher would run it at once).
            val composeScope = rememberCoroutineScope()
            scope = remember { CoroutineScope(composeScope.coroutineContext + kotlinx.coroutines.Dispatchers.Main) }
            swipe = remember { HomeSwipe(drawer, scope) { 2532f } }
        }
        rule.waitForIdle()
    }

    /** What Home does when a swipe stops: settle a moved drawer, else Home's own gesture (none for a nudge). */
    private fun stop(v: Float) { swipe.stop(v, 2700f)?.let { open -> scope.launch { drawer.animateTo(if (open) 1f else 0f) } } }

    @Test fun aNudgeUpWhoseLastMoveArrivesWithTheLift_leavesTheDrawerClosedOrOpen() {
        show()
        rule.runOnUiThread { swipe.start(); swipe.delta(-6f, follow = true); stop(-300f) }
        rule.waitForIdle()
        assertThat(drawer.value == 0f || drawer.value == 1f).isTrue()
    }

    @Test fun aLongSwipeUp_opensTheDrawer() {
        show()
        rule.runOnUiThread { swipe.start() }
        repeat(10) { rule.runOnUiThread { swipe.delta(-120f, follow = true) }; rule.waitForIdle() }
        rule.runOnUiThread { stop(-300f) }
        rule.waitForIdle()
        assertThat(drawer.value).isEqualTo(1f)
    }

    @Test fun aSwipeTheDrawerMayNotFollow_movesNothing() {
        show()
        rule.runOnUiThread { swipe.start(); swipe.delta(-200f, follow = false); assertThat(swipe.stop(0f, 2700f)).isNull() }
        rule.waitForIdle()
        assertThat(drawer.value).isEqualTo(0f)
        assertThat(swipe.totalDy).isEqualTo(-200f)
    }
}
