package com.xenoorigin.xelauncher.wallpaper

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.graphics.asAndroidBitmap

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WallpaperControllerTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val size = { 90 to 195 }

    @Test fun apply_writesFile_persistsId_andIsRestoredByNewInstance() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_test-${System.nanoTime()}")
        val dir = File(ctx.filesDir, "wp-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, dir, size)
        c.apply(allWallpapers().byId("sea_storm")!!, WallpaperTarget.HOME)
        assertThat(File(dir, "current.png").exists()).isTrue()
        assertThat(settings.current().wallpaperId).isEqualTo("sea_storm")
        val again = WallpaperController(ctx, settings, dir, size)
        again.restore()
        assertThat(again.current.value!!.width).isEqualTo(90)
        sc.cancel()
    }

    @Test fun restore_withNothingSaved_rendersDefaultWithoutTouchingSystemWallpaper() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_test2-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size)
        c.restore()
        assertThat(c.current.value).isNotNull()
        assertThat(c.systemWallpaperSetCount).isEqualTo(0)
        sc.cancel()
    }

    @Test fun oldArtIsRedrawnOnceAsTheSea() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_art-${System.nanoTime()}")
        val dir = File(ctx.filesDir, "wp-${System.nanoTime()}").apply { mkdirs() }
        // a 2.2 wallpaper picture: plain red
        android.graphics.Bitmap.createBitmap(90, 195, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
            .let { b -> File(dir, "current.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        settings.update { it.copy(wallpaperArtVersion = 2) }
        val c = WallpaperController(ctx, settings, dir, size, systemWallpaperIsOurs = { true })
        c.restore()
        val px = c.current.value!!.asAndroidBitmap().getPixel(45, 4)
        assertThat(px).isNotEqualTo(android.graphics.Color.RED)
        assertThat(settings.current().wallpaperArtVersion).isEqualTo(WallpaperController.ART_VERSION)
        assertThat(c.systemWallpaperSetCount).isEqualTo(1)
        sc.cancel()
    }

    @Test fun glassBackdropIsSmallBlurredAndBrighter() {
        val src = android.graphics.Bitmap.createBitmap(900, 1950, android.graphics.Bitmap.Config.ARGB_8888)
        for (x in 0 until 900) { val c = if ((x / 10) % 2 == 0) android.graphics.Color.BLACK else android.graphics.Color.WHITE; for (y in 0 until 1950 step 13) src.setPixel(x, y, c) }
        android.graphics.Canvas(src).let { cv -> for (x in 0 until 90) cv.drawRect((x * 10).toFloat(), 0f, (x * 10 + 10).toFloat(), 1950f, android.graphics.Paint().apply { color = if (x % 2 == 0) android.graphics.Color.BLACK else android.graphics.Color.WHITE }) }
        fun lum(b: android.graphics.Bitmap): Double { var t = 0.0; var n = 0; for (y in 0 until b.height step 7) for (x in 0 until b.width step 3) { t += android.graphics.Color.red(b.getPixel(x, y)); n++ }; return t / n }
        val g = WallpaperRenderer.glassBackdrop(src)
        assertThat(g.width).isEqualTo(720) // 2.2: sharp enough for the GPU lens to bend detail
        assertThat(lum(g)).isGreaterThan(lum(src))
        assertThat(lum(g)).isLessThan(lum(src) * 1.06 + 1) // Clear glass: only a touch brighter (4 %)
        var maxStep = 0
        val y = g.height / 2
        for (x in 1 until g.width) maxStep = maxOf(maxStep, kotlin.math.abs(android.graphics.Color.red(g.getPixel(x, y)) - android.graphics.Color.red(g.getPixel(x - 1, y))))
        assertThat(maxStep).isLessThan(128)
    }

    @Test fun controllerPublishesGlassBackdrop() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_gb-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size)
        c.apply(allWallpapers().first(), WallpaperTarget.HOME)
        assertThat(c.glassBackdrop.value).isNotNull()
        sc.cancel()
    }

    @Test fun lockOnly_doesNotOverwriteHome() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_lo-${System.nanoTime()}")
        val dir = File(ctx.filesDir, "wp-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, dir, size)
        c.apply(allWallpapers().byId("sea_dusk")!!, WallpaperTarget.HOME)
        val home = File(dir, "current.png").readBytes()
        c.apply(allWallpapers().byId("sea_night")!!, WallpaperTarget.LOCK)
        assertThat(File(dir, "current.png").readBytes()).isEqualTo(home)
        assertThat(settings.current().wallpaperId).isEqualTo("sea_dusk")
        sc.cancel()
    }

    @Test fun legacyImportsAreDeleted() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_leg-${System.nanoTime()}")
        val dir = File(ctx.filesDir, "wp-${System.nanoTime()}").apply { mkdirs() }
        File(dir, "imported_1.jpg").writeText("x"); File(dir, "imported_2.jpg").writeText("x"); File(dir, "current.png").writeText("x")
        WallpaperController(ctx, settings, dir, size).deleteLegacyFiles()
        assertThat(dir.list()!!.toList()).containsExactly("current.png")
        sc.cancel()
    }

    // A 2.2 backup carries a picture of an old wallpaper; after restoring, Home must show the sea its settings name.
    @Test fun applyCurrentDrawsTheSettingsWallpaper() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_cur-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size)
        settings.update { it.copy(wallpaperId = "sea_night") }
        c.applyCurrent()
        val top = c.current.value!!.asAndroidBitmap().getPixel(45, 10)
        assertThat(android.graphics.Color.red(top) + android.graphics.Color.green(top) + android.graphics.Color.blue(top)).isLessThan(240)
        assertThat(c.systemWallpaperSetCount).isEqualTo(1)
        sc.cancel()
    }

    private fun redPhoto(): android.net.Uri {
        val f = File(ctx.cacheDir, "pick-${System.nanoTime()}.jpg")
        android.graphics.Bitmap.createBitmap(300, 200, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
            .let { b -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) } }
        return android.net.Uri.fromFile(f)
    }

    @Test fun aGalleryPhotoBecomesTheWallpaperAndSurvivesARestart() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_photo-${System.nanoTime()}")
        val dir = File(ctx.filesDir, "wp-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, dir, size)
        assertThat(c.importPhoto(redPhoto(), WallpaperTarget.HOME)).isTrue()
        val id = settings.current().wallpaperId
        assertThat(isPhoto(id)).isTrue()
        assertThat(File(dir, id.removePrefix("photo:")).exists()).isTrue()
        // fills the screen, cropped, not stretched
        val shown = c.current.value!!.asAndroidBitmap()
        assertThat(shown.width to shown.height).isEqualTo(90 to 195)
        assertThat(android.graphics.Color.red(shown.getPixel(45, 97))).isGreaterThan(200)
        // a later start (and the 2.3 redraw of built-in art) keeps the photo
        settings.update { it.copy(wallpaperArtVersion = 2) }
        val again = WallpaperController(ctx, settings, dir, size, systemWallpaperIsOurs = { true })
        again.restore()
        assertThat(android.graphics.Color.red(again.current.value!!.asAndroidBitmap().getPixel(45, 97))).isGreaterThan(200)
        assertThat(settings.current().wallpaperId).isEqualTo(id)
        sc.cancel()
    }

    @Test fun aNewPhotoReplacesTheOldFile() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_photo2-${System.nanoTime()}")
        val dir = File(ctx.filesDir, "wp-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, dir, size)
        c.importPhoto(redPhoto(), WallpaperTarget.HOME); c.importPhoto(redPhoto(), WallpaperTarget.HOME)
        assertThat(dir.list()!!.count { it.startsWith("photo_") }).isEqualTo(1)
        sc.cancel()
    }

    @Test fun lockOnlyPhotoLeavesHomeAlone() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_photo3-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size)
        c.importPhoto(redPhoto(), WallpaperTarget.LOCK)
        assertThat(settings.current().wallpaperId).isEqualTo("sea_dusk")
        sc.cancel()
    }

    @Test fun aMissingPhotoFallsBackToTheSea() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_photo4-${System.nanoTime()}")
        settings.update { it.copy(wallpaperId = "photo:photo_gone.jpg") }
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size)
        c.applyCurrent()
        assertThat(c.current.value).isNotNull()
        assertThat(settings.current().wallpaperId).isEqualTo("sea_dusk")
        sc.cancel()
    }

    @Test fun anUnreadablePickIsRefused() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_photo5-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size)
        val junk = File(ctx.cacheDir, "junk.jpg").apply { writeText("not a picture") }
        assertThat(c.importPhoto(android.net.Uri.fromFile(junk), WallpaperTarget.HOME)).isFalse()
        assertThat(settings.current().wallpaperId).isEqualTo("sea_dusk")
        sc.cancel()
    }

    @Test fun aFramedPhotoUsesOnlyThePartChosen() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_frame-${System.nanoTime()}")
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size)
        // left half red, right half blue
        val f = File(ctx.cacheDir, "two-${System.nanoTime()}.png")
        android.graphics.Bitmap.createBitmap(400, 400, android.graphics.Bitmap.Config.ARGB_8888).apply {
            android.graphics.Canvas(this).apply { drawColor(android.graphics.Color.RED); drawRect(200f, 0f, 400f, 400f, android.graphics.Paint().apply { color = android.graphics.Color.BLUE }) }
        }.let { b -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        c.importPhoto(android.net.Uri.fromFile(f), WallpaperTarget.HOME, androidx.compose.ui.geometry.Rect(.55f, 0f, .95f, 1f))
        val px = c.current.value!!.asAndroidBitmap().getPixel(45, 97)
        assertThat(android.graphics.Color.blue(px)).isGreaterThan(200)
        assertThat(android.graphics.Color.red(px)).isLessThan(60)
        sc.cancel()
    }

    // ---- space wallpapers: the phone's copy follows the sky every quarter hour ----

    private fun spaceController(id: String, ours: () -> Boolean, lockOurs: () -> Boolean = { false }): Triple<WallpaperController, SettingsStore, CoroutineScope> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_sky-${System.nanoTime()}")
        runBlocking { settings.update { it.copy(wallpaperId = id, wallpaperZone = "Asia/Bangkok", liveOnHome = true) } }
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), size, systemWallpaperIsOurs = ours, lockWallpaperIsOurs = lockOurs)
        return Triple(c, settings, sc)
    }

    private fun bkk(hhmm: String) = java.time.OffsetDateTime.parse("2026-12-01T${hhmm}:00+07:00").toInstant()

    @Test fun refreshSky_redrawsOncePerQuarterHour() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("space_earth", { true })
        assertThat(c.refreshSky(bkk("10:00"))).isTrue()
        assertThat(c.systemWallpaperSetCount).isEqualTo(1)
        assertThat(c.refreshSky(bkk("10:05"))).isFalse()
        assertThat(c.systemWallpaperSetCount).isEqualTo(1)
        assertThat(c.refreshSky(bkk("10:16"))).isTrue()
        assertThat(c.systemWallpaperSetCount).isEqualTo(2)
        assertThat(c.refreshSky(bkk("10:17"), force = true)).isTrue()
        sc.cancel()
    }

    @Test fun refreshSky_seaWallpaper_doesNothing() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("sea_dusk", { true })
        assertThat(c.refreshSky(bkk("10:00"))).isFalse()
        assertThat(c.systemWallpaperSetCount).isEqualTo(0)
        assertThat(c.current.value).isNull()
        sc.cancel()
    }

    @Test fun refreshSky_notOurs_keepsOtherAppsWallpaper() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("space_moon", { false })
        assertThat(c.refreshSky(bkk("23:00"))).isTrue()
        assertThat(c.systemWallpaperSetCount).isEqualTo(0)
        assertThat(c.current.value).isNotNull()
        sc.cancel()
    }

    /** Mean blue around the middle of Earth on the Earth wallpaper. */
    private fun middleBlue(c: WallpaperController): Double {
        val b = c.current.value!!.asAndroidBitmap()
        val cy = (b.height * com.xenoorigin.xelauncher.wallpaper.space.SpacePainter.EARTH_CY).toInt()
        var t = 0.0; var n = 0
        for (y in cy - 8..cy + 8) for (x in b.width / 2 - 8..b.width / 2 + 8) { t += android.graphics.Color.blue(b.getPixel(x, y)); n++ }
        return t / n
    }

    @Test fun refreshSky_drawsTheRealSky() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("space_earth", { false })
        c.refreshSky(bkk("12:10"))
        val noon = middleBlue(c)
        c.refreshSky(bkk("00:10"))
        val night = middleBlue(c)
        assertThat(noon).isGreaterThan(night + 15)
        sc.cancel()
    }

    @Test fun refreshSky_lockScreenSpaceIsKeptCurrentToo() = runBlocking<Unit> {
        val (c, settings, sc) = spaceController("sea_dusk", { true }, lockOurs = { true })
        c.apply(allWallpapers().byId("space_orbit")!!, WallpaperTarget.LOCK)
        val before = c.systemWallpaperSetCount
        assertThat(settings.current().wallpaperId).isEqualTo("sea_dusk")
        assertThat(c.refreshSky(bkk("10:00"), force = true)).isTrue()
        assertThat(c.systemWallpaperSetCount).isEqualTo(before + 1)
        sc.cancel()
    }

    @Test fun refreshSky_lockReplacedElsewhere_isLeftAlone() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("sea_dusk", { true }, lockOurs = { false })
        c.apply(allWallpapers().byId("space_orbit")!!, WallpaperTarget.LOCK)
        val before = c.systemWallpaperSetCount
        assertThat(c.refreshSky(bkk("10:00"), force = true)).isFalse()
        assertThat(c.systemWallpaperSetCount).isEqualTo(before)
        sc.cancel()
    }

    // Earth on Home and lock, then a sea on Home only: Android keeps the sky on the lock screen, and Xe keeps it current.
    @Test fun refreshSky_bothThenSeaOnHome_lockSkyStaysCurrent() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("sea_dusk", { true }, lockOurs = { true })
        c.apply(allWallpapers().byId("space_earth")!!, WallpaperTarget.BOTH)
        c.apply(allWallpapers().byId("sea_storm")!!, WallpaperTarget.HOME)
        assertThat(c.hasSky()).isTrue()
        val before = c.systemWallpaperSetCount
        assertThat(c.refreshSky(bkk("10:00"), force = true)).isTrue()
        assertThat(c.systemWallpaperSetCount).isEqualTo(before + 1)
        sc.cancel()
    }

    // ---- review fixes (2.4) ----

    // 1: Home and lock got the sky; then the person set their own lock picture. Xe must stop writing the lock screen.
    @Test fun refreshSky_bothSky_lockReplaced_writesHomeOnly_andForgetsTheLock() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("sea_dusk", { true }, lockOurs = { false })
        c.apply(allWallpapers().byId("space_earth")!!, WallpaperTarget.BOTH)
        assertThat(c.refreshSky(bkk("10:00"), force = true)).isTrue()
        assertThat(c.setTargets.last()).isEqualTo(WallpaperTarget.HOME)
        // the sky on Home stays; the lock screen is no longer Xe's to refresh
        c.apply(allWallpapers().byId("sea_night")!!, WallpaperTarget.HOME)
        assertThat(c.hasSky()).isFalse()
        sc.cancel()
    }

    // 7: Home and lock got the sky; Home was changed in another app; the lock screen is still Xe's: keep it current.
    @Test fun refreshSky_bothSky_homeReplaced_lockStillOurs_refreshesTheLock() = runBlocking<Unit> {
        val (c, _, sc) = spaceController("sea_dusk", { false }, lockOurs = { true })
        c.apply(allWallpapers().byId("space_moon")!!, WallpaperTarget.BOTH)
        val before = c.setTargets.size
        assertThat(c.refreshSky(bkk("10:00"), force = true)).isTrue()
        assertThat(c.setTargets.drop(before)).containsExactly(WallpaperTarget.LOCK)
        sc.cancel()
    }

    private fun slowController(fail: java.util.concurrent.atomic.AtomicInteger? = null, renders: java.util.concurrent.atomic.AtomicInteger): Triple<WallpaperController, SettingsStore, CoroutineScope> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_slow-${System.nanoTime()}")
        runBlocking { settings.update { it.copy(wallpaperId = "space_orbit", wallpaperZone = "Asia/Bangkok") } }
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), {
            renders.incrementAndGet()
            if (fail != null && fail.getAndDecrement() > 0) error("out of memory for a moment")
            Thread.sleep(300); 90 to 195
        }, systemWallpaperIsOurs = { false })
        return Triple(c, settings, sc)
    }

    // 5: two callers at once (the job and Home coming back) draw the quarter hour once.
    @Test fun refreshSky_concurrentCallers_drawOnce() = runBlocking<Unit> {
        val renders = java.util.concurrent.atomic.AtomicInteger()
        val (c, _, sc) = slowController(renders = renders)
        val a = sc.async { c.refreshSky(bkk("10:00")) }
        val b = sc.async { c.refreshSky(bkk("10:01")) }
        assertThat(listOf(a.await(), b.await()).count { it }).isEqualTo(1)
        assertThat(renders.get()).isEqualTo(1)
        sc.cancel()
    }

    // 6: a redraw that failed is tried again in the same quarter hour.
    @Test fun refreshSky_failure_isRetried() = runBlocking<Unit> {
        val renders = java.util.concurrent.atomic.AtomicInteger()
        val (c, _, sc) = slowController(java.util.concurrent.atomic.AtomicInteger(1), renders)
        assertThat(runCatching { c.refreshSky(bkk("10:00")) }.getOrDefault(false)).isFalse()
        assertThat(c.refreshSky(bkk("10:02"))).isTrue()
        sc.cancel()
    }

    // B (beta1): Home showed Orbit while glass and the phone's wallpaper showed the Moon. A sky refresh that began with
    // the old settings (Moon) and finished after the person applied Orbit must not leave the Moon anywhere.
    @Test fun refreshSkyRacingApply_endsOnTheAppliedWallpaper() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_race-${System.nanoTime()}")
        settings.update { it.copy(wallpaperId = "space_moon", wallpaperZone = "Asia/Bangkok") }
        val calls = java.util.concurrent.atomic.AtomicInteger()
        // the first drawing (the refresh) is slow, the second (apply) quick: the refresh would land last
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), {
            if (calls.getAndIncrement() == 0) Thread.sleep(900) else Thread.sleep(50)
            90 to 195
        }, systemWallpaperIsOurs = { true })
        val refresh = sc.async { c.refreshSky(force = true) }
        Thread.sleep(150)
        c.apply(allWallpapers().byId("space_orbit")!!, WallpaperTarget.HOME)
        refresh.await()
        assertThat(settings.current().wallpaperId).isEqualTo("space_orbit")
        assertThat(c.shownId).isEqualTo("space_orbit")
        assertThat(c.systemIds.last()).isEqualTo("space_orbit")
        sc.cancel()
    }

    // a refresh that finds the settings changed while it drew throws its picture away
    @Test fun refreshSky_dropsAPictureOfAWallpaperNoLongerChosen() = runBlocking<Unit> {
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsStore(ctx, sc, "wp_drop-${System.nanoTime()}")
        settings.update { it.copy(wallpaperId = "space_moon", wallpaperZone = "Asia/Bangkok") }
        val c = WallpaperController(ctx, settings, File(ctx.filesDir, "wp-${System.nanoTime()}"), {
            // the settings change behind the controller's back (a backup restored, another screen) while it draws
            runBlocking { settings.update { it.copy(wallpaperId = "sea_night") } }
            90 to 195
        }, systemWallpaperIsOurs = { true })
        c.refreshSky(force = true)
        assertThat(c.systemIds).doesNotContain("space_moon")
        assertThat(c.shownId).isNotEqualTo("space_moon")
        sc.cancel()
    }
}
