package com.xenoorigin.xelauncher.wallpaper

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/** How far a photo can be pinched in: 1 = it just covers the screen. */
const val PHOTO_MAX_ZOOM = 5f

fun clampPhotoZoom(z: Float): Float = z.coerceIn(1f, PHOTO_MAX_ZOOM)

/** The scale that makes [photo] cover [screen] at [zoom] (1 = just covers it). */
private fun scaleOf(photo: Size, screen: Size, zoom: Float) = maxOf(screen.width / photo.width, screen.height / photo.height) * zoom

/** Keeps a dragged photo covering the whole screen: it can move until one of its edges meets the screen's. */
fun clampPhotoOffset(photo: Size, screen: Size, zoom: Float, offset: Offset): Offset {
    val s = scaleOf(photo, screen, zoom)
    val mx = ((photo.width * s - screen.width) / 2f).coerceAtLeast(0f)
    val my = ((photo.height * s - screen.height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-mx, mx), offset.y.coerceIn(-my, my))
}

/**
 * The part of [photo] that fills [screen] when it is scaled to cover it, pinched to [zoom] and moved by [offset]
 * (screen pixels, from the centred position). Fractions of the photo, 0..1.
 */
fun photoCrop(photo: Size, screen: Size, zoom: Float, offset: Offset): Rect {
    val z = clampPhotoZoom(zoom)
    val s = scaleOf(photo, screen, z)
    val o = clampPhotoOffset(photo, screen, z, offset)
    val left = screen.width / 2f - photo.width * s / 2f + o.x
    val top = screen.height / 2f - photo.height * s / 2f + o.y
    val x0 = (-left / s) / photo.width
    val y0 = (-top / s) / photo.height
    return Rect(x0, y0, x0 + screen.width / s / photo.width, y0 + screen.height / s / photo.height)
}
