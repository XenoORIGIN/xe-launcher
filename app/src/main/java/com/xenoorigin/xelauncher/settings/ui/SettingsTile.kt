package com.xenoorigin.xelauncher.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xenoorigin.xelauncher.design.LocalXeScheme
import com.xenoorigin.xelauncher.design.RowIcon
import com.xenoorigin.xelauncher.design.XeType
import com.xenoorigin.xelauncher.design.pressSquish

/** Corner of a tile, in dp; a page growing out of a tile starts from this corner (see TileTransform). */
const val TILE_CORNER_DP = 24f

/**
 * One area of Settings on the main page: a rounded glass tile with its coloured icon and name, floating over
 * the wallpaper. Presses squish it on a spring; a tap reports where the tile sits in the window, so the page can
 * grow out of it.
 */
@Composable
fun SettingsTile(title: String, icon: Int, tint: Color, onClick: (bounds: Rect) -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    val scheme = LocalXeScheme.current
    val src = remember { MutableInteractionSource() }
    // Read only when tapped: a plain holder, so moving the tile never recomposes it.
    val bounds = remember { arrayOf(Rect.Zero) }
    SeaGlass(
        RoundedCornerShape(TILE_CORNER_DP.dp),
        modifier
            .onGloballyPositioned { bounds[0] = it.boundsInWindow() }
            .pressSquish(src)
            .clickable(src, indication = null, role = Role.Button) { com.xenoorigin.xelauncher.sound.XeSound.tap(); onClick(bounds[0]) }
            .heightIn(min = 104.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            RowIcon(icon, tint)
            Spacer(Modifier.height(10.dp))
            Text(
                title, style = XeType.Headline.copy(lineHeight = 21.sp), color = scheme.text,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let { Text(it, style = XeType.Caption, color = scheme.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
