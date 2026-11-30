package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.design.GlassSwitch
import com.xenoorigin.xelauncher.design.LocalXeScheme
import com.xenoorigin.xelauncher.design.XeRow
import com.xenoorigin.xelauncher.design.XeType
import com.xenoorigin.xelauncher.di.AppGraph
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.WallpaperPreset
import com.xenoorigin.xelauncher.wallpaper.WallpaperRenderer
import com.xenoorigin.xelauncher.wallpaper.WallpaperTarget
import com.xenoorigin.xelauncher.wallpaper.allWallpapers
import com.xenoorigin.xelauncher.wallpaper.isPhoto
import com.xenoorigin.xelauncher.wallpaper.resolveWallpaperId
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The three sea wallpapers, whether they move, and the colour of their ASCII. */
@Composable
fun WallpaperScreen(graph: AppGraph, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val current by graph.settings.settings.collectAsState(initial = null)
    var photo by remember { mutableStateOf<android.net.Uri?>(null) }
    // The system photo picker: no permission needed, the person picks one picture.
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { photo = it }
    WallpaperPage(
        current, { f -> scope.launch { graph.settings.update(f) } }, { p, t -> scope.launch { graph.wallpaper.apply(p, t) } },
        { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        back,
    )
    val failed = stringResource(R.string.photo_failed)
    TargetSheet(photo != null, { photo = null }) { t ->
        val uri = photo ?: return@TargetSheet
        photo = null
        scope.launch { if (!graph.wallpaper.importPhoto(uri, t)) android.widget.Toast.makeText(ctx, failed, android.widget.Toast.LENGTH_SHORT).show() }
    }
}

/** Asks where a wallpaper goes: Home, the lock screen, or both. */
@Composable
private fun TargetSheet(visible: Boolean, dismiss: () -> Unit, onTarget: (WallpaperTarget) -> Unit) {
    com.xenoorigin.xelauncher.design.GlassSheet(visible, dismiss) {
        val scheme = LocalXeScheme.current
        Text(stringResource(R.string.apply_wallpaper_to), style = XeType.Title, color = scheme.text, modifier = Modifier.padding(vertical = 8.dp))
        listOf(WallpaperTarget.HOME to R.string.apply_home, WallpaperTarget.LOCK to R.string.apply_lock, WallpaperTarget.BOTH to R.string.apply_both).forEach { (t, l) ->
            Box(Modifier.testTag("target_$t")) { ChoiceRow(stringResource(l), false) { onTarget(t) } }
        }
    }
}

@Composable
internal fun WallpaperPage(
    s: XeSettings?,
    update: ((XeSettings) -> XeSettings) -> Unit,
    onApply: (WallpaperPreset, WallpaperTarget) -> Unit,
    onPickPhoto: () -> Unit,
    back: () -> Unit,
) {
    var choosing by remember { mutableStateOf<WallpaperPreset?>(null) }
    SettingsPage(stringResource(R.string.wallpaper), back) {
        if (s == null) return@SettingsPage
        SeaCards(s) { choosing = it }
        SettingsGroup {
            Box(Modifier.testTag("wallpaper_gallery")) {
                XeRow(
                    stringResource(R.string.photo_pick),
                    subtitle = if (isPhoto(s.wallpaperId)) stringResource(R.string.photo_in_use) else stringResource(R.string.photo_pick_desc),
                    onClick = onPickPhoto,
                ) {}
            }
        }
        SettingsGroup {
            Box(Modifier.testTag("wallpaper_motion")) {
                XeRow(stringResource(R.string.wallpaper_motion), subtitle = stringResource(R.string.wallpaper_motion_desc), onClick = { update { it.copy(wallpaperMotion = !it.wallpaperMotion) } }) {
                    GlassSwitch(s.wallpaperMotion, { v -> update { it.copy(wallpaperMotion = v) } })
                }
            }
        }
        SettingsGroup(stringResource(R.string.ascii_color)) {
            listOf(AsciiColor.MONO to R.string.ascii_mono, AsciiColor.SKY to R.string.ascii_sky, AsciiColor.ACCENT to R.string.ascii_accent).forEach { (c, label) ->
                Box(Modifier.testTag("ascii_color_${c.name}")) { ChoiceRow(stringResource(label), s.asciiColor == c) { update { it.copy(asciiColor = c) } } }
            }
        }
    }
    TargetSheet(choosing != null, { choosing = null }) { t ->
        val p = choosing ?: return@TargetSheet
        choosing = null
        onApply(p, t)
    }
}

/** One large card per sea; the one in use is ringed in the accent. */
@Composable
private fun SeaCards(s: XeSettings, onPick: (WallpaperPreset) -> Unit) {
    val ctx = LocalContext.current
    val scheme = LocalXeScheme.current
    val chosen = resolveWallpaperId(s.wallpaperId)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        allWallpapers().forEach { p ->
            Column(Modifier.weight(1f)) {
                val thumb by produceState<ImageBitmap?>(null, p, s.asciiColor, s.accent) {
                    value = withContext(Dispatchers.Default) {
                        runCatching { WallpaperRenderer.render(ctx, p, 270, 585, AsciiTint(s.asciiColor, s.accent.toInt())).asImageBitmap() }.getOrNull()
                    }
                }
                val sel = chosen == p.id
                Box(
                    Modifier.testTag("thumb_${p.id}").fillMaxWidth().aspectRatio(270f / 585f).clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = .06f))
                        .border(if (sel) 2.5.dp else .5.dp, if (sel) scheme.accent else scheme.text.copy(alpha = .2f), RoundedCornerShape(18.dp))
                        .clickable { onPick(p) },
                ) { thumb?.let { Image(it, p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) } }
                Text(p.name, style = XeType.Label, color = if (sel) scheme.text else scheme.textSecondary, modifier = Modifier.padding(top = 6.dp, start = 2.dp))
            }
        }
    }
}
