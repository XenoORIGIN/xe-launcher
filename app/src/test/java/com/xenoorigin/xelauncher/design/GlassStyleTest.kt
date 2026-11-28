package com.xenoorigin.xelauncher.design

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GlassStyleTest {
    @Test fun saver_hasNoBlur_andIsLite() {
        val s = glassStyleFor(GlassQuality.SAVER, dark = true, sdk = 34)
        assertThat(s.blurRadius).isEqualTo(0.dp)
        assertThat(s.lite).isTrue()
    }

    @Test fun normal_onApi31_blurs_andIsNotLite() {
        val s = glassStyleFor(GlassQuality.NORMAL, dark = true, sdk = 31)
        assertThat(s.blurRadius).isGreaterThan(0.dp)
        assertThat(s.lite).isFalse()
    }

    @Test fun glassIsClearerThanBefore() {
        assertThat(glassStyleFor(GlassQuality.HIGH, dark = true, sdk = 34).blurRadius).isAtMost(8.dp)
        assertThat(glassStyleFor(GlassQuality.NORMAL, dark = true, sdk = 34).blurRadius).isAtMost(12.dp)
    }

    @Test fun anyQuality_onApi30_hasNoBlur() {
        GlassQuality.entries.forEach {
            assertThat(glassStyleFor(it, dark = false, sdk = 30).blurRadius).isEqualTo(0.dp)
        }
    }
}
