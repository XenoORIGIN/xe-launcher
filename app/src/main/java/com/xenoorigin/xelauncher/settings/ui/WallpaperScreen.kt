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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import com.xenoorigin.xelauncher.design.pressSquish
import com.xenoorigin.xelauncher.design.appear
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
import com.xenoorigin.xelauncher.wallpaper.seaWallpapers
import com.xenoorigin.xelauncher.wallpaper.spaceWallpapers
import com.xenoorigin.xelauncher.wallpaper.space.WALLPAPER_ZONE_CHOICES
import androidx.compose.foundation.layout.height
import com.xenoorigin.xelauncher.wallpaper.isPhoto
import com.xenoorigin.xelauncher.wallpaper.resolveWallpaperId
import com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sea and space wallpapers, the space wallpapers' time zone, whether and how smoothly they move, the ASCII colour. */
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
    var zones by remember { mutableStateOf(false) }
    // picked, then framed (pinch and drag), then where it goes
    var photo by remember { mutableStateOf<android.net.Uri?>(null) }
    var framed by remember { mutableStateOf<Pair<android.net.Uri, androidx.compose.ui.geometry.Rect>?>(null) }
    // Home can't receive the picker's answer itself, so a small screen in its own task asks and hands the picture back.
    val ctx = LocalContext.current
    com.xenoorigin.xelauncher.wallpaper.OnPicked(com.xenoorigin.xelauncher.wallpaper.PICK_WALLPAPER) { u -> if (u != null) photo = u }
    val onPickPhoto = { com.xenoorigin.xelauncher.wallpaper.Picks.start(ctx, com.xenoorigin.xelauncher.wallpaper.PickKind.PHOTO, com.xenoorigin.xelauncher.wallpaper.PICK_WALLPAPER) }
    SettingsPage(stringResource(R.string.wallpaper), back) {
        if (s == null) return@SettingsPage
        WallpaperCards(stringResource(R.string.wallpapers_seas), seaWallpapers(), s, Modifier.testTag("wallpaper_cards_seas")) { choosing = it }
        WallpaperCards(stringResource(R.string.wallpapers_space), spaceWallpapers(), s, Modifier.testTag("wallpaper_cards_space")) { choosing = it }
        SettingsGroup {
            Box(Modifier.testTag("wallpaper_zone")) {
                val zone = s.wallpaperZone?.let { id -> zoneLabel(id) } ?: stringResource(R.string.wallpaper_zone_follow)
                val spaceInUse = spaceWallpapers().any { it.id == resolveWallpaperId(s.wallpaperId) }
                XeRow(
                    stringResource(R.string.wallpaper_zone), icon = R.drawable.ti_world, iconTint = RowColors.Cyan,
                    subtitle = if (spaceInUse) zone else "$zone · ${stringResource(R.string.wallpaper_zone_space_only)}",
                    onClick = { zones = true },
                ) {}
            }
            Box(Modifier.testTag("wallpaper_gallery")) {
                XeRow(
                    stringResource(R.string.photo_pick), icon = R.drawable.ti_photo, iconTint = RowColors.Green,
                    subtitle = if (isPhoto(s.wallpaperId)) stringResource(R.string.photo_in_use) else stringResource(R.string.photo_pick_desc),
                    onClick = onPickPhoto,
                ) {}
            }
            Box(Modifier.testTag("wallpaper_motion")) {
                XeRow(stringResource(R.string.wallpaper_motion), icon = R.drawable.ti_wind, iconTint = RowColors.Blue, subtitle = stringResource(R.string.wallpaper_motion_desc), onClick = { update { it.copy(wallpaperMotion = !it.wallpaperMotion) } }) {
                    GlassSwitch(s.wallpaperMotion, { v -> update { it.copy(wallpaperMotion = v) } })
                }
            }
        }
        SettingsGroup(stringResource(R.string.wallpaper_smoothness)) {
            listOf(30 to R.string.wallpaper_fps_30, 60 to R.string.wallpaper_fps_60).forEach { (fps, label) ->
                Box(Modifier.testTag("fps_$fps")) { ChoiceRow(stringResource(label), (if (s.wallpaperFps == 30) 30 else 60) == fps) { update { it.copy(wallpaperFps = fps) } } }
            }
        }
        SettingsGroup(stringResource(R.string.ascii_color)) {
            listOf(AsciiColor.MONO to R.string.ascii_mono, AsciiColor.SKY to R.string.ascii_sky, AsciiColor.ACCENT to R.string.ascii_accent).forEach { (c, label) ->
                Box(Modifier.testTag("ascii_color_${c.name}")) { ChoiceRow(stringResource(label), s.asciiColor == c) { update { it.copy(asciiColor = c) } } }
            }
        }
    }
    ZoneSheet(zones && s != null, s?.wallpaperZone, { zones = false }) { id ->
        zones = false
        update { it.copy(wallpaperZone = id) }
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

/** A city's name and its UTC offset now, e.g. "Bangkok · UTC+7". */
private fun zoneLabel(id: String): String {
    val zone = runCatching { java.time.ZoneId.of(id) }.getOrNull() ?: return id
    val off = zone.rules.getOffset(java.time.Instant.now()).totalSeconds
    val h = off / 3600; val m = kotlin.math.abs(off % 3600) / 60
    val utc = "UTC" + (if (off >= 0) "+" else "-") + kotlin.math.abs(h) + (if (m != 0) ":%02d".format(java.util.Locale.ROOT, m) else "")
    return id.substringAfterLast('/').replace('_', ' ') + " · " + utc
}

/** Picks the space wallpapers' time zone: the phone's own, or a city from the list (searchable). */
@Composable
private fun ZoneSheet(visible: Boolean, chosen: String?, dismiss: () -> Unit, onPick: (String?) -> Unit) {
    var query by remember { mutableStateOf("") }
    com.xenoorigin.xelauncher.design.GlassSheet(visible, { query = ""; dismiss() }) {
        val scheme = LocalXeScheme.current
        Text(stringResource(R.string.wallpaper_zone), style = XeType.Title, color = scheme.text, modifier = Modifier.padding(vertical = 8.dp))
        com.xenoorigin.xelauncher.design.GlassSurface(RoundedCornerShape(22.dp), Modifier.fillMaxWidth().height(46.dp)) {
            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                if (query.isEmpty()) Text(stringResource(R.string.wallpaper_zone_search), style = XeType.Body, color = scheme.textSecondary)
                androidx.compose.foundation.text.BasicTextField(
                    query, { query = it }, Modifier.fillMaxWidth().testTag("zone_search"),
                    textStyle = XeType.Body.copy(color = scheme.text), singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.text),
                )
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
        if (query.isBlank()) Box(Modifier.testTag("zone_follow_phone")) { ChoiceRow(stringResource(R.string.wallpaper_zone_follow), chosen == null) { query = ""; onPick(null) } }
        val q = query.trim()
        WALLPAPER_ZONE_CHOICES.filter { q.isEmpty() || zoneLabel(it).contains(q, ignoreCase = true) || it.contains(q, ignoreCase = true) }.forEach { id ->
            Box(Modifier.testTag("zone_$id")) { ChoiceRow(zoneLabel(id), chosen == id) { query = ""; onPick(id) } }
        }
    }
}

/** A wallpaper's name in the phone's language. */
@Composable
private fun presetName(p: WallpaperPreset): String = when (p.id) {
    com.xenoorigin.xelauncher.wallpaper.SPACE_EARTH_ID -> stringResource(R.string.space_earth_name)
    com.xenoorigin.xelauncher.wallpaper.SPACE_MOON_ID -> stringResource(R.string.space_moon_name)
    com.xenoorigin.xelauncher.wallpaper.SPACE_ORBIT_ID -> stringResource(R.string.space_orbit_name)
    com.xenoorigin.xelauncher.wallpaper.SEA_DUSK_ID -> stringResource(R.string.sea_dusk_name)
    com.xenoorigin.xelauncher.wallpaper.SEA_NIGHT_ID -> stringResource(R.string.sea_night_name)
    com.xenoorigin.xelauncher.wallpaper.SEA_STORM_ID -> stringResource(R.string.sea_storm_name)
    else -> p.name
}

/**
 * A glass card holding a row of wallpaper cards under its [title]; the one in use is ringed in the accent with a
 * tick. Cards squish under the finger like the tiles on the main page.
 */
@Composable
private fun WallpaperCards(title: String, presets: List<WallpaperPreset>, s: XeSettings, modifier: Modifier = Modifier, onPick: (WallpaperPreset) -> Unit) {
    val ctx = LocalContext.current
    val scheme = LocalXeScheme.current
    val chosen = resolveWallpaperId(s.wallpaperId)
    SeaGlass(RoundedCornerShape(26.dp), modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp).appear(1)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(title, style = XeType.Label, color = scheme.textSecondary, modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                presets.forEach { p ->
                    Column(Modifier.weight(1f)) {
                        // a space card shows the sky now, for the wallpaper's time zone
                        val zone = com.xenoorigin.xelauncher.wallpaper.space.wallpaperZone(s)
                        val thumb by produceState<ImageBitmap?>(null, p, s.asciiColor, s.accent, zone) {
                            value = withContext(Dispatchers.Default) {
                                runCatching { WallpaperRenderer.render(ctx, p, 270, 585, AsciiTint(s.asciiColor, s.accent.toInt()), java.time.Instant.now(), zone).asImageBitmap() }.getOrNull()
                            }
                        }
                        val sel = chosen == p.id
                        val name = presetName(p)
                        val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        Box(
                            Modifier.testTag("thumb_${p.id}").fillMaxWidth().aspectRatio(270f / 585f)
                                .pressSquish(src)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = .06f))
                                .border(if (sel) 2.5.dp else .5.dp, if (sel) scheme.accent else Color.White.copy(alpha = .3f), RoundedCornerShape(18.dp))
                                .clickable(src, indication = null) { com.xenoorigin.xelauncher.sound.XeSound.tap(); onPick(p) },
                        ) {
                            thumb?.let { Image(it, name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                            if (sel) Box(
                                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp).background(scheme.accent, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(painterResource(R.drawable.ti_check), null, Modifier.size(14.dp), tint = com.xenoorigin.xelauncher.design.XeColors.Night) }
                        }
                        Text(
                            name, style = XeType.Label, color = if (sel) scheme.text else scheme.textSecondary, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                        )
                    }
                }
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
