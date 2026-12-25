/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.compose.Plot
import io.github.yuroyami.kiteplot.compose.three.Plot3D
import io.github.yuroyami.kiteplot.compose.three.rememberPlot3DState
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.three.View3D
import io.github.yuroyami.kiteplot.three.plot3D
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

// The code of README.md and of the page docs/3d.md. ReadmeTest compares the README with it and draws the pictures.

// --8<-- [start:first]
val week = listOf(
    "Mon" to 6200, "Tue" to 8100, "Wed" to 7400, "Thu" to 11300,
    "Fri" to 9800, "Sat" to 12500, "Sun" to 4300,
)

val steps = plot {
    title = "Steps per day"
    bar(week, x = { it.first }, y = { it.second })
}

@Composable
fun StepsPlot() {
    Plot(steps)
}
// --8<-- [end:first]

// --8<-- [start:waves]
val waves = plot3D {
    // Two sources, 7 apart. Each wave gets lower on its way out.
    val height = ValueGrid.of(90, 40) { column, row ->
        listOf(-3.5, 3.5).sumOf { source ->
            val distance = hypot(column * 0.18 - 8 - source, row * 0.18 - 3.5)
            cos(2.4 * distance) / sqrt(1 + distance)
        }
    }
    boxSize(3.0, 1.3, 0.32)
    surface(height, x = -8.0..8.0, y = -3.5..3.5) { colormap = Colormap.Plasma }
}
// --8<-- [end:waves]

// --8<-- [start:view]
val fromTheSide = View3D(azimuth = -66.0, elevation = 34.0, zoom = 2.0)

@Composable
fun WavesPlot() {
    Plot3D(waves, Modifier.fillMaxWidth().height(400.dp), rememberPlot3DState(fromTheSide))
}
// --8<-- [end:view]
