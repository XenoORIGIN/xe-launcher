package com.xenoorigin.xelauncher.wallpaper

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What [PickActivity] asks Android for. */
enum class PickKind { PHOTO, FILE, SAVE }

/** Who asked, so each answer goes to the right place. */
const val PICK_WALLPAPER = "wallpaper"
const val PICK_WIDGET_PHOTO = "widget_photo"
const val PICK_ICON = "icon"
const val PICK_BACKUP_OPEN = "backup_open"
const val PICK_BACKUP_SAVE = "backup_save"

/**
 * One answer from [PickActivity]. For a photo or a file, [uri] is a copy in the cache; for a save, it is where
 * the file went. A null [uri] means something was chosen but couldn't be read or written.
 */
data class Picked(val purpose: String, val uri: Uri?)

/** The last answer from [PickActivity], waiting for whoever asked to take it. */
object Picks {
    val pending = MutableStateFlow<Picked?>(null)

    private const val KIND = "kind"
    private const val PURPOSE = "purpose"
    private const val SAVE_NAME = "save_name"
    private const val SAVE_FROM = "save_from"

    /** Opens [PickActivity]. For [PickKind.SAVE], [saveFrom] is copied to the place chosen, offered as [saveName]. */
    fun intent(ctx: Context, kind: PickKind, purpose: String, saveName: String? = null, saveFrom: File? = null): Intent =
        Intent(ctx, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(KIND, kind.name).putExtra(PURPOSE, purpose).putExtra(SAVE_NAME, saveName).putExtra(SAVE_FROM, saveFrom?.path)

    fun start(ctx: Context, kind: PickKind, purpose: String, saveName: String? = null, saveFrom: File? = null) {
        runCatching { ctx.startActivity(intent(ctx, kind, purpose, saveName, saveFrom)) }
    }

    internal fun kind(i: Intent) = runCatching { PickKind.valueOf(i.getStringExtra(KIND)!!) }.getOrDefault(PickKind.PHOTO)
    internal fun purpose(i: Intent) = i.getStringExtra(PURPOSE) ?: PICK_WALLPAPER
    internal fun saveName(i: Intent) = i.getStringExtra(SAVE_NAME) ?: "xe"
    internal fun saveFrom(i: Intent) = i.getStringExtra(SAVE_FROM)?.let(::File)
}

/** Calls [onPicked] with each answer meant for [purpose], and takes it so it is used once. */
@Composable
fun OnPicked(purpose: String, onPicked: (Uri?) -> Unit) {
    val cb by rememberUpdatedState(onPicked)
    LaunchedEffect(purpose) {
        Picks.pending.collect { p -> if (p != null && p.purpose == purpose) { Picks.pending.value = null; cb(p.uri) } }
    }
}

/**
 * Asks Android's photo picker or file chooser for something. Home itself can't do this: Android sends Home an
 * empty answer at once, before anything is chosen. This screen has no look of its own and runs in a task of its
 * own, so the answer arrives. What was chosen is copied into the cache (the right to read it ends when this
 * screen closes) and handed over through [Picks].
 */
class PickActivity : ComponentActivity() {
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

    private val document = registerForActivityResult(ActivityResultContracts.OpenDocument()) { done(it) }

    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { done(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // the picker is already open
        askedAt = SystemClock.elapsedRealtime()
        runCatching {
            when (Picks.kind(intent)) {
                PickKind.PHOTO -> runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { openGallery() }
                PickKind.FILE -> document.launch(arrayOf("*/*"))
                PickKind.SAVE -> save.launch(Picks.saveName(intent))
            }
        }.onFailure { done(null) }
    }

    private fun openGallery() {
        runCatching { gallery.launch("image/*") }.onFailure { done(null) }
    }

    private fun done(chosen: Uri?) {
        if (chosen == null) { Picks.saveFrom(intent)?.delete(); finishQuietly(); return }
        val purpose = Picks.purpose(intent)
        val kind = Picks.kind(intent)
        lifecycleScope.launch {
            val answer = withContext(Dispatchers.IO) { runCatching { if (kind == PickKind.SAVE) write(chosen) else keep(chosen) }.getOrNull() }
            Picks.pending.value = Picked(purpose, answer)
            finishQuietly()
        }
    }

    /** Copies what was chosen to `picked_<time>` in the cache and deletes older copies. */
    private fun keep(chosen: Uri): Uri {
        val f = File(cacheDir, "picked_${System.currentTimeMillis()}")
        contentResolver.openInputStream(chosen)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        cacheDir.listFiles { o -> o.name.startsWith("picked_") && o != f }?.forEach { it.delete() }
        return Uri.fromFile(f)
    }

    /** Writes the prepared file to the place chosen, then deletes the prepared file. */
    private fun write(chosen: Uri): Uri {
        val from = checkNotNull(Picks.saveFrom(intent))
        try {
            contentResolver.openOutputStream(chosen, "wt")!!.use { o -> from.inputStream().use { it.copyTo(o) } }
        } finally { from.delete() }
        return chosen
    }

    private fun finishQuietly() {
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
