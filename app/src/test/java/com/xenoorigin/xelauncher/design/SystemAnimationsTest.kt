package com.xenoorigin.xelauncher.design

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Android's "remove animations" (Samsung's power saving turns it on) must be followed live, not read once at start. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SystemAnimationsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun animationsTurnedBackOn_areSeenWhenHomeIsBack_withoutRestartingXenion() {
        val cr = rule.activity.contentResolver
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var off: Boolean? = null
        rule.setContent { off = rememberSystemAnimationsOff() }
        rule.waitForIdle()
        assertThat(off).isTrue()
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertThat(off).isFalse()
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PowerSaveTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** A battery-saver change Home didn't hear about (no broadcast while in the background) is read again on return. */
    @Test fun batterySaverTurnedOffWhileAway_isSeenWhenHomeIsBack() {
        val pm = org.robolectric.Shadows.shadowOf(rule.activity.getSystemService(android.os.PowerManager::class.java))
        pm.setIsPowerSaveMode(true)
        var on: Boolean? = null
        rule.setContent { on = rememberPowerSave() }
        rule.waitForIdle()
        assertThat(on).isTrue()
        pm.setIsPowerSaveMode(false)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertThat(on).isFalse()
    }
}
