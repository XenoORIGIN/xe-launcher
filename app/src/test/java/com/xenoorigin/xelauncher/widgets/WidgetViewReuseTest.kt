package com.xenoorigin.xelauncher.widgets

import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** After Home's screen is rebuilt (language change), widgets get new views instead of keeping the old screen alive. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WidgetViewReuseTest {
    @Test fun aWidgetViewMadeForAnEarlierScreenIsNotReused() {
        val before = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val after = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val v = XeWidgetHostView(widgetContext(before))
        assertThat(v.madeFor(before)).isTrue()
        assertThat(v.madeFor(after)).isFalse()
    }
}
