/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline

/**
 * Draws a [FigureSpec]: several plots on one grid with aligned plot areas and one legend. The figure is static:
 * it has no hover, zoom or selection. Screen readers hear the figure title and a summary of each panel.
 */
@OptIn(ExperimentalKitePlotApi::class)
@Composable
public fun Figure(spec: FigureSpec, modifier: Modifier = Modifier, dark: Boolean = isSystemInDarkTheme()) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val theme = LocalPlotTheme.current
    val density = LocalDensity.current
    val pipeline = remember(measurer, density) { FigurePipeline(ComposeTextShaper(measurer, density.density)) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val frame by remember(pipeline, spec, dark, theme) {
        derivedStateOf { if (size.width > 0 && size.height > 0) pipeline.frame(spec, size.width / density.density, size.height / density.density, dark, density.density, theme) else null }
    }
    Canvas(modifier.onSizeChanged { size = it }.semantics { contentDescription = frame?.summary.orEmpty() }) {
        frame?.let { drawScene(it.scene, measurer) }
    }
}
