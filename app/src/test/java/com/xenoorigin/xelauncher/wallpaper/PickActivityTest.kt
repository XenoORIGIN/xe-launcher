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
 * Home can't get an answer back from Android's pickers (Android cancels results sent to Home at once),
 * so a small screen in its own task asks, keeps a copy, and hands the copy to Home.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PickActivityTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun clear() { Picks.pending.value = null }

    private fun source(bytes: ByteArray = byteArrayOf(1, 2, 3, 4, 5)): Uri {
        val f = File(ctx.filesDir, "src.bin")
        f.writeBytes(bytes)
        return Uri.fromFile(f)
    }

    private fun open(kind: PickKind, purpose: String = "test", saveName: String? = null, saveFrom: File? = null) =
        Robolectric.buildActivity(PickActivity::class.java, Picks.intent(ctx, kind, purpose, saveName, saveFrom)).setup().get()

    private fun awaitPick(): Picked {
        val until = System.currentTimeMillis() + 5000
        while (Picks.pending.value == null && System.currentTimeMillis() < until) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle() }
        shadowOf(Looper.getMainLooper()).idle()
        return checkNotNull(Picks.pending.value)
    }

    @Test fun aPickedPhotoIsCopiedAndHandedToHome() {
        val a = open(PickKind.PHOTO, "wallpaper")
        val asked = shadowOf(a).nextStartedActivityForResult
        assertThat(asked).isNotNull()
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(source()))
        val got = awaitPick()
        assertThat(got.purpose).isEqualTo("wallpaper")
        assertThat(got.uri!!.scheme).isEqualTo("file")
        assertThat(File(got.uri!!.path!!).readBytes()).isEqualTo(byteArrayOf(1, 2, 3, 4, 5))
        assertThat(File(got.uri!!.path!!).parentFile).isEqualTo(ctx.cacheDir)
        assertThat(a.isFinishing).isTrue()
    }

    @Test fun onlyTheNewestCopyIsKept() {
        File(ctx.cacheDir, "picked_1").writeText("old")
        val a = open(PickKind.PHOTO)
        val asked = shadowOf(a).nextStartedActivityForResult
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(source()))
        val got = awaitPick()
        assertThat(ctx.cacheDir.listFiles { f -> f.name.startsWith("picked_") }!!.map { it.name }).containsExactly(File(got.uri!!.path!!).name)
    }

    @Test fun backingOutOfThePickerHandsNothing() {
        val a = open(PickKind.PHOTO)
        val asked = shadowOf(a).nextStartedActivityForResult
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_CANCELED, null)
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(Picks.pending.value).isNull()
        assertThat(a.isFinishing).isTrue()
    }

    // Some phones close the new photo picker at once, with no picture: then the gallery chooser opens instead.
    @Test fun aPickerThatClosesAtOnceOpensTheGallery() {
        val a = open(PickKind.PHOTO)
        val first = shadowOf(a).nextStartedActivityForResult
        shadowOf(a).receiveResult(first.intent, Activity.RESULT_CANCELED, null)
        val second = shadowOf(a).nextStartedActivityForResult
        assertThat(second.intent.action).isEqualTo(Intent.ACTION_GET_CONTENT)
        assertThat(a.isFinishing).isFalse()
    }

    @Test fun aBackupFileIsOpenedAndCopied() {
        val a = open(PickKind.FILE, "backup_open")
        val asked = shadowOf(a).nextStartedActivityForResult
        assertThat(asked.intent.action).isEqualTo(Intent.ACTION_OPEN_DOCUMENT)
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(source(byteArrayOf(9, 8, 7))))
        val got = awaitPick()
        assertThat(got.purpose).isEqualTo("backup_open")
        assertThat(File(got.uri!!.path!!).readBytes()).isEqualTo(byteArrayOf(9, 8, 7))
    }

    @Test fun aBackupIsSavedWhereTheUserChose() {
        val ready = File(ctx.cacheDir, "out.xebackup").apply { writeBytes(byteArrayOf(4, 2)) }
        val target = File(ctx.filesDir, "chosen.xebackup")
        val a = open(PickKind.SAVE, "backup_save", "xe.xebackup", ready)
        val asked = shadowOf(a).nextStartedActivityForResult
        assertThat(asked.intent.action).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        assertThat(asked.intent.getStringExtra(Intent.EXTRA_TITLE)).isEqualTo("xe.xebackup")
        shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(target)))
        val got = awaitPick()
        assertThat(got.purpose).isEqualTo("backup_save")
        assertThat(got.uri).isNotNull()
        assertThat(target.readBytes()).isEqualTo(byteArrayOf(4, 2))
        assertThat(ready.exists()).isFalse()
    }
}
