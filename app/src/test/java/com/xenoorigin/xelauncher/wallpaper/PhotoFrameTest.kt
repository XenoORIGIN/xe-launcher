package com.xenoorigin.xelauncher.wallpaper

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Pinch and drag a photo inside the screen's frame: which part of the photo becomes the wallpaper. */
class PhotoFrameTest {
    private val photo = Size(2000f, 1000f)
    private val screen = Size(1000f, 2000f)

    private fun near(a: Rect, b: Rect) = listOf(a.left - b.left, a.top - b.top, a.right - b.right, a.bottom - b.bottom).all { kotlin.math.abs(it) < 1e-3f }

    @Test fun unzoomedCoversTheScreenFromTheMiddle() {
        assertThat(near(photoCrop(photo, screen, 1f, Offset.Zero), Rect(.375f, 0f, .625f, 1f))).isTrue()
    }

    @Test fun zoomingInTakesASmallerMiddle() {
        assertThat(near(photoCrop(photo, screen, 2f, Offset.Zero), Rect(.4375f, .25f, .5625f, .75f))).isTrue()
    }

    @Test fun draggingRightShowsTheLeftOfThePhoto_upToItsEdge() {
        val far = clampPhotoOffset(photo, screen, 2f, Offset(99999f, 0f))
        assertThat(far.x).isEqualTo(3500f) // the photo is 8000 px wide at this zoom: (8000 - 1000) / 2
        assertThat(photoCrop(photo, screen, 2f, far).left).isWithin(1e-4f).of(0f)
    }

    @Test fun theScreenIsNeverLeftEmpty() {
        assertThat(clampPhotoOffset(photo, screen, 1f, Offset(0f, 500f)).y).isEqualTo(0f) // already fits top to bottom
        assertThat(clampPhotoZoom(.5f)).isEqualTo(1f)
        assertThat(clampPhotoZoom(9f)).isEqualTo(5f)
    }
}
