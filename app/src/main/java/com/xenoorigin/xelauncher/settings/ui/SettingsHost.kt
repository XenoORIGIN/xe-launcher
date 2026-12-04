package com.xenoorigin.xelauncher.settings.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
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

/** The pages under [start] when settings open there: a News post opened from a notification goes back to the list. */
fun initialSettingsStack(start: String): List<String> = if (start.startsWith("news/")) listOf("news", start) else listOf(start)

/**
 * Settings: a small route stack floating as glass over [backdrop] — the wallpaper as Home shows it (moving when
 * Home's moves), in the dark and the light theme alike.
 */
@Composable
fun SettingsHost(graph: AppGraph, start: String, onClose: () -> Unit, backdrop: @Composable () -> Unit, onManageCategories: () -> Unit = {}) {
    val loaded by graph.settings.settings.collectAsState(initial = null)
    val settings = loaded ?: return
    val allApps by graph.labeledApps.collectAsState()
    val newVersion by graph.updates.available.collectAsState()
    val homeLayout by graph.home.layout.collectAsState(initial = com.xenoorigin.xelauncher.home.HomeLayout.Empty)
    val look = remember(settings) { settingsHomeLook(settings) }
    val scope = rememberCoroutineScope()
    val speed = LocalAnimationSpeed.current
    val instant = speed == com.xenoorigin.xelauncher.design.AnimationSpeed.OFF
    // The first page has no tile to grow from: it fades and scales in (a News post opened from a notification has
    // the News list already in place under it).
    val stack = remember {
        val routes = initialSettingsStack(start)
        mutableStateListOf(*routes.mapIndexed { i, r -> SettingsPageEntry(r, null, if (instant || i < routes.lastIndex) 1f else 0f) }.toTypedArray())
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { stack.last().let { if (!instant) it.progress.animateTo(1f, tileSpring(speed)) } }
    val news by graph.newsStore.items.collectAsState()
    val newsRead = remember(settings.newsRead) { settings.newsRead.toSet() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val update: ((XeSettings) -> XeSettings) -> Unit = { f -> scope.launch { graph.settings.update(f) } }
    fun push(r: String, from: androidx.compose.ui.geometry.Rect? = null) {
        // a page still shrinking away goes at once
        stack.removeAll { it.closing }
        val e = SettingsPageEntry(r, from, if (instant) 1f else 0f)
        stack.add(e)
        if (!instant) scope.launch { e.progress.animateTo(1f, tileSpring(speed)) }
    }
    fun pop() {
        val open = stack.filter { !it.closing }
        if (open.size <= 1) { onClose(); return }
        // Back shrinks the page into the tile it grew from (from wherever it is now, even mid-growth).
        val top = open.last()
        top.closing = true
        if (instant) { stack.remove(top); return }
        scope.launch { top.progress.animateTo(0f, tileSpring(speed)); stack.remove(top) }
    }
    BackHandler(onBack = ::pop)
    var origin by remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Box(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        SettingsFrame(backdrop) {
            val tint = settingsGlassTint(LocalGlassStyle.current.dark)
            stack.forEachIndexed { i, entry ->
                // Pages stay composed under the one on top (their scroll and tiles are kept for the way back).
                key(entry) {
                    val above = stack.getOrNull(i + 1)
                    val covered = i < stack.lastIndex - 1
                    TransformedPage(entry, above, covered, { origin }, tint) {
                        val back: () -> Unit = ::pop
                        when (entry.route) {
                            "root" -> SettingsRoot(
                                settings, { r, from -> push(r, from) }, onClose, newVersion?.tag, update, look, homeLayout, backdrop,
                                newsUnread = com.xenoorigin.xelauncher.news.NewsLogic.unread(news, newsRead),
                            )
                            "news" -> com.xenoorigin.xelauncher.news.NewsList(
                                news, news.map { it.id }.filterTo(HashSet()) { it !in newsRead }, onOpen = { push("news/${it.id}") }, onBack = back,
                                notifyOn = settings.newsNotify, onNotify = { v -> update { it.copy(newsNotify = v) } },
                                // Opening News looks for new posts too, at most once an hour like the other checks.
                                onShown = { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { graph.news.checkIfDue() } } },
                            )
                            "wallpaper" -> WallpaperScreen(graph, back)
                            "appearance" -> AppearanceScreen(settings, update, back)
                            "icons" -> IconsScreen(settings, update, back, allApps.firstOrNull { it.key.packageName.contains("camera") } ?: allApps.firstOrNull()) { push("bulk") }
                            "bulk" -> com.xenoorigin.xelauncher.drawer.BulkIcons(
                                allApps.filter { it.key.encode() !in settings.hiddenApps },
                                { a -> settings.iconOverrides[a.key.encode()] ?: settings.iconStyle }, settings.iconShape,
                                onApply = { keys, style -> update { st -> st.copy(iconOverrides = if (style == null) st.iconOverrides - keys else st.iconOverrides + keys.associateWith { style }) } },
                                onClose = back,
                            )
                            "studio" -> StudioScreen({ push(it) }, back)
                            "widgets_help" -> WidgetsHelpScreen(back)
                            "animation" -> AnimationScreen(settings, update, back)
                            "badges" -> BadgesScreen(settings, update, back)
                            "gestures" -> GesturesScreen(settings, update, back)
                            "backup" -> BackupScreen(graph, back)
                            "pages/home" -> HomePageScreen(settings, update, { push(it) }, back)
                            "pages/apps" -> AppPageScreen(settings, update, { push(it) }, back, onManageCategories)
                            "pages/search" -> SearchPageScreen(settings, update, back)
                            "hidden" -> HiddenAppsScreen(graph, settings, update, back)
                            "about" -> AboutScreen(back, settings, update, graph.updates)
                            "developer" -> DeveloperScreen(back, settings, update, graph.termi)
                            "themes" -> ThemesScreen(graph, settings, back)
                            "bugs" -> BugReportScreen(graph, settings, back)
                            else -> if (entry.route.startsWith("news/")) {
                                val item = news.firstOrNull { it.id == entry.route.removePrefix("news/") }
                                if (item == null) SettingsPage(androidx.compose.ui.res.stringResource(com.xenoorigin.xelauncher.R.string.news), back) {
                                    SettingsGroup {
                                        androidx.compose.material3.Text(
                                            androidx.compose.ui.res.stringResource(com.xenoorigin.xelauncher.R.string.news_gone),
                                            Modifier.padding(vertical = 18.dp), style = com.xenoorigin.xelauncher.design.XeType.Body,
                                            color = com.xenoorigin.xelauncher.design.LocalXeScheme.current.textSecondary,
                                        )
                                    }
                                } else com.xenoorigin.xelauncher.news.NewsPage(
                                    item, com.xenoorigin.xelauncher.news.newsLang(),
                                    onLink = { url -> runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                                    onBack = back, onRead = { id -> scope.launch { graph.newsStore.markRead(id) } },
                                )
                            } else SettingsRoot(settings, { r, from -> push(r, from) }, onClose, update = update)
                        }
                    }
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
