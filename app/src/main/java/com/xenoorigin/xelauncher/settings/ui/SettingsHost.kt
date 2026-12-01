package com.xenoorigin.xelauncher.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.xenoorigin.xelauncher.design.settingsGlassTint
import com.xenoorigin.xelauncher.design.settingsTopShade
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import com.xenoorigin.xelauncher.design.LocalAnimationSpeed
import com.xenoorigin.xelauncher.design.LocalGlassStyle
import com.xenoorigin.xelauncher.design.LocalHazeState
import com.xenoorigin.xelauncher.design.XeMotion
import com.xenoorigin.xelauncher.design.liquidGlass
import com.xenoorigin.xelauncher.di.AppGraph
import com.xenoorigin.xelauncher.settings.XeSettings
import kotlinx.coroutines.launch

/**
 * Settings: a small route stack floating as glass over [backdrop] — the wallpaper as Home shows it (moving when
 * Home's moves), in the dark and the light theme alike.
 */
@Composable
fun SettingsHost(graph: AppGraph, start: String, onClose: () -> Unit, backdrop: @Composable () -> Unit) {
    val loaded by graph.settings.settings.collectAsState(initial = null)
    val settings = loaded ?: return
    val allApps by graph.labeledApps.collectAsState()
    val newVersion by graph.updates.available.collectAsState()
    val homeLayout by graph.home.layout.collectAsState(initial = com.xenoorigin.xelauncher.home.HomeLayout.Empty)
    val look = remember(settings) { settingsHomeLook(settings) }
    val scope = rememberCoroutineScope()
    val speed = LocalAnimationSpeed.current
    val stack = remember { mutableStateListOf(start) }
    val update: ((XeSettings) -> XeSettings) -> Unit = { f -> scope.launch { graph.settings.update(f) } }
    fun push(r: String) { stack.add(r) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onClose() }
    BackHandler(onBack = ::pop)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}) {
        SettingsFrame(backdrop) {
        val depth = stack.size
        AnimatedContent(
            stack.last() to depth,
            transitionSpec = {
                val forward = targetState.second >= initialState.second
                val d = XeMotion.durationMs(300, speed)
                // The new page glides in from the side while the old one sinks back a little, like stacked glass.
                (slideInHorizontally(tween(d, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { if (forward) it / 2 else -it / 3 } + fadeIn(tween(d)) +
                    androidx.compose.animation.scaleIn(tween(d), initialScale = if (forward) 1f else .92f)) togetherWith
                    (slideOutHorizontally(tween(d)) { if (forward) -it / 5 else it / 2 } + fadeOut(tween(d * 2 / 3)) +
                        androidx.compose.animation.scaleOut(tween(d), targetScale = if (forward) .92f else 1f))
            }, label = "settings",
        ) { (route, _) ->
            val back: () -> Unit = ::pop
            when (route) {
                "root" -> SettingsRoot(settings, { r, _ -> push(r) }, onClose, newVersion?.tag, update, look, homeLayout, backdrop)
                "wallpaper" -> WallpaperScreen(graph, back)
                "appearance" -> AppearanceScreen(settings, update, back)
                "icons" -> IconsScreen(settings, update, back, allApps.firstOrNull { it.key.packageName.contains("camera") } ?: allApps.firstOrNull()) { push("bulk") }
                "bulk" -> com.xenoorigin.xelauncher.drawer.BulkIcons(
                    allApps.filter { it.key.encode() !in settings.hiddenApps },
                    { a -> settings.iconOverrides[a.key.encode()] ?: settings.iconStyle }, settings.iconShape,
                    onApply = { keys, style -> update { st -> st.copy(iconOverrides = if (style == null) st.iconOverrides - keys else st.iconOverrides + keys.associateWith { style }) } },
                    onClose = back,
                )
                "studio" -> StudioScreen(::push, back)
                "widgets_help" -> WidgetsHelpScreen(back)
                "animation" -> AnimationScreen(settings, update, back)
                "badges" -> BadgesScreen(settings, update, back)
                "gestures" -> GesturesScreen(settings, update, back)
                "backup" -> BackupScreen(graph, back)
                "pages/home" -> HomePageScreen(settings, update, ::push, back)
                "pages/apps" -> AppPageScreen(settings, update, ::push, back)
                "pages/search" -> SearchPageScreen(settings, update, back)
                "hidden" -> HiddenAppsScreen(graph, settings, update, back)
                "about" -> AboutScreen(back, settings, update, graph.updates)
                "developer" -> DeveloperScreen(back, settings, update, graph.termi)
                "themes" -> ThemesScreen(graph, settings, back)
                "bugs" -> BugReportScreen(graph, settings, back)
                else -> SettingsRoot(settings, { r, _ -> push(r) }, onClose, update = update)
            }
        }
        }
    }
}

/**
 * What every Settings page floats over: [backdrop] (the wallpaper), a shade over the top quarter so the title and
 * search read over the brightest sky, and glass carrying a film dark (or light) enough for its text.
 */
@Composable
fun SettingsFrame(backdrop: @Composable () -> Unit, content: @Composable () -> Unit) {
    val glass = LocalGlassStyle.current
    val shade = settingsTopShade(glass.dark)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().testTag("settings_backdrop")) { backdrop() }
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to shade, .24f to shade, .42f to Color.Transparent))
        })
        androidx.compose.runtime.CompositionLocalProvider(LocalGlassStyle provides glass.copy(tint = settingsGlassTint(glass.dark)), content = content)
    }
}

/** Draws [layer] (Home's wallpaper as Home draws it) again here, so Settings floats over the same live picture. */
@Composable
fun WallpaperMirror(layer: androidx.compose.ui.graphics.layer.GraphicsLayer, modifier: Modifier = Modifier) {
    // Night underneath only shows if Home has not drawn its wallpaper yet.
    Box(modifier.fillMaxSize().drawBehind { drawRect(com.xenoorigin.xelauncher.design.XeColors.Night); drawLayer(layer) })
}
