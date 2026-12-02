package com.xenoorigin.xelauncher.wallpaper

import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.cancel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SkyMirrorJobTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val jobs get() = ctx.getSystemService(JobScheduler::class.java)

    @Test fun spaceWallpaper_schedulesPeriodicJob() {
        SkyMirror.schedule(ctx, true)
        val j = jobs.allPendingJobs.single { it.id == SkyMirror.JOB_ID }
        assertThat(j.isPeriodic).isTrue()
        assertThat(j.intervalMillis).isEqualTo(15 * 60_000L)
        assertThat(j.isPersisted).isTrue()
        assertThat(j.isRequireDeviceIdle).isFalse()
    }

    @Test fun seaWallpaper_cancelsJob() {
        SkyMirror.schedule(ctx, true)
        SkyMirror.schedule(ctx, false)
        assertThat(jobs.allPendingJobs.none { it.id == SkyMirror.JOB_ID }).isTrue()
    }

    @Test fun schedulingTwice_keepsOneJob() {
        SkyMirror.schedule(ctx, true); SkyMirror.schedule(ctx, true)
        assertThat(jobs.allPendingJobs.count { it.id == SkyMirror.JOB_ID }).isEqualTo(1)
    }

    @Test fun timeZoneChanged_followPhone_redrawsAtOnce() {
        var forced: Boolean? = null
        SkyClockReceiver({ XeSettings(wallpaperId = "space_earth") }) { forced = it }.onReceive(ctx, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertThat(forced).isTrue()
    }

    @Test fun timeZoneChanged_chosenZone_waitsForTheUsualCheck() {
        var forced: Boolean? = null
        SkyClockReceiver({ XeSettings(wallpaperId = "space_earth", wallpaperZone = "Asia/Tokyo") }) { forced = it }.onReceive(ctx, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertThat(forced).isNull()
    }

    // 8: a clock set by hand only asks for the usual check; the quarter-hour key notices a real change
    @Test fun clockSetByHand_checksWithoutForcing() {
        var forced: Boolean? = null
        SkyClockReceiver({ XeSettings(wallpaperId = "space_moon", wallpaperZone = "Asia/Tokyo") }) { forced = it }.onReceive(ctx, Intent(Intent.ACTION_TIME_CHANGED))
        assertThat(forced).isFalse()
    }

    // 2: the screen coming on (or the phone unlocked) is when the sky is brought up to date
    @Test fun screenOnOrUnlock_checksTheSky() = listOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT).forEach { action ->
        var forced: Boolean? = null
        SkyClockReceiver({ XeSettings(wallpaperId = "space_moon") }) { forced = it }.onReceive(ctx, Intent(action))
        assertThat(forced).isFalse()
    }

    @Test fun jobRun_refreshesTheSkyAndFinishes() = runBlocking<Unit> {
        var refreshed = 0
        var finished = false
        val job = Robolectric.buildService(SkyMirrorJob::class.java).create().get()
        job.refresh = { refreshed++; true }
        job.interactive = { true }
        job.owned = { true }
        job.runOnce { finished = true }.join()
        assertThat(refreshed).isEqualTo(1)
        assertThat(finished).isTrue()
    }

    @Test fun jobRun_failingRefresh_stillFinishes() = runBlocking<Unit> {
        var finished = false
        val job = Robolectric.buildService(SkyMirrorJob::class.java).create().get()
        job.refresh = { error("no memory") }
        job.interactive = { true }
        job.owned = { true }
        job.runOnce { finished = true }.join()
        assertThat(finished).isTrue()
    }

    @Test fun skyWanted_followsTheWallpaper() = runBlocking<Unit> {
        val sc = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        val settings = com.xenoorigin.xelauncher.settings.SettingsStore(ctx, sc, "wp_want-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, java.io.File(ctx.filesDir, "wp-${System.nanoTime()}"), { 90 to 195 }, systemWallpaperIsOurs = { true }, lockWallpaperIsOurs = { true })
        assertThat(c.hasSky()).isFalse()
        c.apply(allWallpapers().byId("space_orbit")!!, WallpaperTarget.LOCK)
        assertThat(c.hasSky()).isTrue() // a lock-only sky still needs the job
        c.apply(allWallpapers().byId("sea_night")!!, WallpaperTarget.BOTH)
        assertThat(c.hasSky()).isFalse()
        c.apply(allWallpapers().byId("space_earth")!!, WallpaperTarget.HOME)
        assertThat(c.hasSky()).isTrue()
        sc.cancel()
    }

    // 2: no full redraw while the screen is off, or when the phone's wallpaper is no longer Xenion's
    @Test fun jobRun_screenOff_drawsNothing() = runBlocking<Unit> {
        var refreshed = 0
        var finished = false
        val job = Robolectric.buildService(SkyMirrorJob::class.java).create().get()
        job.refresh = { refreshed++; true }
        job.interactive = { false }
        job.owned = { true }
        job.runOnce { finished = true }.join()
        assertThat(refreshed).isEqualTo(0)
        assertThat(finished).isTrue()
    }

    @Test fun jobRun_notOurs_drawsNothing() = runBlocking<Unit> {
        var refreshed = 0
        val job = Robolectric.buildService(SkyMirrorJob::class.java).create().get()
        job.refresh = { refreshed++; true }
        job.interactive = { true }
        job.owned = { false }
        job.runOnce { }.join()
        assertThat(refreshed).isEqualTo(0)
    }

    @Test fun jobRun_screenOnAndOurs_draws() = runBlocking<Unit> {
        var refreshed = 0
        val job = Robolectric.buildService(SkyMirrorJob::class.java).create().get()
        job.refresh = { refreshed++; true }
        job.interactive = { true }
        job.owned = { true }
        job.runOnce { }.join()
        assertThat(refreshed).isEqualTo(1)
    }

    @Test fun jobChecksTheRealScreenByDefault() {
        val job = Robolectric.buildService(SkyMirrorJob::class.java).create().get()
        org.robolectric.Shadows.shadowOf(ctx.getSystemService(android.os.PowerManager::class.java)).setIsInteractive(false)
        assertThat(job.interactive()).isFalse()
    }
}
