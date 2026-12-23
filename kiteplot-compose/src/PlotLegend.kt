/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The legend of the plot that uses [state] and [readout], to place anywhere. A tap on an entry hides or shows its series, and a
 * long press shows only that series.
 * Set the legend of the spec to `LegendPosition.None` so the plot does not draw its own.
 *
 * @param vertical one entry per line, or all entries in a row.
 */
@Composable
public fun PlotLegend(state: PlotState, readout: PlotReadout, modifier: Modifier = Modifier, vertical: Boolean = true, dark: Boolean = isSystemInDarkTheme()) {
    val ink = ink(dark)
    val onlyThis = currentPlotLocale().words.showOnlyThis
    val entries: @Composable () -> Unit = {
        for (item in readout.legend) {
            val alpha = if (item.hidden) 0.35f else 1f
            Row(
                Modifier
                    .semantics { toggleableState = ToggleableState(!item.hidden) }
                    .combinedClickable(role = Role.Checkbox, onLongClickLabel = onlyThis, onLongClick = { state.isolate(item.series, readout.legend) }) {
                        state.hide(item.series, !item.hidden)
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).background(item.color.toColor().copy(alpha = alpha), RoundedCornerShape(3.dp)))
                BasicText(item.label.toString(), Modifier.padding(start = 6.dp), style = TextStyle(color = ink.copy(alpha = alpha), fontSize = 13.sp))
            }
        }
    }
    if (vertical) Column(modifier) { entries() } else Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) { entries() }
}

/**
 * The data of the plot that uses [readout] as text, one line per mark, under a heading per series. It is the
 * accessible alternative to the drawing: it lists the marks the plot shows now, so a zoom narrows it.
 */
@Composable
public fun PlotDataTable(readout: PlotReadout, modifier: Modifier = Modifier, dark: Boolean = isSystemInDarkTheme()) {
    val ink = ink(dark)
    val groups = readout.visibleMarks.groupBy { it.series }
    LazyColumn(modifier) {
        for ((series, rows) in groups) {
            item(key = "series:$series") {
                BasicText(
                    series,
                    Modifier.padding(top = 8.dp, bottom = 4.dp).semantics { heading() },
                    style = TextStyle(color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                )
            }
            items(rows, key = { "${it.key} ${it.row}" }) { row ->
                BasicText(row.text, Modifier.padding(vertical = 2.dp), style = TextStyle(color = ink, fontSize = 13.sp))
            }
        }
    }
}

@Composable
private fun ink(dark: Boolean): Color =
    LocalPlotTheme.current?.typography?.legend?.color?.toColor() ?: if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328)
