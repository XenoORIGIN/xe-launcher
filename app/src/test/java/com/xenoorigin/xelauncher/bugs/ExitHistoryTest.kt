package com.xenoorigin.xelauncher.bugs

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExitHistoryTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val am get() = ctx.getSystemService(ActivityManager::class.java)

    @Before fun clean() { File(ctx.filesDir, ExitHistory.FILE).delete() }

    private fun exit(time: Long, reason: Int, trace: String? = null) {
        val b = ApplicationExitInfoBuilder.newBuilder()
            .setTimestamp(time).setReason(reason).setDescription("why $time").setImportance(ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
            .setPss(120_000).setRss(240_000).setProcessName(ctx.packageName)
        if (trace != null) b.setTraceInputStream(trace.byteInputStream())
        shadowOf(am).addApplicationExitInfo(b.build())
    }

    @Test fun recordsAndKeepsLastTen() {
        (1..6).forEach { exit(it * 1000L, ApplicationExitInfo.REASON_LOW_MEMORY) }
        ExitHistory.record(ctx)
        (7..12).forEach { exit(it * 1000L, ApplicationExitInfo.REASON_CRASH) }
        ExitHistory.record(ctx)
        ExitHistory.record(ctx) // the same stops read again aren't kept twice
        val list = ExitHistory.load(ctx)
        assertThat(list.map { it.time }).containsExactlyElementsIn((3..12).map { it * 1000L }.reversed()).inOrder()
        val newest = list.first()
        assertThat(newest.reason).isEqualTo("CRASH")
        assertThat(newest.description).isEqualTo("why 12000")
        assertThat(newest.importance).isEqualTo(100)
        assertThat(newest.pssKb).isEqualTo(120_000)
        assertThat(newest.rssKb).isEqualTo(240_000)
        assertThat(list.last().reason).isEqualTo("LOW_MEMORY")
    }

    @Test fun anrKeepsTheFirst200TraceLines() {
        exit(5000, ApplicationExitInfo.REASON_ANR, (1..500).joinToString("\n") { "line $it" })
        ExitHistory.record(ctx)
        val trace = ExitHistory.load(ctx).single().trace!!
        assertThat(trace.lines()).hasSize(200)
        assertThat(trace.lines().first()).isEqualTo("line 1")
        assertThat(ExitHistory.load(ctx).single().reason).isEqualTo("ANR")
    }

    @Test fun anrTrace_prefersTheMainThread() {
        val trace = "----- pid 1 -----\n\"Signal Catcher\" daemon\n  at x\n\n\"main\" prio=5 tid=1 Blocked\n  at com.xenoorigin.xelauncher.home.Slow.run(Slow.kt:1)\n  at android.os.Looper.loop\n\n\"other\" prio=5\n  at y\n"
        exit(5000, ApplicationExitInfo.REASON_ANR, trace)
        ExitHistory.record(ctx)
        val kept = ExitHistory.load(ctx).single().trace!!
        assertThat(kept).startsWith("\"main\" prio=5 tid=1 Blocked")
        assertThat(kept).contains("Slow.kt:1")
        assertThat(kept).doesNotContain("other")
    }

    @Test fun reportListsRecentStops_newestFirst_withTheAnrStack() {
        exit(1_000_000L, ApplicationExitInfo.REASON_LOW_MEMORY)
        exit(2_000_000L, ApplicationExitInfo.REASON_ANR, "\"main\" prio=5\n  at Stuck.kt:9\n")
        ExitHistory.record(ctx)
        val s = ExitHistory.reportSection(ctx)
        assertThat(s.indexOf("ANR")).isLessThan(s.indexOf("LOW_MEMORY"))
        assertThat(s).contains("Stuck.kt:9")
        assertThat(s).contains("why 1000000")
        assertThat(s).contains("pss 117 MB")
    }

    @Test fun reportWithNothingRecorded_saysSo() {
        assertThat(ExitHistory.reportSection(ctx)).isEqualTo("none recorded")
    }

    // A plain Application: below API 33 Xenion's own start-up asks for a receiver permission that the unit-test manifest lacks.
    @Test @Config(sdk = [29], application = android.app.Application::class) fun api29_saysNotAvailable() {
        ExitHistory.record(ctx)
        assertThat(ExitHistory.load(ctx)).isEmpty()
        assertThat(ExitHistory.reportSection(ctx)).isEqualTo("not available on Android 10")
    }

    @Test fun reportHasRecentStopsSection() {
        val device = DeviceInfo("samsung", "SM-A166B", "15", 35, "2.3.2", "1080x2340", "th-TH")
        val b = BugReport.body("Home froze", device, null, null, null, stops = "ANR · 3 Dec")
        assertThat(b).contains("—— Recent stops ——\nANR · 3 Dec")
        assertThat(BugReport.body("Hi", device, null, null, null)).doesNotContain("Recent stops")
    }

    @Test fun readFailure_neverCrashesStart() {
        ExitHistory.record(ctx) { throw SecurityException("no") }
        assertThat(ExitHistory.load(ctx)).isEmpty()
        File(ctx.filesDir, ExitHistory.FILE).writeText("{not json")
        assertThat(ExitHistory.load(ctx)).isEmpty()
        exit(9000, ApplicationExitInfo.REASON_CRASH)
        ExitHistory.record(ctx) // a broken file is replaced, not a reason to stop
        assertThat(ExitHistory.load(ctx).map { it.time }).containsExactly(9000L)
    }
}
