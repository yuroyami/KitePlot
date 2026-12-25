/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.compose.Plot
import io.github.yuroyami.kiteplot.compose.material3.MaterialPlotTheme
import io.github.yuroyami.kiteplot.compose.rememberLinkedPlotState
import io.github.yuroyami.kiteplot.compose.rememberPlotLink
import io.github.yuroyami.kiteplot.compose.rememberPlotState
import io.github.yuroyami.kiteplot.line

// The Compose code of the pages in docs/.

// --8<-- [start:linked]
@Composable
fun PriceDashboard(price: PlotSpec, volume: PlotSpec) {
    val link = rememberPlotLink()
    Column {
        Plot(price, Modifier.fillMaxWidth().height(280.dp), state = rememberLinkedPlotState(link))
        Plot(volume, Modifier.fillMaxWidth().height(120.dp), state = rememberLinkedPlotState(link))
    }
}
// --8<-- [end:linked]

// --8<-- [start:material]
@Composable
fun AppPlots(price: PlotSpec, volume: PlotSpec) {
    MaterialPlotTheme {
        PriceDashboard(price, volume)
    }
}
// --8<-- [end:material]

// --8<-- [start:state]
@Composable
fun PlotWithReset(spec: PlotSpec) {
    val state = rememberPlotState()
    Column {
        Plot(spec, Modifier.fillMaxWidth().height(280.dp), state)
        BasicText("Show all", Modifier.clickable { state.zoomTo(x = null, y = null) })
    }
}
// --8<-- [end:state]

// --8<-- [start:block]
@Composable
fun LivePlot(readings: State<List<Reading>>) {
    Plot(Modifier.fillMaxWidth().height(280.dp)) {
        line(readings.value, x = { it.date }, y = { it.value })
    }
}
// --8<-- [end:block]
