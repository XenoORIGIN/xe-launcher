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
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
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
    WallpaperPage(current, { f -> scope.launch { graph.settings.update(f) } }, { p, t -> scope.launch { graph.wallpaper.apply(p, t) } }, back = back) { uri, t, crop ->
        scope.launch { if (!graph.wallpaper.importPhoto(uri, t, crop)) android.widget.Toast.makeText(ctx, ctx.getString(R.string.photo_failed), android.widget.Toast.LENGTH_SHORT).show() }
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
    back: () -> Unit,
    onPhoto: (android.net.Uri, WallpaperTarget, androidx.compose.ui.geometry.Rect) -> Unit,
) {
    var choosing by remember { mutableStateOf<WallpaperPreset?>(null) }
    // picked, then framed (pinch and drag), then where it goes
    var photo by remember { mutableStateOf<android.net.Uri?>(null) }
    var framed by remember { mutableStateOf<Pair<android.net.Uri, androidx.compose.ui.geometry.Rect>?>(null) }
    // Some phones close the new system photo picker at once, with no picture. Then the gallery chooser opens instead.
    val gallery = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { if (it != null) photo = it }
    val launchedAt = remember { longArrayOf(0L) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) {
        when {
            it != null -> photo = it
            android.os.SystemClock.elapsedRealtime() - launchedAt[0] < 1500 -> runCatching { gallery.launch("image/*") }
        }
    }
    val onPickPhoto = {
        launchedAt[0] = android.os.SystemClock.elapsedRealtime()
        runCatching { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { runCatching { gallery.launch("image/*") } }
        Unit
    }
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
    photo?.let { uri ->
        androidx.activity.compose.BackHandler { photo = null }
        PhotoFrameEditor(uri, onCancel = { photo = null }, onSet = { crop -> photo = null; framed = uri to crop })
    }
    TargetSheet(framed != null, { framed = null }) { t ->
        val (uri, crop) = framed ?: return@TargetSheet
        framed = null
        onPhoto(uri, t, crop)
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

/**
 * The picked photo over the whole screen, as it will sit on Home: pinch to zoom, drag to move, double-tap to
 * start again. The photo always covers the screen. [onSet] gets the part of the photo chosen (fractions).
 */
@Composable
private fun PhotoFrameEditor(uri: android.net.Uri, onCancel: () -> Unit, onSet: (androidx.compose.ui.geometry.Rect) -> Unit) {
    val ctx = LocalContext.current
    val img by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching { previewOf(ctx, uri) }.getOrNull()?.asImageBitmap() }
    }
    var zoom by remember(uri) { mutableStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxSize().background(com.xenoorigin.xelauncher.design.XeColors.Night).testTag("photo_frame"),
    ) {
        val screen = androidx.compose.ui.geometry.Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val size = img?.let { androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
        img?.let { b ->
            Image(
                b, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(uri) {
                        detectTransformGestures { _, pan, z, _ ->
                            val s = size ?: return@detectTransformGestures
                            zoom = com.xenoorigin.xelauncher.wallpaper.clampPhotoZoom(zoom * z)
                            offset = com.xenoorigin.xelauncher.wallpaper.clampPhotoOffset(s, screen, zoom, offset + pan)
                        }
                    }
                    .pointerInput(uri) { detectTapGestures(onDoubleTap = { zoom = 1f; offset = androidx.compose.ui.geometry.Offset.Zero }) }
                    .androidx_graphicsLayer(zoom, offset),
            )
        }
        Text(
            stringResource(R.string.photo_hint), style = XeType.Label, color = com.xenoorigin.xelauncher.design.XeColors.Parch,
            modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 64.dp)
                .background(com.xenoorigin.xelauncher.design.XeColors.Night.copy(alpha = .55f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp),
        )
        Row(
            Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 20.dp, vertical = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            com.xenoorigin.xelauncher.design.GlassPillButton(stringResource(R.string.cancel), onCancel, Modifier.weight(1f))
            com.xenoorigin.xelauncher.design.GlassPillButton(stringResource(R.string.photo_set), {
                val s = size
                onSet(if (s == null) androidx.compose.ui.geometry.Rect(0f, 0f, 1f, 1f) else com.xenoorigin.xelauncher.wallpaper.photoCrop(s, screen, zoom, offset))
            }, Modifier.weight(1f))
        }
    }
}

private fun Modifier.androidx_graphicsLayer(zoom: Float, offset: androidx.compose.ui.geometry.Offset) =
    this.then(Modifier.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y })

/** The photo at about screen size, for framing. */
private fun previewOf(ctx: android.content.Context, uri: android.net.Uri): android.graphics.Bitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 1440 && bounds.outHeight / (sample * 2) >= 1440) sample *= 2
    return ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) }
}
