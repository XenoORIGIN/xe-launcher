package com.xenoorigin.xelauncher.apps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Home's clean-up after any package change asks whether each app on Home is still installed. An app installed
 * only in the work profile must count as installed (it used to be checked in the main profile only, and was
 * deleted from Home whenever any app changed).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppPresenceTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val um = ctx.getSystemService(UserManager::class.java)
    private val me: UserHandle = Process.myUserHandle()
    private val work: UserHandle = UserHandle.getUserHandleForUid(10 * 100_000)
    private val mainSerial = 0L
    private val workSerial = 10L

    private fun setUp(paused: Boolean = false) {
        // UserInfo.FLAG_MANAGED_PROFILE (0x20), FLAG_QUIET_MODE (0x80): hidden in the SDK
        val flags = 0x20 or (if (paused) 0x80 else 0)
        shadowOf(um).addProfile(0, 10, "Work", flags)
        shadowOf(um).setSerialNumberForUser(me, mainSerial)
        shadowOf(um).setSerialNumberForUser(work, workSerial)
        // a running, unlocked profile: only then can it be asked (Robolectric leaves it locked by default)
        shadowOf(um).setUserState(work, org.robolectric.shadows.ShadowUserManager.UserState.STATE_RUNNING_UNLOCKED)
        shadowOf(ctx.packageManager).installPackage(PackageInfo().apply { packageName = "com.both"; applicationInfo = ApplicationInfo().apply { packageName = "com.both" } })
        val la = shadowOf(ctx.getSystemService(LauncherApps::class.java))
        listOf("com.work.only", "com.both").forEach { la.addApplicationInfo(work, it, ApplicationInfo().apply { packageName = it }) }
    }

    @Test fun anAppOnlyInTheWorkProfile_isInstalledThere() {
        setUp()
        assertThat(AppPresence.isInstalled(ctx, "com.work.only", workSerial)).isTrue()
        assertThat(AppPresence.isInstalled(ctx, "com.both", workSerial)).isTrue()
    }

    @Test fun anAppGoneFromItsProfile_isNotInstalled() {
        setUp()
        assertThat(AppPresence.isInstalled(ctx, "com.gone", workSerial)).isFalse()
        assertThat(AppPresence.isInstalled(ctx, "com.work.only", mainSerial)).isFalse()
        assertThat(AppPresence.isInstalled(ctx, "com.both", mainSerial)).isTrue()
    }

    // A paused (quiet) work profile can't be asked reliably: its apps stay on Home.
    @Test fun aPausedWorkProfile_keepsItsApps() {
        setUp(paused = true)
        assertThat(um.isQuietModeEnabled(work)).isTrue()
        assertThat(AppPresence.isInstalled(ctx, "com.gone", workSerial)).isTrue()
    }
}
