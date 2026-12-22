/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.three

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.compose.LocalPlotTheme
import io.github.yuroyami.kiteplot.compose.WheelZoom
import io.github.yuroyami.kiteplot.compose.asTextShaper
import io.github.yuroyami.kiteplot.compose.drawScene
import io.github.yuroyami.kiteplot.compose.toColor
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.three.Plot3DSpec
import io.github.yuroyami.kiteplot.three.panelIn
import io.github.yuroyami.kiteplot.three.toScene

/**
 * Shows [spec]. It fills the space that its parent offers. In a scrolling column it is 320 dp high by default.
 *
 * With [interactive], a drag turns the plot, a pinch or the mouse wheel zooms it, and two fingers or a drag with Shift held
 * move it. A double tap resets the view. A drag on the plot never scrolls the page around it.
 *
 * When the plot has focus, the arrows turn it, Shift with an arrow moves it, plus and minus zoom, and 0 or Escape resets.
 *
 * @param state the view, to read it or to change it from outside.
 * @param dark picks the default dark theme. A theme in the spec or in [LocalPlotTheme] wins.
 * @param wheelZoom when the mouse wheel zooms. Use [WheelZoom.WithModifier] for a plot in a scrolling page.
 */
@Composable
public fun Plot3D(
    spec: Plot3DSpec,
    modifier: Modifier = Modifier,
    state: Plot3DState = rememberPlot3DState(),
    dark: Boolean = isSystemInDarkTheme(),
    interactive: Boolean = true,
    wheelZoom: WheelZoom = WheelZoom.Always,
) {
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val density = LocalDensity.current
    val shaper = remember(measurer, density) { measurer.asTextShaper(density) }
    val theme = LocalPlotTheme.current ?: if (dark) Theme.KiteDark else Theme.KiteLight
    var isFocused by remember { mutableStateOf(false) }
    Spacer(
        modifier.plotSize()
            .semantics {
                contentDescription = spec.summary
                if (interactive) customActions = listOf(
                    action("Turn left") { state.view = state.view.orbited(KEY_ACTION, 0.0) },
                    action("Turn right") { state.view = state.view.orbited(-KEY_ACTION, 0.0) },
                    action("Reset view") { state.reset() },
                )
            }
            .then(
                if (interactive) Modifier.orbitInput(state, wheelZoom, onFocus = { isFocused = it }) { w, h ->
                    spec.panelIn(w / density.density, h / density.density, theme, shaper)
                } else Modifier,
            )
            // The block runs again when the view or the size changes. Nothing recomposes for a turn.
            .drawWithCache {
                val scene = spec.toScene(size.width / this.density, size.height / this.density, state.view, theme, shaper)
                onDrawBehind {
                    drawScene(scene, measurer)
                    if (isFocused) {
                        val w = 2.dp.toPx()
                        val ink = theme.typography.legend.color.toColor()
                        drawRoundRect(ink, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(4.dp.toPx()), style = Stroke(w))
                    }
                }
            },
    )
}

private const val KEY_ACTION = 30.0

private fun action(label: String, block: () -> Unit) = CustomAccessibilityAction(label) { block(); true }

/** Fills the space that the parent offers. Where that space has no end, the plot takes a default size. */
private fun Modifier.plotSize(): Modifier = layout { measurable, c ->
    val w = if (c.hasBoundedWidth) c.maxWidth else maxOf(c.minWidth, 320.dp.roundToPx())
    val h = if (c.hasBoundedHeight) c.maxHeight else maxOf(c.minHeight, 320.dp.roundToPx())
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(w, h) { placeable.place(0, 0) }
}
