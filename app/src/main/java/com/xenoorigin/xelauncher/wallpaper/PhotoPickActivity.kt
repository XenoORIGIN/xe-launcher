package com.xenoorigin.xelauncher.wallpaper

import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The last picture chosen in [PhotoPickActivity], waiting for the wallpaper page to take it. */
object PhotoPicks {
    val pending = MutableStateFlow<Uri?>(null)
}

/**
 * Asks Android's photo picker for one picture. Home itself can't do this: Android sends Home an empty
 * answer at once, before anything is chosen. This screen has no look of its own and runs in a task of its
 * own, so the answer arrives. The picture is copied into the cache (the right to read it ends when this
 * screen closes) and the copy is handed over through [PhotoPicks].
 */
class PhotoPickActivity : ComponentActivity() {
    private var askedAt = 0L

    private val gallery = registerForActivityResult(ActivityResultContracts.GetContent()) { done(it) }

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        when {
            it != null -> done(it)
            // Some phones close the new picker at once, with no picture: then the gallery chooser opens instead.
            SystemClock.elapsedRealtime() - askedAt < 1500 -> openGallery()
            else -> done(null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // the picker is already open
        askedAt = SystemClock.elapsedRealtime()
        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { openGallery() }
    }

    private fun openGallery() {
        runCatching { gallery.launch("image/*") }.onFailure { done(null) }
    }

    private fun done(picked: Uri?) {
        if (picked == null) { finishQuietly(); return }
        lifecycleScope.launch {
            val copy = withContext(Dispatchers.IO) { runCatching { keep(picked) }.getOrNull() }
            if (copy != null) PhotoPicks.pending.value = Uri.fromFile(copy)
            finishQuietly()
        }
    }

    /** Copies the picture to `picked_<time>` in the cache and deletes older copies. */
    private fun keep(picked: Uri): File {
        val f = File(cacheDir, "picked_${System.currentTimeMillis()}")
        contentResolver.openInputStream(picked)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        cacheDir.listFiles { o -> o.name.startsWith("picked_") && o != f }?.forEach { it.delete() }
        return f
    }

    private fun finishQuietly() {
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
