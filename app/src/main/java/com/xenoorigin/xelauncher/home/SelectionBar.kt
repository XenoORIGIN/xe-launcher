package com.xenoorigin.xelauncher.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.design.GlassPillButton
import com.xenoorigin.xelauncher.design.LocalXeScheme
import com.xenoorigin.xelauncher.design.XeType

/** Bar over Home's bottom while apps are ticked: what to do with all of them. [pages] counts Home's pages. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectionBar(
    count: Int, pages: Int,
    onMoveToPage: (Int) -> Unit, onPutInFolder: () -> Unit, onRemove: () -> Unit, onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var picking by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.sel_count, count), style = XeType.Headline, color = LocalXeScheme.current.text)
        if (picking) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (0 until pages).forEach { p -> GlassPillButton((p + 1).toString(), { picking = false; onMoveToPage(p) }) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPillButton(stringResource(R.string.sel_move_to_page), { picking = !picking })
            GlassPillButton(stringResource(R.string.sel_put_in_folder), onPutInFolder)
            GlassPillButton(stringResource(R.string.sel_remove), onRemove)
            GlassPillButton(stringResource(R.string.sel_clear), onClear)
        }
    }
}
