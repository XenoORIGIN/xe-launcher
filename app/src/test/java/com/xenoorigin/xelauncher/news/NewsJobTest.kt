package com.xenoorigin.xelauncher.news

import android.app.job.JobInfo
import android.app.job.JobScheduler
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NewsJobTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val js get() = ctx.getSystemService(JobScheduler::class.java)

    @Test fun jobScheduled_periodic6h_anyNetwork_persisted() {
        NewsJob.schedule(ctx, on = true)
        val job = js.getPendingJob(NewsJob.ID)!!
        assertThat(job.intervalMillis).isEqualTo(6 * 60 * 60_000L)
        assertThat(job.isPeriodic).isTrue()
        assertThat(job.isPersisted).isTrue()
        @Suppress("DEPRECATION")
        assertThat(job.networkType).isEqualTo(JobInfo.NETWORK_TYPE_ANY)
        assertThat(job.service.className).isEqualTo(NewsJobService::class.java.name)
    }

    @Test fun schedulingAgain_keepsTheExistingJob() {
        NewsJob.schedule(ctx, on = true)
        NewsJob.schedule(ctx, on = true)
        assertThat(js.allPendingJobs.count { it.id == NewsJob.ID }).isEqualTo(1)
    }

    @Test fun switchOff_cancelsJob() {
        NewsJob.schedule(ctx, on = true)
        NewsJob.schedule(ctx, on = false)
        assertThat(js.getPendingJob(NewsJob.ID)).isNull()
    }
}
