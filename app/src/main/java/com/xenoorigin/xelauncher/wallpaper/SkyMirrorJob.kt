package com.xenoorigin.xelauncher.wallpaper

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.xeGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the phone's copy of a space wallpaper (Home, lock screen, other apps) close to the real sky while Xenion is
 * not on screen: a periodic job every 15 minutes that runs when Android allows. It never wakes the phone (no alarms,
 * not "device idle"), and redraws only while the phone's wallpaper is still Xenion's.
 */
object SkyMirror {
    const val JOB_ID = 0x5B17
    private const val PERIOD_MS = 15 * 60_000L

    /** Schedules the job when a space wallpaper is in use ([spaceWallpaper]); cancels it otherwise. */
    fun schedule(ctx: Context, spaceWallpaper: Boolean) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (!spaceWallpaper) { js.cancel(JOB_ID); return }
        if (js.allPendingJobs.any { it.id == JOB_ID }) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, SkyMirrorJob::class.java))
            .setPeriodic(PERIOD_MS)
            .setPersisted(true)
            .build()
        runCatching { js.schedule(job) }
    }
}

/** Runs [SkyMirror]'s job: redraws the sky if its quarter hour has changed, then finishes. */
class SkyMirrorJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** What a run does (a seam for tests). True when it redrew. */
    internal var refresh: suspend () -> Boolean = { applicationContext.xeGraph.wallpaper.refreshSky() }

    /** Whether the screen is on: with it off nobody sees the wallpaper, so nothing is drawn (a seam for tests). */
    internal var interactive: () -> Boolean = { getSystemService(android.os.PowerManager::class.java)?.isInteractive == true }

    /** Whether the phone's Home or lock wallpaper is still Xenion's sky (a seam for tests). */
    internal var owned: suspend () -> Boolean = { applicationContext.xeGraph.wallpaper.skyStillOurs() }

    internal fun runOnce(done: () -> Unit): Job = scope.launch {
        // the screen coming on brings the sky up to date anyway; the job only covers a screen left on elsewhere
        try { runCatching { if (interactive() && owned()) refresh() } } finally { done() }
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        runOnce { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * The phone's time zone changed while the space wallpaper follows it: the sky is redrawn at once ([redraw] with
 * force = true). The clock set by hand, the screen coming on or the phone unlocked: the sky is looked at
 * (force = false), and redrawn only when its quarter hour has changed.
 */
class SkyClockReceiver(private val settings: () -> XeSettings, private val redraw: (Boolean) -> Unit) : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_TIMEZONE_CHANGED -> if (settings().wallpaperZone == null) redraw(true)
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> redraw(false)
        }
    }
}
