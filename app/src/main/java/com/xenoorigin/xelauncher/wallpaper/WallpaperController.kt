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
import kotlinx.coroutines.sync.withLock
import com.xenoorigin.xelauncher.wallpaper.space.wallpaperZone
import java.io.File
import java.time.Instant
import java.time.ZoneId

enum class WallpaperTarget { HOME, LOCK, BOTH }

/** Xe owns the wallpaper: it draws it itself (so glass can blur it) and mirrors it to the system. */
class WallpaperController(
    private val context: Context,
    private val settings: SettingsStore,
    private val dir: File = File(context.filesDir, "wallpaper"),
    private val screenSize: () -> Pair<Int, Int> = { defaultScreenSize(context) },
    /** True when the phone's home wallpaper is still the one Xe last set (not changed in another app). */
    private val systemWallpaperIsOurs: (() -> Boolean)? = null,
    /** The same for a wallpaper Xe set on the lock screen alone. */
    private val lockWallpaperIsOurs: (() -> Boolean)? = null,
    /** The phone's time zone (the space wallpapers follow it unless another is chosen). */
    private val phoneZone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val idFile get() = File(dir, "system_id")
    private val lockIdFile get() = File(dir, "lock_id")
    /** "<space id> LOCK" or "<space id> BOTH": a space wallpaper Xe put on the lock screen, to keep its sky current. */
    private val skyLockFile get() = File(dir, "sky_lock")
    private fun isOurs(): Boolean = systemWallpaperIsOurs?.invoke() ?: runCatching {
        val mine = idFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: return@runCatching false
        WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) == mine
    }.getOrDefault(false)
    /**
     * The lock screen still shows what Xe put there: the wallpaper Xe recorded for it, or (sky set on both) no lock
     * wallpaper of its own while Home is still Xe's. A lock picture set since in another app is never Xe's.
     */
    private fun lockIsOurs(both: Boolean = false, homeOurs: Boolean = false): Boolean = lockWallpaperIsOurs?.invoke() ?: runCatching {
        val now = WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK)
        val mine = lockIdFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull()
        if (mine != null && now == mine) return@runCatching true
        both && now <= 0 && homeOurs
    }.getOrDefault(false)

    private val _current = MutableStateFlow<ImageBitmap?>(null)
    val current: StateFlow<ImageBitmap?> = _current.asStateFlow()
    private val _backdrop = MutableStateFlow<ImageBitmap?>(null)
    /** Small pre-blurred wallpaper for full-screen panels (drawer, search, settings): no live blur needed. */
    val backdrop: StateFlow<ImageBitmap?> = _backdrop.asStateFlow()
    private val _glassBackdrop = MutableStateFlow<ImageBitmap?>(null)
    /** Frosted wallpaper the Liquid Glass icons, dock, folders and widgets show through. */
    val glassBackdrop: StateFlow<ImageBitmap?> = _glassBackdrop.asStateFlow()

    private suspend fun render(p: WallpaperPreset, w: Int, h: Int, at: Instant = Instant.now()): Bitmap {
        drawing = p.id
        val s = settings.current()
        return WallpaperRenderer.render(
            context, p, w, h, com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint(s.asciiColor, s.accent.toInt()),
            at, wallpaperZone(s, phoneZone()),
        )
    }

    /** The picture the settings name: the chosen sea, or the saved photo. A photo that's gone becomes the dusk sea. */
    private suspend fun pictureFor(id: String, w: Int, h: Int): Bitmap {
        if (isPhoto(id)) {
            drawing = id
            val f = File(dir, id.removePrefix(PHOTO_PREFIX))
            BitmapFactory.decodeFile(f.path)?.let { return WallpaperRenderer.centerCrop(it, w, h) }
            settings.update { it.copy(wallpaperId = SEA_DUSK_ID) }
            return render(allWallpapers().byId(SEA_DUSK_ID)!!, w, h)
        }
        return render(allWallpapers().byId(resolveWallpaperId(id))!!, w, h)
    }

    /** Which wallpaper the picture being shown or set is (for tests; null for pictures from outside). */
    @Volatile private var drawing: String? = null

    /** For tests: the wallpaper last shown on Home and glass. */
    @Volatile internal var shownId: String? = null
        private set

    /** For tests: the wallpaper of each change of the phone's wallpaper. */
    internal val systemIds: MutableList<String?> = java.util.Collections.synchronizedList(mutableListOf())

    /**
     * One wallpaper change at a time: applying, restoring, recolouring and the sky's refresh all take turns, so a
     * slow refresh that began with the old wallpaper can never land after a new one was applied.
     */
    private val wallLock = kotlinx.coroutines.sync.Mutex()

    private fun show(bmp: Bitmap) {
        shownId = drawing
        _current.value = bmp.asImageBitmap()
        _backdrop.value = runCatching { WallpaperRenderer.backdrop(bmp).asImageBitmap() }.getOrNull()
        _glassBackdrop.value = runCatching { WallpaperRenderer.glassBackdrop(bmp).asImageBitmap() }.getOrNull()
    }
    private val file get() = File(dir, "current.png")

    /** For tests: how many times the system wallpaper was changed. */
    var systemWallpaperSetCount = 0
        private set

    /** For tests: where each change of the phone's wallpaper went. */
    internal val setTargets: MutableList<WallpaperTarget> = java.util.Collections.synchronizedList(mutableListOf())

    suspend fun restore() = withContext(Dispatchers.IO) { wallLock.withLock {
        val s = settings.current()
        // The built-in wallpapers got new art (2.3: the sea): redraw the one in use once.
        if (s.wallpaperArtVersion < ART_VERSION) {
            settings.update { it.copy(wallpaperArtVersion = ART_VERSION) }
            if (file.exists()) {
                val (w, h) = screenSize()
                val art = pictureFor(s.wallpaperId, w, h)
                // Never overwrite a wallpaper the person has since set in another app.
                if (isOurs()) applyBitmap(art, WallpaperTarget.HOME) else { save(art); show(art) }
                return@withLock
            }
        }
        val saved = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        if (saved != null) { show(saved); return@withLock }
        val (w, h) = screenSize()
        val bmp = pictureFor(s.wallpaperId, w, h)
        save(bmp)
        show(bmp)
    }
    }

    /** Draws [preset] and sets it on the phone; Home, lock screen or both. A lock-only wallpaper leaves Home as it is. */
    suspend fun apply(preset: WallpaperPreset, target: WallpaperTarget) = withContext(Dispatchers.IO) { wallLock.withLock {
        val (w, h) = screenSize()
        val now = Instant.now()
        applyBitmap(render(preset, w, h, now), target)
        settings.update { it.copy(wallpaperArtVersion = ART_VERSION) }
        if (target != WallpaperTarget.HOME) {
            runCatching { if (preset is WallpaperPreset.Space) { dir.mkdirs(); skyLockFile.writeText("${preset.id} ${target.name}") } else skyLockFile.delete() }
        } else lockKeepsItsSky()
        if (preset is WallpaperPreset.Space) skyKey = skyKeyFor(now)
        _skyChanged.value++
        if (target == WallpaperTarget.LOCK) return@withLock
        settings.update { it.copy(wallpaperId = preset.id, liveOnHome = true) }
    }
    }

    /** Draws the wallpaper the settings name and sets it on Home (after restoring a backup). */
    suspend fun applyCurrent() = withContext(Dispatchers.IO) { wallLock.withLock {
        val (w, h) = screenSize()
        applyBitmap(pictureFor(settings.current().wallpaperId, w, h), WallpaperTarget.HOME)
        settings.update { it.copy(wallpaperArtVersion = ART_VERSION, liveOnHome = true) }
    }
    }

    /**
     * Makes a picture from the gallery the wallpaper: cropped to fill the screen and kept in Xe's folder, so it
     * survives restarts. Home, lock screen or both, like the seas. False when the picture can't be read.
     */
    suspend fun importPhoto(
        uri: android.net.Uri,
        target: WallpaperTarget,
        /** The part of the photo to use (fractions, from [photoCrop]); null = cover the screen from the middle. */
        crop: androidx.compose.ui.geometry.Rect? = null,
    ): Boolean = withContext(Dispatchers.IO) { wallLock.withLock {
        drawing = null
        val (w, h) = screenSize()
        // read enough pixels for the zoomed part to stay sharp, but never more than 3x the screen (big photos run out of memory)
        val zoom = crop?.let { 1f / minOf(it.width, it.height).coerceIn(.01f, 1f) }?.coerceAtMost(3f) ?: 1f
        val src = runCatching { decodeScaled(uri, (w * zoom).toInt(), (h * zoom).toInt()) }.getOrNull() ?: return@withLock false
        val bmp = if (crop == null) WallpaperRenderer.centerCrop(src, w, h) else cropTo(src, crop, w, h)
        applyBitmap(bmp, target)
        if (target != WallpaperTarget.HOME) skyLockFile.delete() else lockKeepsItsSky()
        _skyChanged.value++
        if (target == WallpaperTarget.LOCK) return@withLock true
        val name = "photo_${System.currentTimeMillis()}.jpg"
        dir.mkdirs()
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        dir.listFiles { f -> f.name.startsWith("photo_") && f.name != name }?.forEach { it.delete() }
        settings.update { it.copy(wallpaperId = PHOTO_PREFIX + name, liveOnHome = true, wallpaperArtVersion = ART_VERSION) }
        true
    }
    }

    /** The [crop] part of [src] (fractions), scaled to [w]×[h]. */
    private fun cropTo(src: Bitmap, crop: androidx.compose.ui.geometry.Rect, w: Int, h: Int): Bitmap {
        val r = android.graphics.Rect(
            (crop.left * src.width).toInt().coerceIn(0, src.width - 1), (crop.top * src.height).toInt().coerceIn(0, src.height - 1),
            (crop.right * src.width).toInt().coerceIn(1, src.width), (crop.bottom * src.height).toInt().coerceIn(1, src.height),
        )
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).drawBitmap(src, r, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Reads [uri] at no more than about twice the screen size, so a 50-megapixel photo doesn't run out of memory. */
    private fun decodeScaled(uri: android.net.Uri, w: Int, h: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    /** Redraws the wallpaper in use (after the ASCII colours or the accent changed), where Xe set it. */
    suspend fun redraw() = withContext(Dispatchers.IO) { wallLock.withLock {
        val s = settings.current()
        // A photo has no ASCII to recolour.
        if (!s.liveOnHome || isPhoto(s.wallpaperId)) return@withLock
        val (w, h) = screenSize()
        val bmp = pictureFor(s.wallpaperId, w, h)
        if (isOurs()) applyBitmap(bmp, WallpaperTarget.HOME) else { save(bmp); show(bmp) }
    }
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
                setTargets += target
                systemIds += drawing
                if (id > 0) runCatching { dir.mkdirs(); (if (target == WallpaperTarget.LOCK) lockIdFile else idFile).writeText(id.toString()) }
            }
    }

    /**
     * A sky set on Home and lock together, then something else on Home alone: Android keeps the sky on the lock
     * screen as a wallpaper of its own, so from now on Xe refreshes it there by itself.
     */
    private fun lockKeepsItsSky() = runCatching {
        val line = skyLockFile.takeIf { it.exists() }?.readText()?.trim()?.split(' ') ?: return@runCatching
        if (line.getOrNull(1) != WallpaperTarget.BOTH.name) return@runCatching
        skyLockFile.writeText("${line[0]} ${WallpaperTarget.LOCK.name}")
        if (lockWallpaperIsOurs == null) {
            val id = WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK)
            if (id > 0) lockIdFile.writeText(id.toString())
        }
    }

    /** True when the phone's Home or lock wallpaper is still a sky Xe set (else there is nothing to keep current). */
    suspend fun skyStillOurs(): Boolean = withContext(Dispatchers.IO) {
        val s = settings.current()
        val homeOurs = isOurs()
        if (s.liveOnHome && spaceWallpapers().byId(resolveWallpaperId(s.wallpaperId)) != null && homeOurs) return@withContext true
        val line = runCatching { skyLockFile.takeIf { it.exists() }?.readText()?.trim()?.split(' ') }.getOrNull() ?: return@withContext false
        spaceWallpapers().byId(line.getOrNull(0) ?: "") != null && lockIsOurs(line.getOrNull(1) == WallpaperTarget.BOTH.name, homeOurs)
    }

    /** True when a space wallpaper is on Home or Xe put one on the lock screen: then the sky must be kept current. */
    suspend fun hasSky(): Boolean = withContext(Dispatchers.IO) {
        val s = settings.current()
        val home = s.liveOnHome && spaceWallpapers().byId(resolveWallpaperId(s.wallpaperId)) != null
        val lock = runCatching { skyLockFile.takeIf { it.exists() }?.readText()?.trim()?.split(' ')?.getOrNull(0) }.getOrNull()?.let { spaceWallpapers().byId(it) } != null
        home || lock
    }

    private val _skyChanged = MutableStateFlow(0)
    /** Bumped whenever the wallpaper is set (also on the lock screen alone, which changes no setting). */
    val skyChanged: StateFlow<Int> = _skyChanged.asStateFlow()

    /** The quarter hour of the sky last drawn (zone, date, bucket), so the sky is redrawn at most once per bucket. */
    @Volatile private var skyKey: String? = null

    private suspend fun skyKeyFor(now: Instant): String {
        val zone = wallpaperZone(settings.current(), phoneZone())
        val local = now.atZone(zone)
        return "${zone.id}|${local.toLocalDate()}|${skyBucket(local.hour * 60 + local.minute)}"
    }

    /**
     * Redraws a space wallpaper for the sky at [now] (at most once per quarter hour unless [force]): Xe's own copy
     * for Home and glass, and the phone's wallpaper (Home, and the lock screen when Xe put space there) as long as
     * it is still Xe's. True when something was redrawn. Seas and photos don't change with the sky.
     */
    suspend fun refreshSky(now: Instant = Instant.now(), force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        // one at a time: Home coming back, the job and a zone change can ask together; the sky is drawn once
        wallLock.withLock { refreshSkyLocked(now, force) }
    }

    private suspend fun refreshSkyLocked(now: Instant, force: Boolean): Boolean {
        val s = settings.current()
        val home = if (s.liveOnHome) spaceWallpapers().byId(resolveWallpaperId(s.wallpaperId)) else null
        val lockLine = runCatching { skyLockFile.takeIf { it.exists() }?.readText()?.trim()?.split(' ') }.getOrNull()
        var lock = lockLine?.getOrNull(0)?.let { spaceWallpapers().byId(it) }
        val lockBoth = lockLine?.getOrNull(1) == WallpaperTarget.BOTH.name
        if (home == null && lock == null) return false
        val key = skyKeyFor(now)
        if (!force && key == skyKey) return false
        val (w, h) = screenSize()
        val homeOurs = isOurs()
        // a lock screen the person has since changed is never written again, and no longer followed
        if (lock != null && !lockIsOurs(lockBoth, homeOurs)) { runCatching { skyLockFile.delete() }; lock = null; _skyChanged.value++ }
        var drew = false
        if (home != null) {
            val both = lockBoth && lock?.id == home.id && homeOurs
            val bmp = render(home, w, h, now)
            // the settings may have changed while it drew (a restored backup, another screen): then it isn't shown
            val still = settings.current().let { it.liveOnHome && resolveWallpaperId(it.wallpaperId) == home.id }
            if (!still) return drew
            if (homeOurs) applyBitmap(bmp, if (both) WallpaperTarget.BOTH else WallpaperTarget.HOME) else { save(bmp); show(bmp) }
            drew = true
            if (both) lock = null
        }
        // the lock screen on its own: set alone, or left with the sky when Home was changed elsewhere
        if (lock != null) {
            applyBitmap(render(lock, w, h, now), WallpaperTarget.LOCK)
            drew = true
        }
        // only a sky really drawn counts: after a failure the next call tries again
        skyKey = key
        return drew
    }

    /** Removes what 2.2 kept and 2.3 no longer uses: pictures imported from the gallery. */
    fun deleteLegacyFiles() {
        dir.listFiles { f -> f.name.startsWith("imported_") }?.forEach { it.delete() }
    }

    fun currentFile(): File? = file.takeIf { it.exists() }

    private fun save(bmp: Bitmap) {
        dir.mkdirs()
        // a file of its own per save, so two saves at once never write into each other
        val tmp = File.createTempFile("current", ".tmp", dir)
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(file)) tmp.delete()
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
