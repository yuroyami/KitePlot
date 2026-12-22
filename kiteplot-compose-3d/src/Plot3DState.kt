/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.three

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.yuroyami.kiteplot.three.Projection3D
import io.github.yuroyami.kiteplot.three.View3D

/** The place a [Plot3D] is seen from. Plots that share one state turn together. [home] is the view that a reset goes back to. */
@Stable
public class Plot3DState(public val home: View3D = View3D()) {
    public var view: View3D by mutableStateOf(home)

    /** Goes back to [home]. */
    public fun reset() {
        view = home
    }

    public companion object {
        /** Saves the view. [home] is not saved. */
        public fun saver(home: View3D = View3D()): Saver<Plot3DState, List<Double>> = Saver(
            save = {
                val v = it.view
                // 0 stands for the view with no perspective.
                arrayListOf(v.azimuth, v.elevation, v.zoom, v.panX, v.panY, (v.projection as? Projection3D.Perspective)?.fieldOfView ?: 0.0)
            },
            restore = { s ->
                Plot3DState(home).apply {
                    view = View3D(s[0], s[1], s[2], s[3], s[4], if (s[5] == 0.0) Projection3D.Orthographic else Projection3D.Perspective(s[5]))
                }
            },
        )
    }
}

/** A [Plot3DState] that survives recreation, such as a screen rotation. */
@Composable
public fun rememberPlot3DState(home: View3D = View3D()): Plot3DState =
    rememberSaveable(home, saver = Plot3DState.saver(home)) { Plot3DState(home) }
