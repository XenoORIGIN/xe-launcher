package com.xenoorigin.xelauncher.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Apps and folders ticked on Home while editing. Lives only as long as edit mode (see [rememberHomeSelection]). */
class HomeSelection {
    var ids by mutableStateOf<Set<Long>>(emptySet())
        private set

    /** Ticks [id], or unticks it if it was ticked. */
    fun toggle(id: Long) { ids = if (id in ids) ids - id else ids + id }
    fun clear() { ids = emptySet() }
}

/** A selection that is emptied whenever [editMode] is off: leaving edit mode never moves or removes anything. */
@Composable
fun rememberHomeSelection(editMode: Boolean): HomeSelection {
    val s = remember { HomeSelection() }
    LaunchedEffect(editMode) { if (!editMode) s.clear() }
    return s
}

/** The selected cells in reading order: pages first (row by row), then the dock. Unknown ids are dropped. */
fun HomeLayout.selectedInOrder(ids: Set<Long>): List<HomeCell> =
    (pages.flatMap { p -> p.sortedWith(compareBy({ it.y }, { it.x })) } + dock).filter { it.id in ids && it !is WidgetCell }
