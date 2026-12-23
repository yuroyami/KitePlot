/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.pipeline.FigureHit
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotHit

/**
 * Draws a [FigureSpec]: several plots on one grid with aligned plot areas and one legend. Screen readers hear the
 * figure title and a summary of each panel.
 *
 * The [tooltip] shows the mark under the mouse, or the mark that a finger taps. A figure has no zoom and no
 * selection.
 *
 * @param dark picks the default dark theme. A theme in the spec or in [LocalPlotTheme] wins.
 * @param tooltip the content of the tooltip, or null for none.
 */
@OptIn(ExperimentalKitePlotApi::class)
@Composable
public fun Figure(
    spec: FigureSpec,
    modifier: Modifier = Modifier,
    dark: Boolean = isSystemInDarkTheme(),
    tooltip: (@Composable (hits: List<PlotHit>) -> Unit)? = { PlotTooltip(it, dark) },
) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val theme = LocalPlotTheme.current
    val density = LocalDensity.current
    val pipeline = remember(measurer, density) { FigurePipeline(ComposeTextShaper(measurer, density.density)) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val frame by remember(pipeline, spec, dark, theme) {
        derivedStateOf { if (size.width > 0 && size.height > 0) pipeline.frame(spec, size.width / density.density, size.height / density.density, dark, density.density, theme) else null }
    }
    // A new frame puts the marks at new places, so the tooltip of the old frame goes away with it.
    var hit by remember(frame) { mutableStateOf<FigureHit?>(null) }
    var fromTouch by remember { mutableStateOf(false) }
    val input = if (tooltip == null) Modifier else Modifier.pointerInput(frame) {
        fun show(at: Offset, touch: Boolean) {
            fromTouch = touch
            hit = frame?.nearest(at.x / density.density, at.y / density.density, previous = hit)
        }
        awaitPointerEventScope {
            var down: Offset? = null
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.first()
                val mouse = change.type == PointerType.Mouse
                when (event.type) {
                    PointerEventType.Move, PointerEventType.Enter -> if (mouse && !change.pressed) show(change.position, touch = false)
                    PointerEventType.Exit -> if (mouse) hit = null
                    PointerEventType.Press -> down = change.position.takeIf { !mouse && event.changes.size == 1 }
                    PointerEventType.Release -> {
                        val start = down
                        down = null
                        if (start != null && !change.isConsumed && (change.position - start).getDistance() < viewConfiguration.touchSlop) show(change.position, touch = true)
                    }
                }
            }
        }
    }
    Box(modifier.onSizeChanged { size = it }.semantics { contentDescription = frame?.summary.orEmpty() }) {
        Canvas(Modifier.matchParentSize().then(input)) {
            frame?.let { drawScene(it.scene, measurer) }
        }
        val mark = hit?.mark
        if (tooltip != null && mark != null) PlotPopup(Offset(mark.x * density.density, mark.y * density.density), fromTouch) { tooltip(listOf(mark)) }
    }
}
