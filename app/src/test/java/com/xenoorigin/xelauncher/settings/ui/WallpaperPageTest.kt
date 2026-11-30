package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.xenoorigin.xelauncher.design.XeTheme
import com.xenoorigin.xelauncher.settings.AsciiColor
import com.xenoorigin.xelauncher.settings.XeSettings
import com.xenoorigin.xelauncher.wallpaper.WallpaperPreset
import com.xenoorigin.xelauncher.wallpaper.WallpaperTarget
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w390dp-h844dp-xxhdpi")
class WallpaperPageTest {
    @get:Rule val rule = createComposeRule()

    private var s = XeSettings()
    private val applied = mutableListOf<Pair<WallpaperPreset, WallpaperTarget>>()

    private var launched = 0
    private var pickerAnswers: (Int) -> android.net.Uri? = { picture }
    private val photos = mutableListOf<Triple<android.net.Uri, WallpaperTarget, androidx.compose.ui.geometry.Rect>>()
    private val picture: android.net.Uri by lazy {
        val f = java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "pick.png")
        android.graphics.Bitmap.createBitmap(300, 200, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
            .let { b -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        android.net.Uri.fromFile(f)
    }
    /** Stands in for the system photo picker: answers every launch with [picture] at once. */
    private val registry = object : androidx.activity.result.ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {
            launched++
            dispatchResult(requestCode, pickerAnswers(launched))
        }
    }
    private val owner = object : androidx.activity.result.ActivityResultRegistryOwner { override val activityResultRegistry = registry }

    private fun show() = rule.setContent {
        androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) {
            XeTheme { WallpaperPage(s, { f -> s = f(s) }, { p, t -> applied += p to t }, {}) { u: android.net.Uri, t: WallpaperTarget, crop: androidx.compose.ui.geometry.Rect -> photos += Triple(u, t, crop) } }
        }
    }

    @Test fun showsThreeCards() {
        show()
        listOf("Dusk Sea", "Night Sea", "Storm").forEach { rule.onNodeWithText(it).assertExists() }
    }

    @Test fun motionSwitchWritesSetting() {
        show()
        rule.onNodeWithText("Moving wallpaper").performScrollTo().performClick()
        assertThat(s.wallpaperMotion).isFalse()
    }

    @Test fun asciiColourIsSaved() {
        show()
        rule.onNodeWithTag("ascii_color_ACCENT").performScrollTo().performClick()
        assertThat(s.asciiColor).isEqualTo(AsciiColor.ACCENT)
    }

    @Test fun pickingACardAsksWhereThenApplies() {
        show()
        rule.onNodeWithTag("thumb_sea_storm").performClick()
        rule.onNodeWithTag("target_BOTH").performClick()
        assertThat(applied.single().first.id).isEqualTo("sea_storm")
        assertThat(applied.single().second).isEqualTo(WallpaperTarget.BOTH)
    }

    @Test fun aPickedPhotoIsFramedThenAsksWhereThenIsUsed() {
        show()
        rule.onNodeWithText("Choose from gallery").performScrollTo().performClick()
        assertThat(launched).isEqualTo(1)
        rule.onNodeWithTag("photo_frame").assertExists()
        rule.onNodeWithText("Set as wallpaper").performClick()
        rule.onNodeWithTag("target_HOME").performClick()
        val (u, t, crop) = photos.single()
        assertThat(u).isEqualTo(picture); assertThat(t).isEqualTo(WallpaperTarget.HOME)
        assertThat(crop.width).isGreaterThan(0f)
    }

    @Test fun cancellingTheFrameUsesNothing() {
        show()
        rule.onNodeWithText("Choose from gallery").performScrollTo().performClick()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithTag("photo_frame").assertDoesNotExist()
        assertThat(photos).isEmpty()
    }

    // Some phones close the new photo picker at once without a picture: then the gallery chooser opens instead.
    @Test fun aPickerThatClosesAtOnceFallsBackToTheGallery() {
        pickerAnswers = { n -> if (n == 1) null else picture }
        show()
        rule.onNodeWithText("Choose from gallery").performScrollTo().performClick()
        assertThat(launched).isEqualTo(2)
        rule.onNodeWithTag("photo_frame").assertExists()
    }

    @Test fun aPhotoInUseIsShownAsChosen() {
        s = XeSettings(wallpaperId = "photo:photo_1.jpg")
        show()
        rule.onNodeWithText("Your photo is the wallpaper").assertExists()
    }

    @Test fun noLiveSky() {
        show()
        rule.onAllNodesWithText("Live Sky").assertCountEquals(0)
    }
}
