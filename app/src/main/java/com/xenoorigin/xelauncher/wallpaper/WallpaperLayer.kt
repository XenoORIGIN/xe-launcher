package com.xenoorigin.xelauncher.wallpaper

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.xenoorigin.xelauncher.design.LocalHazeState
import dev.chrisbanes.haze.hazeSource

/** Draws Xe's wallpaper; [parallaxPx] shifts it while paging and tilting (depth). Acts as the blur source. */
@Composable
fun WallpaperLayer(
    controller: WallpaperController, parallaxPx: () -> androidx.compose.ui.geometry.Offset, modifier: Modifier = Modifier,
    animate: Boolean = true,
    /** The moving sea to draw over the still picture (null = the still picture only). */
    sea: com.xenoorigin.xelauncher.wallpaper.sea.SeaScene? = null,
    tint: com.xenoorigin.xelauncher.wallpaper.sea.AsciiTint? = null,
    /** Receives the moving sea's glass copies (see [com.xenoorigin.xelauncher.wallpaper.sea.SeaLayer]). */
    onGlassFrame: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit = {},
) {
    val bmp by controller.current.collectAsState()
    val haze = LocalHazeState.current
    var m = modifier.fillMaxSize().background(Color.Black)
    if (haze != null) m = m.hazeSource(haze)
    Box(m) {
        bmp?.let {
            Image(
                it, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { val p = parallaxPx(); translationX = p.x; translationY = p.y; scaleX = WALL_SCALE; scaleY = WALL_SCALE },
            )
        }
        // Drawn over the still picture, which shows until the moving layers are painted.
        if (sea == null || tint == null) androidx.compose.runtime.LaunchedEffect(Unit) { onGlassFrame(null) }
        if (sea != null && tint != null) com.xenoorigin.xelauncher.wallpaper.sea.SeaLayer(sea, parallaxPx, animate, tint, Modifier.fillMaxSize(), onGlassFrame = onGlassFrame)
    }
}
