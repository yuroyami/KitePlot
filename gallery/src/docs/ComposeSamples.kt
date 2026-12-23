/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.compose.Plot
import io.github.yuroyami.kiteplot.compose.material3.MaterialPlotTheme
import io.github.yuroyami.kiteplot.compose.rememberLinkedPlotState
import io.github.yuroyami.kiteplot.compose.rememberPlotLink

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
