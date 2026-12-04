package com.xenoorigin.xelauncher.apps

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserManager

/**
 * Whether an app on Home is still installed, asked in the app's own profile (Home's clean-up after a package
 * change). Only a clear "not installed there" counts: when a profile can't be asked (paused or locked work
 * profile, an error) the app stays — deleting it from Home would lose its place for good.
 */
object AppPresence {
    fun isInstalled(ctx: Context, pkg: String, userSerial: Long): Boolean {
        val um = ctx.getSystemService(UserManager::class.java) ?: return true
        val me = Process.myUserHandle()
        // a profile that is gone (work profile removed) has nothing installed any more
        val user = um.getUserForSerialNumber(userSerial) ?: return false
        if (user == me) return runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        if (runCatching { um.isQuietModeEnabled(user) || !um.isUserUnlocked(user) }.getOrDefault(true)) return true
        val la = ctx.getSystemService(LauncherApps::class.java) ?: return true
        return try {
            la.getApplicationInfo(pkg, 0, user) != null
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            true
        }
    }
}
