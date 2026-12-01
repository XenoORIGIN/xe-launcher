package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.design.LiquidSurface
import com.xenoorigin.xelauncher.design.XeType
import com.xenoorigin.xelauncher.home.CellContent
import com.xenoorigin.xelauncher.home.HomeCell
import com.xenoorigin.xelauncher.home.HomeLayout
import com.xenoorigin.xelauncher.home.HomeLook
import com.xenoorigin.xelauncher.home.WidgetCell
import com.xenoorigin.xelauncher.settings.XeSettings

/** How Home looks for [s], as XeApp builds it (per-app icon styles included). */
fun settingsHomeLook(s: XeSettings): HomeLook = HomeLook(
    s.homeColumns, s.homeRows, s.dockSize, s.iconSizeDp, s.showLabels, s.iconShape,
    { a -> s.iconOverrides[a.key.encode()] ?: s.iconStyle },
    s.liquidDock && s.animationSpeed != com.xenoorigin.xelauncher.design.AnimationSpeed.OFF,
)

/** The first apps and folders of Home's first page, in reading order (a widget at the top doesn't hide them). */
fun previewCells(layout: HomeLayout, max: Int = 4): List<HomeCell> =
    layout.pages.firstOrNull().orEmpty().filter { it !is WidgetCell }.sortedWith(compareBy({ it.y }, { it.x })).take(max)

/**
 * A small, live copy of Home at the top of Settings: the wallpaper as Home shows it, the first few icons and
 * the dock, drawn with the real icon code so a change of style, shape, size or labels shows the same frame.
 * Nothing in it can be tapped.
 */
@Composable
fun HomePreview(look: HomeLook, layout: HomeLayout, backdrop: @Composable () -> Unit, modifier: Modifier = Modifier) {
    val conf = LocalConfiguration.current
    val screenW = conf.screenWidthDp.dp
    val screenH = conf.screenHeightDp.dp
    // Icons a little smaller than on Home, so a row and the dock fit a quarter of the screen.
    val mini = look.copy(iconSize = (look.iconSize * .78f).toInt())
    var cardW by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.fillMaxWidth().height(screenH * .25f).testTag("home_preview")
            .onSizeChanged { cardW = it.width.toFloat() }
            .clip(RoundedCornerShape(28.dp))
            // a thin glass rim, so the card reads as a window onto Home
            .border(1.dp, Color.White.copy(alpha = .35f), RoundedCornerShape(28.dp)),
    ) {
        // The whole wallpaper, scaled to the card's width: the card shows its middle band (sky meets sea).
        Box(
            Modifier.align(Alignment.Center).requiredSize(screenW, screenH).graphicsLayer {
                val k = if (cardW > 0f) cardW / screenW.toPx() else 1f
                scaleX = k; scaleY = k
            },
        ) { backdrop() }
        Column(Modifier.fillMaxSize().padding(top = 34.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                previewCells(layout).forEach { CellContent(it, mini, mini.labels) }
            }
            Spacer(Modifier.weight(1f))
            LiquidSurface(RoundedCornerShape(26.dp), Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(mini.iconSize.dp + 20.dp)) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    layout.dock.sortedBy { it.x }.take(look.dockSize).forEach { CellContent(it, mini, false) }
                }
            }
        }
        Text(
            stringResource(R.string.settings_preview), style = XeType.Label, color = Color.White,
            modifier = Modifier.padding(10.dp).background(Color.Black.copy(alpha = .32f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
