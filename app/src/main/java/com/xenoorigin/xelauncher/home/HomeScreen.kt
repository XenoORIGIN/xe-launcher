package com.xenoorigin.xelauncher.home

import com.xenoorigin.xelauncher.design.liquidGlass
import com.xenoorigin.xelauncher.design.appear

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.xenoorigin.xelauncher.widgets.minX
import com.xenoorigin.xelauncher.widgets.minY
import com.xenoorigin.xelauncher.widgets.presetSpans
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.xenoorigin.xelauncher.apps.AppEntry
import com.xenoorigin.xelauncher.design.GlassSurface
import com.xenoorigin.xelauncher.design.glassTile
import com.xenoorigin.xelauncher.design.LocalGlassStyle
import com.xenoorigin.xelauncher.design.toShape
import com.xenoorigin.xelauncher.design.LocalAnimationSpeed
import com.xenoorigin.xelauncher.design.LocalXeScheme
import com.xenoorigin.xelauncher.design.SquircleShape
import com.xenoorigin.xelauncher.design.XeMotion
import com.xenoorigin.xelauncher.design.XeType
import com.xenoorigin.xelauncher.design.AnimationSpeed
import com.xenoorigin.xelauncher.icons.AppIcon
import com.xenoorigin.xelauncher.icons.IconShape
import com.xenoorigin.xelauncher.icons.IconStyle
import com.xenoorigin.xelauncher.icons.IconTile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

sealed interface DropRequest {
    data class Move(val itemId: Long, val page: Int, val x: Int, val y: Int) : DropRequest
    data class Onto(val itemId: Long, val targetId: Long) : DropRequest
    data class ToDock(val itemId: Long, val position: Int) : DropRequest
}

/** Draws a widget cell; provided by the app (needs the widget host), a placeholder in previews/tests. */
val LocalWidgetContent = androidx.compose.runtime.staticCompositionLocalOf<@Composable (WidgetCell) -> Unit> {
    { Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = .08f), RoundedCornerShape(24.dp))) }
}

data class HomeLook(
    val columns: Int, val rows: Int, val dockSize: Int,
    val iconSize: Int, val labels: Boolean, val shape: IconShape, val style: (AppEntry) -> IconStyle,
    val liquidDock: Boolean = true,
)

class HomeCallbacks(
    val onLaunch: (AppEntry, Rect) -> Unit,
    val onItemMenu: (HomeCell, AppEntry?, Rect) -> Unit,
    val onFolderOpen: (FolderCell, Rect) -> Unit,
    val onEmptyLongPress: () -> Unit,
    val onEmptyTap: () -> Unit,
    val onDoubleTap: () -> Unit,
    val onDrop: (DropRequest) -> Unit,
    val onDragStart: () -> Unit,
    val onWidgetEdit: (WidgetCell) -> Unit = {},
    val canMove: () -> Boolean = { true },
    /** Apps and folders ticked in edit mode (see [HomeSelection]). */
    val selected: Set<Long> = emptySet(),
    val onToggleSelect: (Long) -> Unit = {},
    /** Several ticked items dropped together: [ids] with the grabbed one first, then the rest in reading order. */
    val onDropMany: (List<Long>, DropRequest) -> Unit = { _, _ -> },
)

/**
 * Lets something outside Home (an open folder) ask where an app dropped at a screen position would land. Home
 * fills it in; [requestFor] gives the item's move, or null if the position is off the grid and dock.
 */
class DropOutHost {
    var requestFor: (app: AppEntry, itemId: Long, at: Offset) -> DropRequest? = { _, _, _ -> null }
}

/** Which cells wear a tick and which are dimmed because they are travelling in a stack. Read by each icon. */
internal class HomeMarks(val ticked: Set<Long> = emptySet(), val dimmed: Set<Long> = emptySet())
internal val LocalHomeMarks = androidx.compose.runtime.staticCompositionLocalOf { HomeMarks() }

/** Home's pages; while editing there is one empty page more at the end, to drop things onto. */
@Composable
fun rememberHomePager(pages: Int, editMode: Boolean): PagerState {
    val count by androidx.compose.runtime.rememberUpdatedState(pages.coerceAtLeast(1) + if (editMode) 1 else 0)
    return androidx.compose.foundation.pager.rememberPagerState { count }
}

private data class Drag(val cell: HomeCell, val pos: Offset, val grab: Offset)

/** A widget being moved/resized in place, and what to do with the result. */
class WidgetEditing(
    val id: Long,
    val place: (Placement) -> Unit,
    val remove: () -> Unit,
    val done: () -> Unit,
    val content: @Composable (WidgetCell, com.xenoorigin.xelauncher.widgets.Span) -> Unit,
)

@Composable
fun HomeScreen(
    layout: HomeLayout,
    look: HomeLook,
    pager: PagerState,
    editMode: Boolean,
    cb: HomeCallbacks,
    modifier: Modifier = Modifier,
    widgetEdit: WidgetEditing? = null,
    dropOut: DropOutHost? = null,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val touch = remember { HomeTouch() }
    val scope = rememberCoroutineScope()
    var drag by remember { mutableStateOf<Drag?>(null) }
    var gridBounds by remember { mutableStateOf(Rect.Zero) }
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    val pageCount = layout.pages.size + if (editMode) 1 else 0
    // Tell icons how Home is scrolling, for the sliding glass light and the lens.
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { (pager.currentPage + pager.currentPageOffsetFraction) to pager.isScrollInProgress }
            .collect { (pos, moving) -> if (moving) com.xenoorigin.xelauncher.design.ScrollFlow.update(pos * gridBounds.width.coerceAtLeast(1f)) else com.xenoorigin.xelauncher.design.ScrollFlow.settle() }
    }
    var edgeSince by remember { mutableStateOf(0L) }

    fun dropFor(p: Offset, cell: HomeCell): DropRequest? {
        if (dockBounds.contains(p) && cell !is WidgetCell) {
            val slot = ((p.x - dockBounds.left) / (dockBounds.width / look.dockSize)).toInt().coerceIn(0, look.dockSize - 1)
            return DropRequest.ToDock(cell.id, slot)
        }
        if (!gridBounds.contains(p)) return null
        val cw = gridBounds.width / look.columns; val ch = gridBounds.height / look.rows
        val x = floor((p.x - gridBounds.left) / cw).toInt().coerceIn(0, look.columns - 1)
        val y = floor((p.y - gridBounds.top) / ch).toInt().coerceIn(0, look.rows - 1)
        val page = pager.currentPage
        if (cell is WidgetCell) {
            // Drop so the widget's top-left follows where it was grabbed.
            val gx = floor((p.x - drag!!.grab.x + cw / 2 - gridBounds.left) / cw).toInt().coerceIn(0, look.columns - cell.spanX)
            val gy = floor((p.y - drag!!.grab.y + ch / 2 - gridBounds.top) / ch).toInt().coerceIn(0, look.rows - cell.spanY)
            return DropRequest.Move(cell.id, page, gx, gy)
        }
        val occupant = layout.pages.getOrNull(page)?.firstOrNull { it.x == x && it.y == y && it.id != cell.id }
        if (occupant != null && cell is AppCell) {
            val cx = gridBounds.left + (x + .5f) * cw; val cy = gridBounds.top + (y + .45f) * ch
            if ((Offset(cx, cy) - p).getDistance() < cw * .32f) return DropRequest.Onto(cell.id, occupant.id)
        }
        return DropRequest.Move(cell.id, page, x, y)
    }

    if (dropOut != null) androidx.compose.runtime.SideEffect { dropOut.requestFor = { app, id, at -> dropFor(at, AppCell(id, 0, 0, app)) } }

    /** The ticked items carried along with the grabbed one (it first, then reading order), or null for a plain drag. */
    fun stackOf(d: Drag): List<Long>? =
        if (d.cell.id in cb.selected && cb.selected.size > 1) listOf(d.cell.id) + layout.selectedInOrder(cb.selected).map { it.id }.filter { it != d.cell.id } else null

    fun callbacksFor(cell: HomeCell, coords: () -> LayoutCoordinates?, app: AppEntry?): ItemGestureCallbacks = ItemGestureCallbacks(
        toRoot = { coords()?.localToRoot(it) ?: it },
        onTap = {
            val b = coords()?.boundsInWindow() ?: Rect.Zero
            when {
                // A second finger tapping while a stack is carried is handled by Home itself (not twice here).
                editMode -> if (drag == null && cell !is WidgetCell && cb.canMove()) cb.onToggleSelect(cell.id)
                cell is FolderCell -> cb.onFolderOpen(cell, b)
                app != null -> cb.onLaunch(app, b)
            }
        },
        onLongPress = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            // Widgets lift straight into in-place editing; apps and folders show their menu.
            if (cell is WidgetCell && !editMode) cb.onWidgetEdit(cell) else cb.onItemMenu(cell, app, coords()?.boundsInWindow() ?: Rect.Zero)
        },
        onDragStart = { p ->
            // A locked layout: holding still shows the menu, but nothing can be moved.
            if (cb.canMove()) {
                val topLeft = coords()?.boundsInRoot()?.topLeft ?: p
                drag = Drag(cell, p, p - topLeft); cb.onDragStart()
            }
        },
        onDrag = drag@{ p ->
            if (drag == null) return@drag
            drag = drag?.copy(pos = p)
            val w = gridBounds.width
            val nearLeft = p.x < gridBounds.left + w * .06f; val nearRight = p.x > gridBounds.right - w * .06f
            if (nearLeft || nearRight) {
                val now = System.currentTimeMillis()
                if (edgeSince == 0L) edgeSince = now
                if (now - edgeSince > 650) {
                    edgeSince = now
                    val target = (pager.currentPage + if (nearRight) 1 else -1).coerceIn(0, pageCount - 1)
                    scope.launch { pager.animateScrollToPage(target) }
                }
            } else edgeSince = 0L
        },
        onDragEnd = { p ->
            drag?.let { d ->
                val request = dropFor(p, d.cell)
                val stack = stackOf(d)
                // The dock takes one item at a time: a stack dropped there is just the grabbed one.
                if (request != null) { if (stack != null && request !is DropRequest.ToDock) cb.onDropMany(stack, request) else cb.onDrop(request) }
            }
            drag = null; edgeSince = 0L
        },
        onDragCancel = { drag = null; edgeSince = 0L },
        onDown = { touch.itemDown = true },
    )

    val lens = LocalLens.current
    val latestDrag by androidx.compose.runtime.rememberUpdatedState(drag)
    val latestCb by androidx.compose.runtime.rememberUpdatedState(cb)
    val latestLayout by androidx.compose.runtime.rememberUpdatedState(layout)
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val marks = HomeMarks(
        ticked = if (editMode) cb.selected else emptySet(),
        dimmed = drag?.let { d -> stackOf(d)?.toSet()?.minus(d.cell.id) }.orEmpty(),
    )
    CompositionLocalProvider(LocalHomeMarks provides marks) {
    Box(
        modifier.fillMaxSize().onGloballyPositioned { rootOrigin = it.positionInRoot() }.pointerInput(editMode, lens) {
            detectTapGestures(
                onLongPress = { p ->
                    // A hold on an app, folder or widget is that item's own (its menu, or lifting it to move):
                    // Home's long press would also turn edit mode on behind the menu, where the next app tapped
                    // does not open.
                    if (touch.onItem) return@detectTapGestures
                    // With the lens on, Home's long-press action waits until the finger lifts without dragging.
                    if (lens != null && !editMode) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); lens.begin(p) } else cb.onEmptyLongPress()
                },
                onDoubleTap = { cb.onDoubleTap() }, onTap = { cb.onEmptyTap() },
            )
        }.then(if (lens != null) Modifier.lensDrag(lens, touch) { cb.onEmptyLongPress() } else Modifier)
            // A second finger tapping an app or folder while one is being dragged adds it to the stack.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var primary: androidx.compose.ui.input.pointer.PointerId? = null
                    val downs = HashMap<androidx.compose.ui.input.pointer.PointerId, Offset>()
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        ev.changes.forEach { c ->
                            if (c.pressed && !c.previousPressed) { if (primary == null) primary = c.id else downs[c.id] = c.position }
                            else if (c.previousPressed && !c.pressed && c.id != primary) {
                                val at = downs.remove(c.id)
                                val d = latestDrag
                                if (at != null && d != null && (c.position - at).getDistance() < viewConfiguration.touchSlop) {
                                    val root = c.position + rootOrigin
                                    val l = latestLayout; val hit = run {
                                        val cw = gridBounds.width / look.columns; val ch = gridBounds.height / look.rows
                                        val onPage = l.pages.getOrNull(pager.currentPage).orEmpty().firstOrNull { cell ->
                                            cell !is WidgetCell && Rect(gridBounds.left + cell.x * cw, gridBounds.top + cell.y * ch, gridBounds.left + (cell.x + 1) * cw, gridBounds.top + (cell.y + 1) * ch).contains(root)
                                        }
                                        onPage ?: l.dock.withIndex().firstOrNull { (i, cell) ->
                                            val w = dockBounds.width / look.dockSize
                                            cell !is WidgetCell && Rect(dockBounds.left + i * w, dockBounds.top, dockBounds.left + (i + 1) * w, dockBounds.bottom).contains(root)
                                        }?.value
                                    }
                                    val cbNow = latestCb
                                    if (hit != null && hit.id != d.cell.id && hit.id !in cbNow.selected && cbNow.canMove()) {
                                        if (d.cell.id !in cbNow.selected) cbNow.onToggleSelect(d.cell.id)
                                        cbNow.onToggleSelect(hit.id)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                }
                            }
                        }
                        if (ev.changes.none { it.pressed }) { primary = null; downs.clear() }
                    }
                }
            }
            // Innermost of Home's own handlers, so it sees each new touch first, right after the items did.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    touch.onItem = touch.itemDown
                    touch.itemDown = false
                }
            },
    ) {
        // Edit mode shrinks the whole page (keeping every cell the same shape, labels included) to make room for the bar.
        val editScale by androidx.compose.animation.core.animateFloatAsState(
            if (editMode) .86f else 1f, com.xenoorigin.xelauncher.design.XeMotion.spring(com.xenoorigin.xelauncher.design.LocalAnimationSpeed.current, dampingRatio = .78f, stiffness = 380f), label = "editScale",
        )
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            HorizontalPager(
                pager,
                Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    scaleX = editScale; scaleY = editScale
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                },
                beyondViewportPageCount = 1, userScrollEnabled = drag == null && lens?.active != true,
            ) { page ->
                val depthOn = com.xenoorigin.xelauncher.design.LocalAnimationSpeed.current != com.xenoorigin.xelauncher.design.AnimationSpeed.OFF
                Box(Modifier.fillMaxSize()
                    .graphicsLayer {
                        // Pages lean back and dim a little as they slide away, like turning a glass pane.
                        if (depthOn && drag == null) {
                            val d = com.xenoorigin.xelauncher.design.pageDepth((pager.currentPage - page) + pager.currentPageOffsetFraction)
                            scaleX = d.scale; scaleY = d.scale; rotationY = d.rotationY; alpha = d.alpha
                            cameraDistance = 14f * this.density
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 18.dp).onGloballyPositioned { if (page == pager.currentPage) gridBounds = it.boundsInRoot() }) {
                    PageGrid(layout.pages.getOrNull(page).orEmpty(), look, editMode, drag?.cell?.id ?: widgetEdit?.id, ::callbacksFor)
                }
            }
            PageDots(pageCount, pager)
            Dock(
                layout.dock, look, editMode, drag?.cell?.id, Modifier.onGloballyPositioned { dockBounds = it.boundsInRoot() }, ::callbacksFor,
                onLiquidLaunch = { cell, slot ->
                    val w = dockBounds.width / look.dockSize
                    val r = Rect(dockBounds.left + slot * w, dockBounds.top, dockBounds.left + (slot + 1) * w, dockBounds.bottom)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    when (cell) { is AppCell -> cb.onLaunch(cell.app, r); is FolderCell -> cb.onFolderOpen(cell, r); else -> Unit }
                },
            )
        }
        // The icon being dragged floats above everything.
        drag?.let { d ->
            Box(Modifier.offset { IntOffset((d.pos.x - d.grab.x).roundToInt(), (d.pos.y - d.grab.y).roundToInt()) }.graphicsLayer { scaleX = 1.12f; scaleY = 1.12f; alpha = .92f }) {
                val wc = d.cell as? WidgetCell
                if (wc != null) {
                    // A light stand-in while moving (the real widget view stays in its place).
                    val cwDp = with(density) { (gridBounds.width / look.columns).toDp() }
                    val chDp = with(density) { (gridBounds.height / look.rows).toDp() }
                    Box(Modifier.size(cwDp * wc.spanX - 12.dp, chDp * wc.spanY - 12.dp).glassTile(RoundedCornerShape(26.dp), LocalGlassStyle.current, Color.White.copy(alpha = .22f)))
                } else {
                    CellContent(d.cell, look, label = look.labels)
                    stackOf(d)?.let { StackBadge(it.size, Modifier.align(Alignment.TopEnd)) }
                }
            }
        }
        lens?.let { GlassLens(it) }
        widgetEdit?.let { we ->
            val pageCells = layout.pages.getOrNull(pager.currentPage).orEmpty()
            val wc = pageCells.filterIsInstance<WidgetCell>().firstOrNull { it.id == we.id }
            if (wc == null) { androidx.compose.runtime.LaunchedEffect(we.id) { we.done() }; return@let }
            val kind = com.xenoorigin.xelauncher.widgets.GlassWidgetKind.of(wc.kind)
            val taken = pageCells.filter { it.id != wc.id }.flatMap { c ->
                val (w, h) = (c as? WidgetCell)?.let { it.spanX to it.spanY } ?: (1 to 1)
                (0 until w).flatMap { dx -> (0 until h).map { dy -> (c.x + dx) to (c.y + dy) } }
            }.toSet()
            val min = kind?.let { com.xenoorigin.xelauncher.widgets.Span(it.minX, it.minY) } ?: com.xenoorigin.xelauncher.widgets.Span(1, 1)
            val max = com.xenoorigin.xelauncher.widgets.Span(look.columns, look.rows)
            val presets = kind?.presetSpans(look.columns, look.rows)
                ?: listOf(com.xenoorigin.xelauncher.widgets.Span(2, 1), com.xenoorigin.xelauncher.widgets.Span(2, 2), com.xenoorigin.xelauncher.widgets.Span(4, 2), com.xenoorigin.xelauncher.widgets.Span(4, 4))
                    .map { com.xenoorigin.xelauncher.widgets.Span(it.x.coerceAtMost(look.columns), it.y.coerceAtMost(look.rows)) }.distinct()
            androidx.activity.compose.BackHandler { we.done() }
            WidgetEditOverlay(wc, gridBounds, look.columns, look.rows, taken, min, max, presets, { s -> we.content(wc, s) }, we.place, we.remove, we.done)
        }
    }
    }
}

/**
 * Moves [lens] with the finger once a long press on empty space started it. Lifting without dragging
 * runs [onPlainLongPress] (Home's normal long-press action).
 */
/** Whether the current touch started on an item; items report their downs before Home sees them. */
private class HomeTouch {
    var itemDown = false
    var onItem = false
}

private fun Modifier.lensDrag(lens: LensState, touch: HomeTouch, onPlainLongPress: () -> Unit): Modifier = pointerInput(lens) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var last = down.position
        var travelled = 0f
        while (true) {
            val ev = awaitPointerEvent()
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (lens.active) {
                travelled += (c.position - last).getDistance()
                lens.moveTo(c.position)
                c.consume()
            }
            last = c.position
            if (!c.pressed) break
        }
        if (lens.active) {
            lens.end()
            if (travelled < viewConfiguration.touchSlop) onPlainLongPress()
        }
    }
}

@Composable
internal fun PageGrid(
    cells: List<HomeCell>, look: HomeLook, editMode: Boolean, draggingId: Long?,
    callbacksFor: (HomeCell, () -> LayoutCoordinates?, AppEntry?) -> ItemGestureCallbacks,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cw = maxWidth / look.columns; val ch = maxHeight / look.rows
        // Keyed by id: when an item is removed or moved, the others keep their own state (icon, widget view).
        cells.forEach { cell -> androidx.compose.runtime.key(cell.id) {
            val w = cell as? WidgetCell
            Box(
                Modifier.offset(cw * cell.x, ch * cell.y).size(cw * (w?.spanX ?: 1), ch * (w?.spanY ?: 1))
                    .then(if (w != null) Modifier.padding(6.dp) else Modifier),
                contentAlignment = Alignment.TopCenter,
            ) { HomeItem(cell, look, editMode, draggingId == cell.id, label = look.labels, callbacksFor) }
        } }
    }
}

@Composable
private fun HomeItem(
    cell: HomeCell, look: HomeLook, editMode: Boolean, isDragging: Boolean, label: Boolean,
    callbacksFor: (HomeCell, () -> LayoutCoordinates?, AppEntry?) -> ItemGestureCallbacks,
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val app = (cell as? AppCell)?.app
    val wiggle = wiggleAngle(editMode, cell.id)
    val cbs = callbacksFor(cell, { coords }, app)
    val latestCbs by androidx.compose.runtime.rememberUpdatedState(cbs)
    val latestEdit by androidx.compose.runtime.rememberUpdatedState(editMode)
    val isWidget = cell is WidgetCell
    val marks = LocalHomeMarks.current
    val ticked = cell.id in marks.ticked
    val dimmed = cell.id in marks.dimmed
    // While it is dragged, its page stays composed even when held at the edge turns Home two pages on: the touch
    // lives in this item, and a page that left composition took the drop (and the floating icon's end) with it.
    val pinnable = androidx.compose.ui.layout.LocalPinnableContainer.current
    androidx.compose.runtime.DisposableEffect(isDragging, pinnable) {
        val pin = if (isDragging) pinnable?.pin() else null
        onDispose { pin?.release() }
    }
    Box(
        Modifier.then(if (isWidget) Modifier.fillMaxSize() else Modifier)
            .appear(cell.y * look.columns + cell.x, distance = 46f, stepMs = 22, scaleFrom = .8f)
            .onGloballyPositioned { coords = it }
            .homeItemGestures(cell.id, { latestEdit }, { latestCbs })
            .graphicsLayer { rotationZ = if (isWidget) wiggle() * .3f else wiggle(); alpha = if (isDragging || dimmed) .25f else 1f },
    ) {
        CellContent(cell, look, label)
        if (ticked) TickBadge(Modifier.align(Alignment.TopEnd))
        // While editing, a cover over the widget takes the touches so it can be dragged instead of used.
        if (isWidget && editMode) Box(
            Modifier.matchParentSize().border(1.dp, Color.White.copy(alpha = .5f), RoundedCornerShape(26.dp))
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        )
    }
}

/** The tick on a ticked app or folder. */
@Composable
internal fun TickBadge(modifier: Modifier = Modifier) {
    Box(modifier.padding(2.dp).size(22.dp).background(Color(0xFF2F7BFF), CircleShape).border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(com.xenoorigin.xelauncher.R.drawable.ti_check), null, Modifier.size(14.dp), tint = Color.White)
    }
}

/** The count on a stack being carried. */
@Composable
private fun StackBadge(count: Int, modifier: Modifier = Modifier) {
    Box(modifier.padding(2.dp).size(26.dp).background(Color(0xFF2F7BFF), CircleShape).border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Text(count.toString(), color = Color.White, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}

@Composable
fun CellContent(cell: HomeCell, look: HomeLook, label: Boolean) {
    when (cell) {
        is AppCell -> AppIcon(cell.app, look.iconSize.dp, look.style(cell.app), look.shape, label)
        is FolderCell -> FolderIcon(cell, look, label)
        is WidgetCell -> LocalWidgetContent.current(cell)
    }
}

@Composable
fun FolderIcon(cell: FolderCell, look: HomeLook, label: Boolean) {
    val size = look.iconSize.dp
    Column(Modifier.width(size + 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val fs = look.shape.toShape()
        Box {
            val folderGlass = if (com.xenoorigin.xelauncher.design.LocalLiquidGlass.current) Modifier.size(size).liquidGlass(fs, film = .06f)
                else Modifier.size(size).glassTile(fs, LocalGlassStyle.current, Color.White.copy(alpha = .16f))
            Box(folderGlass) {
                val mini = size * .36f
                Column(Modifier.align(Alignment.Center), verticalArrangement = Arrangement.spacedBy(size * .06f)) {
                    cell.apps.take(4).chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(size * .06f)) {
                            row.forEach { IconTile(it, mini, look.style(it), look.shape) }
                        }
                    }
                }
            }
            // A folder shows everything unread inside it.
            com.xenoorigin.xelauncher.badges.UnreadBadge(
                com.xenoorigin.xelauncher.badges.badgeCountOf(cell.apps), size,
                Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-7).dp),
            )
        }
        if (label) Text(cell.name, style = XeType.Label, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Dock(
    cells: List<HomeCell>, look: HomeLook, editMode: Boolean, draggingId: Long?, modifier: Modifier,
    callbacksFor: (HomeCell, () -> LayoutCoordinates?, AppEntry?) -> ItemGestureCallbacks,
    onLiquidLaunch: (HomeCell, Int) -> Unit = { _, _ -> },
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // Liquid dock: slide a finger along it and the icons swell under it; lift to open the one beneath.
    var fingerX by remember { mutableStateOf<Float?>(null) }
    val lift = remember { androidx.compose.animation.core.Animatable(0f) }
    var rowWidth by remember { mutableStateOf(1f) }
    val liquid = look.liquidDock && !editMode
    // Read inside the gesture: the touch handler itself stays put when edit mode starts. Taking it off the Row
    // mid-touch (holding a dock app turns edit mode on) cut the icon underneath off from that same touch, so the
    // app could not be dragged and its menu stayed open.
    val liquidNow by androidx.compose.runtime.rememberUpdatedState(liquid)
    com.xenoorigin.xelauncher.design.LiquidSurface(RoundedCornerShape(36.dp), modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 10.dp).height(look.iconSize.dp + 30.dp)) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 10.dp).testTag("dock")
                .onGloballyPositioned { rowWidth = it.size.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(cells) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (!liquidNow) return@awaitEachGesture
                        var active = false
                        var x = down.position.x
                        while (true) {
                            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) {
                                if (active) {
                                    c.consume()
                                    val slot = (x / (rowWidth / look.dockSize)).toInt().coerceIn(0, look.dockSize - 1)
                                    cells.getOrNull(slot)?.let { onLiquidLaunch(it, slot) }
                                }
                                break
                            }
                            x = c.position.x
                            // edit mode began during this touch (a hold): the icon underneath takes it from here
                            if (!liquidNow) { if (active) fingerX = null; break }
                            val d = c.position - down.position
                            if (!active && kotlin.math.abs(d.x) > viewConfiguration.touchSlop && kotlin.math.abs(d.x) > kotlin.math.abs(d.y)) {
                                active = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch { lift.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .7f, stiffness = 600f)) }
                            }
                            if (active) { fingerX = x; c.consume() }
                        }
                        scope.launch { lift.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = .55f, stiffness = 380f)) }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            (0 until look.dockSize).forEach { slot ->
                Box(
                    Modifier.weight(1f).zIndex(if (fingerX != null) 1f else 0f).graphicsLayer {
                        val w = rowWidth / look.dockSize
                        val sc = 1f + (dockScale(fingerX, (slot + .5f) * w, w) - 1f) * lift.value
                        scaleX = sc; scaleY = sc
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                        translationY = -(sc - 1f) * size.height * .35f
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    cells.getOrNull(slot)?.let { HomeItem(it, look, editMode, draggingId == it.id, label = false, callbacksFor) }
                }
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, pager: PagerState) {
    if (count <= 1) { Spacer(Modifier.height(14.dp)); return }
    Row(Modifier.fillMaxWidth().height(22.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val active = pager.currentPage == i
            Box(Modifier.padding(horizontal = 4.dp).size(if (active) 7.dp else 6.dp).alpha(if (active) 1f else .4f).background(Color.White, CircleShape))
        }
    }
}

/** Gentle ±2° wiggle while editing, each icon slightly out of phase. */
@Composable
private fun wiggleAngle(editMode: Boolean, seed: Long): () -> Float {
    if (!editMode || LocalAnimationSpeed.current == AnimationSpeed.OFF) return { 0f }
    val t = rememberInfiniteTransition(label = "wiggle")
    val phase by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(280, easing = LinearEasing), RepeatMode.Restart), label = "p")
    val offset = (seed % 7) / 7f * 6.28f
    return { (sin(phase + offset) * 2f) }
}
