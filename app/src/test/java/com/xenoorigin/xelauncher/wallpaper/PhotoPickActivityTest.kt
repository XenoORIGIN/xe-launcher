package com.xenoorigin.xelauncher.wallpaper

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * Home can't get a picture back from the photo picker (Android cancels results sent to Home at once),
 * so a small screen in its own task asks for it, keeps a copy, and hands the copy to Home.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PhotoPickActivityTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun clear() { PhotoPicks.pending.value = null }

    private fun source(): Uri {
        val f = File(ctx.filesDir, "src.png")
        f.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        return Uri.fromFile(f)
    }

    private fun awaitPick(): Uri {
        val until = System.currentTimeMillis() + 5000
        while (PhotoPicks.pending.value == null && System.currentTimeMillis() < until) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle() }
        shadowOf(Looper.getMainLooper()).idle()
        return checkNotNull(PhotoPicks.pending.value)
    }

    @Test fun aPickedPhotoIsCopiedAndHandedToHome() {
        val a = Robolectric.buildActivity(PhotoPickActivity::class.java).setup().get()
        val asked = shadowOf(a).nextStartedActivityForResult
        assertThat(asked).isNotNull()
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(source()))
        val got = awaitPick()
        assertThat(got.scheme).isEqualTo("file")
        assertThat(File(got.path!!).readBytes()).isEqualTo(byteArrayOf(1, 2, 3, 4, 5))
        assertThat(File(got.path!!).parentFile).isEqualTo(ctx.cacheDir)
        assertThat(a.isFinishing).isTrue()
    }

    @Test fun onlyTheNewestCopyIsKept() {
        File(ctx.cacheDir, "picked_1").writeText("old")
        val a = Robolectric.buildActivity(PhotoPickActivity::class.java).setup().get()
        val asked = shadowOf(a).nextStartedActivityForResult
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(source()))
        val got = awaitPick()
        assertThat(ctx.cacheDir.listFiles { f -> f.name.startsWith("picked_") }!!.map { it.name }).containsExactly(File(got.path!!).name)
    }

    @Test fun backingOutOfThePickerHandsNothing() {
        val a = Robolectric.buildActivity(PhotoPickActivity::class.java).setup().get()
        val asked = shadowOf(a).nextStartedActivityForResult
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_CANCELED, null)
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(PhotoPicks.pending.value).isNull()
        assertThat(a.isFinishing).isTrue()
    }

    // Some phones close the new photo picker at once, with no picture: then the gallery chooser opens instead.
    @Test fun aPickerThatClosesAtOnceOpensTheGallery() {
        val a = Robolectric.buildActivity(PhotoPickActivity::class.java).setup().get()
        val first = shadowOf(a).nextStartedActivityForResult
        shadowOf(a).receiveResult(first.intent, Activity.RESULT_CANCELED, null)
        val second = shadowOf(a).nextStartedActivityForResult
        assertThat(second.intent.action).isEqualTo(Intent.ACTION_GET_CONTENT)
        assertThat(a.isFinishing).isFalse()
    }
}
