package com.xenoorigin.xelauncher.settings.ui

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.backup.BackupManager
import com.xenoorigin.xelauncher.design.LocalXeScheme
import com.xenoorigin.xelauncher.design.XeType
import com.xenoorigin.xelauncher.di.AppGraph
import com.xenoorigin.xelauncher.wallpaper.WallpaperTarget
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(graph: AppGraph, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember {
        // The restored settings name one of the seas: draw that, not the picture in the backup (2.2's may be a removed wallpaper).
        BackupManager(graph.db, graph.settings, { graph.wallpaper.currentFile() }, { f ->
            // A photo wallpaper comes back from the picture in the backup; a sea is simply drawn again.
            if (com.xenoorigin.xelauncher.wallpaper.isPhoto(graph.settings.current().wallpaperId)) {
                graph.wallpaper.importPhoto(android.net.Uri.fromFile(f), WallpaperTarget.HOME)
            } else graph.wallpaper.applyCurrent()
        })
    }
    val saved = stringResource(R.string.backup_done); val restored = stringResource(R.string.restore_done); val failed = stringResource(R.string.restore_failed)
    // Android's file chooser can't answer Home itself, so PickActivity asks and hands the answer back.
    com.xenoorigin.xelauncher.wallpaper.OnPicked(com.xenoorigin.xelauncher.wallpaper.PICK_BACKUP_SAVE) { uri ->
        Toast.makeText(ctx, if (uri != null) saved else failed, Toast.LENGTH_SHORT).show()
    }
    com.xenoorigin.xelauncher.wallpaper.OnPicked(com.xenoorigin.xelauncher.wallpaper.PICK_BACKUP_OPEN) { uri ->
        scope.launch {
            val r = if (uri == null) Result.failure(IllegalStateException("unreadable"))
            else runCatching { ctx.contentResolver.openInputStream(uri)!!.use { manager.import(it) } }.getOrElse { Result.failure(it) }
            uri?.path?.let { java.io.File(it).delete() }
            // A backup from a phone with a bigger grid or dock: bring everything inside this one.
            if (r.isSuccess) runCatching { graph.home.fitToGrid() }
            Toast.makeText(ctx, if (r.isSuccess) restored else failed, Toast.LENGTH_SHORT).show()
        }
    }
    val export = {
        scope.launch {
            // The backup is made first, then copied to the place the person chooses.
            val ready = java.io.File(ctx.cacheDir, "backup_out.xebackup")
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { ready.outputStream().use { manager.export(it) } }.isSuccess }
            if (!ok) { Toast.makeText(ctx, failed, Toast.LENGTH_SHORT).show(); return@launch }
            val name = "xe-launcher-" + SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date()) + ".xebackup"
            com.xenoorigin.xelauncher.wallpaper.Picks.start(ctx, com.xenoorigin.xelauncher.wallpaper.PickKind.SAVE, com.xenoorigin.xelauncher.wallpaper.PICK_BACKUP_SAVE, name, ready)
        }
        Unit
    }
    SettingsPage(stringResource(R.string.backup), back) {
        Text(stringResource(R.string.backup_desc), style = XeType.Caption, color = LocalXeScheme.current.textSecondary)
        SettingsGroup {
            NavRow(stringResource(R.string.backup_export), R.drawable.ti_upload, RowColors.Cyan) { export() }
            NavRow(stringResource(R.string.backup_import), R.drawable.ti_download, RowColors.Green) { com.xenoorigin.xelauncher.wallpaper.Picks.start(ctx, com.xenoorigin.xelauncher.wallpaper.PickKind.FILE, com.xenoorigin.xelauncher.wallpaper.PICK_BACKUP_OPEN) }
        }
    }
}
