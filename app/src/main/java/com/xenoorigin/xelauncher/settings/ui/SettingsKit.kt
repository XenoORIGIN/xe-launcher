package com.xenoorigin.xelauncher.settings.ui

import com.xenoorigin.xelauncher.design.appear
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import com.xenoorigin.xelauncher.design.LocalGlassBackdrop
import com.xenoorigin.xelauncher.design.LocalGlassStyle
import com.xenoorigin.xelauncher.design.LocalLiquidGlass
import com.xenoorigin.xelauncher.design.liquidGlass
import com.xenoorigin.xelauncher.design.settingsGlassTint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.design.GlassIconButton
import com.xenoorigin.xelauncher.design.GlassSurface
import com.xenoorigin.xelauncher.design.LocalXeScheme
import com.xenoorigin.xelauncher.design.SectionTitle
import com.xenoorigin.xelauncher.design.XeRow
import com.xenoorigin.xelauncher.design.XeType

/** Colours for the outline icons on the settings list (as in the owner's reference). */
object RowColors {
    val Green = Color(0xFF30D158); val Orange = Color(0xFFFF9F0A); val Blue = Color(0xFF0A84FF); val Purple = Color(0xFFBF5AF2)
    val Red = Color(0xFFFF453A); val Cyan = Color(0xFF40C8E0); val Pink = Color(0xFFFF375F); val Indigo = Color(0xFF5E5CE6); val Grey = Color(0xFF8E8E93)
}

@Composable
fun SettingsPage(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val stagger = remember { com.xenoorigin.xelauncher.design.Stagger() }
    androidx.compose.runtime.CompositionLocalProvider(com.xenoorigin.xelauncher.design.LocalStagger provides stagger) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 18.dp)) {
        SettingsHeader(title, onBack)
        content()
        Spacer(Modifier.height(40.dp))
    }
    }
}

/** A settings page's top: back on its own line, then the big title on the left with the website's ASCII swell under it. */
@Composable
fun SettingsHeader(title: String, onBack: (() -> Unit)?) {
    Column {
        if (onBack != null) GlassIconButton(R.drawable.ti_arrow_left, stringResource(R.string.cancel), onBack, Modifier.padding(top = 14.dp).appear(0, distance = 20f))
        Column(Modifier.fillMaxWidth().padding(top = if (onBack != null) 10.dp else 24.dp, bottom = 16.dp).appear(0, distance = 30f)) {
            PageTitle(title)
            com.xenoorigin.xelauncher.design.AsciiWave(Modifier.padding(top = 2.dp))
        }
    }
}

/** A page's big title. */
@Composable
fun PageTitle(title: String) {
    Text(title, style = XeType.LargeTitle, color = LocalXeScheme.current.text, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/** Tests count how often [SeaGlass] composes. */
internal var seaGlassSpy: (() -> Unit)? = null

/**
 * Settings glass: Liquid Glass bending the wallpaper behind it, with a film dark (or light) enough for the text
 * ([settingsGlassTint]). Without a wallpaper copy to bend, the blurred glass of the rest of the app.
 */
@Composable
fun SeaGlass(shape: Shape, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    seaGlassSpy?.invoke()
    val style = LocalGlassStyle.current
    val tint = settingsGlassTint(style.dark)
    // Whether there is a wallpaper copy to bend, not which frame of the moving sea it is: the sea hands glass a
    // new picture every frame, and the glass node redraws for it without recomposing anything.
    val backdrop = LocalGlassBackdrop.current
    val hasCopy by remember(backdrop) { androidx.compose.runtime.derivedStateOf { backdrop?.image() != null } }
    if (!hasCopy && !LocalLiquidGlass.current) {
        GlassSurface(shape, modifier, style.copy(tint = tint), content)
        return
    }
    Box(modifier.liquidGlass(shape, film = .03f)) {
        Box(Modifier.matchParentSize().background(tint, shape))
        content()
    }
}

/** A grouped glass card of rows; groups on a page arrive one after another. */
@Composable
fun SettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val stagger = com.xenoorigin.xelauncher.design.LocalStagger.current
    val index = remember { stagger?.let { ++it.next } ?: 0 }
    // The title rides on the card's own glass, so it reads over the busiest part of the sea.
    SeaGlass(RoundedCornerShape(26.dp), Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp).appear(index).testTag("settings_group")) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            if (title != null) Text(title.uppercase(), Modifier.padding(top = 12.dp, bottom = 2.dp), style = XeType.Label, color = LocalXeScheme.current.textSecondary)
            content()
        }
    }
}

/** One choice in a single-select list. */
@Composable
fun ChoiceRow(title: String, selected: Boolean, subtitle: String? = null, onClick: () -> Unit) {
    val scheme = LocalXeScheme.current
    val speed = com.xenoorigin.xelauncher.design.LocalAnimationSpeed.current
    // The tick pops in on a bouncy spring and the ring fades out under it.
    val pop by androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0f, com.xenoorigin.xelauncher.design.XeMotion.spring(speed, dampingRatio = .5f, stiffness = 600f), label = "choice")
    XeRow(title, subtitle = subtitle, onClick = onClick) {
        Box(Modifier.size(24.dp).border(1.5.dp, scheme.textSecondary.copy(alpha = .5f * (1f - pop.coerceIn(0f, 1f))), CircleShape), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(24.dp).graphicsLayer { scaleX = pop; scaleY = pop }.background(scheme.text, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ti_check), null, Modifier.size(16.dp), tint = scheme.background) }
        }
    }
}

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, display: (Float) -> String, onChange: (Float) -> Unit) {
    val scheme = LocalXeScheme.current
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row { Text(title, Modifier.weight(1f), style = XeType.Headline, color = scheme.text); Text(display(value), style = XeType.Body, color = scheme.textSecondary) }
        Slider(value, onChange, valueRange = range, steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = scheme.text, inactiveTrackColor = scheme.textSecondary.copy(alpha = .3f),
                // no tick dots: a clean glass track
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            ))
    }
}

@Composable
fun NavRow(title: String, icon: Int, tint: Color, subtitle: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    XeRow(title, icon = icon, iconTint = tint, subtitle = subtitle, enabled = enabled, onClick = onClick) {
        Icon(painterResource(R.drawable.ti_chevron_right), null, Modifier.size(20.dp), tint = LocalXeScheme.current.textSecondary)
    }
}

@Composable
fun SettingsColumn(content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(0.dp), content = content)
