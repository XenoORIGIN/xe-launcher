package com.xenoorigin.xelauncher.design

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * True while Android's animations are off ("Remove animations", which Samsung's power saving also turns on).
 * Followed live, and read again whenever Home comes back: reading it once at start left the sea still until
 * Xenion was restarted.
 */
@Composable
fun rememberSystemAnimationsOff(): Boolean {
    val ctx = LocalContext.current
    val cr = ctx.contentResolver
    fun read() = runCatching { Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    var off by remember { mutableStateOf(read()) }
    DisposableEffect(cr) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { off = read() }
        }
        runCatching { cr.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, obs) }
        onDispose { runCatching { cr.unregisterContentObserver(obs) } }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { off = read() }
    return off
}
