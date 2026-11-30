package com.xenoorigin.xelauncher.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.xenoorigin.xelauncher.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

enum class WallpaperTarget { HOME, LOCK, BOTH }

/** Xe owns the wallpaper: it draws it itself (so glass can blur it) and mirrors it to the system. */
class WallpaperController(
    private val context: Context,
    private val settings: SettingsStore,
    private val dir: File = File(context.filesDir, "wallpaper"),
    private val screenSize: () -> Pair<Int, Int> = { defaultScreenSize(context) },
    /** True when the phone's home wallpaper is still the one Xe last set (not changed in another app). */
    private val systemWallpaperIsOurs: (() -> Boolean)? = null,
) {
    private val idFile get() = File(dir, "system_id")
    private fun isOurs(): Boolean = systemWallpaperIsOurs?.invoke() ?: runCatching {
        val mine = idFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: return@runCatching false
        WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) == mine
    }.getOrDefault(false)

    private val _current = MutableStateFlow<ImageBitmap?>(null)
    val current: StateFlow<ImageBitmap?> = _current.asStateFlow()
    private val _backdrop = MutableStateFlow<ImageBitmap?>(null)
    /** Small pre-blurred wallpaper for full-screen panels (drawer, search, settings): no live blur needed. */
    val backdrop: StateFlow<ImageBitmap?> = _backdrop.asStateFlow()
    private val _glassBackdrop = MutableStateFlow<ImageBitmap?>(null)
    /** Frosted wallpaper the Liquid Glass icons, dock, folders and widgets show through. */
    val glassBackdrop: StateFlow<ImageBitmap?> = _glassBackdrop.asStateFlow()

    private suspend fun render(p: WallpaperPreset, w: Int, h: Int): Bitmap {
        val s = settings.current()
        return WallpaperRenderer.render(context, p, w, h, com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint(s.asciiColor, s.accent.toInt()))
    }

    private fun show(bmp: Bitmap) {
        _current.value = bmp.asImageBitmap()
        _backdrop.value = runCatching { WallpaperRenderer.backdrop(bmp).asImageBitmap() }.getOrNull()
        _glassBackdrop.value = runCatching { WallpaperRenderer.glassBackdrop(bmp).asImageBitmap() }.getOrNull()
    }
    private val file get() = File(dir, "current.png")

    /** For tests: how many times the system wallpaper was changed. */
    var systemWallpaperSetCount = 0
        private set

    suspend fun restore() = withContext(Dispatchers.IO) {
        val s = settings.current()
        // The built-in wallpapers got new art (2.3: the sea): redraw the one in use once.
        if (s.wallpaperArtVersion < ART_VERSION) {
            settings.update { it.copy(wallpaperArtVersion = ART_VERSION) }
            if (file.exists()) {
                val (w, h) = screenSize()
                val art = render(allWallpapers().byId(resolveWallpaperId(s.wallpaperId))!!, w, h)
                // Never overwrite a wallpaper the person has since set in another app.
                if (isOurs()) applyBitmap(art, WallpaperTarget.HOME) else { save(art); show(art) }
                return@withContext
            }
        }
        val saved = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        if (saved != null) { show(saved); return@withContext }
        val (w, h) = screenSize()
        val bmp = render(allWallpapers().byId(resolveWallpaperId(s.wallpaperId))!!, w, h)
        save(bmp)
        show(bmp)
    }

    /** Draws [preset] and sets it on the phone; Home, lock screen or both. A lock-only wallpaper leaves Home as it is. */
    suspend fun apply(preset: WallpaperPreset, target: WallpaperTarget) = withContext(Dispatchers.IO) {
        val (w, h) = screenSize()
        applyBitmap(render(preset, w, h), target)
        settings.update { it.copy(wallpaperArtVersion = ART_VERSION) }
        if (target == WallpaperTarget.LOCK) return@withContext
        settings.update { it.copy(wallpaperId = preset.id, liveOnHome = true) }
    }

    /** Draws the wallpaper the settings name and sets it on Home (after restoring a backup). */
    suspend fun applyCurrent() = withContext(Dispatchers.IO) {
        val s = settings.current()
        apply(allWallpapers().byId(resolveWallpaperId(s.wallpaperId))!!, WallpaperTarget.HOME)
    }

    /** Redraws the wallpaper in use (after the ASCII colours or the accent changed), where Xe set it. */
    suspend fun redraw() = withContext(Dispatchers.IO) {
        val s = settings.current()
        if (!s.liveOnHome) return@withContext
        val (w, h) = screenSize()
        val bmp = render(allWallpapers().byId(resolveWallpaperId(s.wallpaperId))!!, w, h)
        if (isOurs()) applyBitmap(bmp, WallpaperTarget.HOME) else { save(bmp); show(bmp) }
    }

    /** Applies an already-rendered bitmap (used by Xe Studio and imports). */
    suspend fun applyBitmap(bmp: Bitmap, target: WallpaperTarget) = withContext(Dispatchers.IO) {
        if (target != WallpaperTarget.LOCK) {
            save(bmp)
            show(bmp)
        }
        val flags = when (target) {
            WallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
            WallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
            WallpaperTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
        }
        runCatching { WallpaperManager.getInstance(context).setBitmap(bmp, null, true, flags) }
            .onSuccess { id ->
                systemWallpaperSetCount++
                if (target != WallpaperTarget.LOCK && id > 0) runCatching { dir.mkdirs(); idFile.writeText(id.toString()) }
            }
    }

    /** Removes what 2.2 kept and 2.3 no longer uses: pictures imported from the gallery. */
    fun deleteLegacyFiles() {
        dir.listFiles { f -> f.name.startsWith("imported_") }?.forEach { it.delete() }
    }

    fun currentFile(): File? = file.takeIf { it.exists() }

    private fun save(bmp: Bitmap) {
        dir.mkdirs()
        val tmp = File(dir, "current.tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(file)
    }

    companion object {
        /** Bumped when the built-in wallpapers are redrawn with new art. */
        const val ART_VERSION = 3
        fun defaultScreenSize(context: Context): Pair<Int, Int> {
            val wm = context.getSystemService(WindowManager::class.java)
            val (w, h) = if (android.os.Build.VERSION.SDK_INT >= 30) {
                wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
            } else {
                @Suppress("DEPRECATION")
                android.util.DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
            }
            return minOf(w, h) to maxOf(w, h)
        }
    }
}
