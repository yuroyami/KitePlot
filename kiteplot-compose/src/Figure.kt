/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.scene.Scene

/**
 * Draws a [FigureSpec]: several plots on one grid with aligned plot areas and one legend. The figure is static:
 * it has no hover, zoom or selection. Screen readers hear the figure title and a summary of each panel.
 */
@OptIn(ExperimentalKitePlotApi::class)
@Composable
public fun Figure(spec: FigureSpec, modifier: Modifier = Modifier, dark: Boolean = isSystemInDarkTheme()) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val density = LocalDensity.current
    val holder = remember(measurer, density) { FigureHolder(FigurePipeline(ComposeTextShaper(measurer, density.density))) }
    // The summary needs one layout. A small size is enough, since the summary does not depend on the size.
    val summary = remember(spec, dark) { holder.pipeline.scene(spec, 400f, 300f, dark); holder.pipeline.summary() }
    Canvas(modifier.semantics { contentDescription = summary }) {
        val w = size.width / density.density
        val h = size.height / density.density
        if (w > 0f && h > 0f) drawScene(holder.scene(spec, w, h, dark), measurer)
    }
}

// The pipeline and the last scene, so a redraw at the same size does not lay the figure out again.
private class FigureHolder(val pipeline: FigurePipeline) {
    private var key: List<Any>? = null
    private var last: Scene? = null

    fun scene(spec: FigureSpec, width: Float, height: Float, dark: Boolean): Scene {
        val k = listOf(spec, width, height, dark)
        if (k != key) { last = pipeline.scene(spec, width, height, dark); key = k }
        return last!!
    }
}
