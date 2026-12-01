package com.xenoorigin.xelauncher.wallpaper.sea

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** One failed painting of the sea (e.g. out of memory for a moment) must not leave it still for good. */
class SeaPaintRetryTest {
    @Test fun aFirstFailureIsTriedAgain() = runTest {
        var calls = 0
        val got = paintWithRetry { calls++; if (calls == 1) throw OutOfMemoryError("busy") else "sea" }
        assertThat(got).isEqualTo("sea")
        assertThat(calls).isEqualTo(2)
    }

    @Test fun givesUpAfterTheLastAttempt() = runTest {
        var calls = 0
        val got = paintWithRetry<String>(attempts = 3) { calls++; throw OutOfMemoryError("busy") }
        assertThat(got).isNull()
        assertThat(calls).isEqualTo(3)
    }
}
