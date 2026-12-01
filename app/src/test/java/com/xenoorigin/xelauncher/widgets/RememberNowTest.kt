package com.xenoorigin.xelauncher.widgets

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The clock widgets must show the right time as soon as Home is back, not up to a minute later. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RememberNowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun backOnHomeAfterTheScreenWasOff_showsTheTimeNow() {
        var t = 1_000L
        var shown = 0L
        rule.mainClock.autoAdvance = false
        rule.setContent { shown = rememberNow(60_000) { t } }
        rule.mainClock.advanceTimeByFrame()
        assertThat(shown).isEqualTo(1_000L)
        // The phone slept for an hour: the minute tick never fired while it was asleep.
        t = 3_600_000L
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.mainClock.advanceTimeByFrame()
        assertThat(shown).isEqualTo(3_600_000L)
    }
}
