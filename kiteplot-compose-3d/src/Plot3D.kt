/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.three

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.compose.LocalPlotTheme
import io.github.yuroyami.kiteplot.compose.currentPlotLocale
import io.github.yuroyami.kiteplot.compose.PlotPopup
import io.github.yuroyami.kiteplot.compose.PlotTooltip
import io.github.yuroyami.kiteplot.compose.WheelZoom
import io.github.yuroyami.kiteplot.compose.isMotionReduced
import io.github.yuroyami.kiteplot.compose.asTextShaper
import io.github.yuroyami.kiteplot.compose.drawScene
import io.github.yuroyami.kiteplot.compose.toColor
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.three.Plot3DSpec
import io.github.yuroyami.kiteplot.three.Renderer3D
import io.github.yuroyami.kiteplot.three.SoftwareRenderer3D
import io.github.yuroyami.kiteplot.three.View3D
import io.github.yuroyami.kiteplot.three.hitAt
import io.github.yuroyami.kiteplot.three.panelIn
import io.github.yuroyami.kiteplot.three.toScene
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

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
 * @param animate true keeps the plot turning for a moment after a quick drag. The system setting for less motion turns this off too.
 * @param renderer draws the marks, for example `gpuRenderer()` of the module `kiteplot-gpu`. Null uses a [SoftwareRenderer3D],
 * which draws coarser pixels on a dense screen while the view moves, and sharp ones shortly after.
 * @param tooltip the content of the tooltip, or null for none. A tap or the mouse shows it for the mark at that place.
 */
@Composable
public fun Plot3D(
    spec: Plot3DSpec,
    modifier: Modifier = Modifier,
    state: Plot3DState = rememberPlot3DState(),
    dark: Boolean = isSystemInDarkTheme(),
    interactive: Boolean = true,
    wheelZoom: WheelZoom = WheelZoom.Always,
    animate: Boolean = true,
    renderer: Renderer3D? = null,
    tooltip: (@Composable (hit: PlotHit) -> Unit)? = { PlotTooltip(listOf(it), dark) },
) {
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val quick = remember { SoftwareRenderer3D(samples = 1) }
    val pixelsPerDp = LocalDensity.current.density
    // From three pixels per dp on, a step at an edge is too small to see, and four samples for each pixel cost too much.
    val fine = remember(pixelsPerDp < 3f) { SoftwareRenderer3D(samples = if (pixelsPerDp < 3f) 2 else 1) }
    var isMoving by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.view }.drop(1).collectLatest {
            isMoving = true
            delay(REST_MILLIS)
            isMoving = false
        }
    }
    val density = LocalDensity.current
    val shaper = remember(measurer, density) { measurer.asTextShaper(density) }
    val theme = LocalPlotTheme.current ?: if (dark) Theme.KiteDark else Theme.KiteLight
    val locale = currentPlotLocale()
    val words = (spec.locale ?: locale).words
    var isFocused by remember { mutableStateOf(false) }
    var pointed by remember(spec) { mutableStateOf<Pointed?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val onPoint = { at: Offset?, isTouch: Boolean ->
        val d = density.density
        val hit = if (at == null || tooltip == null) null else spec.hitAt(at.x / d, at.y / d, size.width / d, size.height / d, state.view, theme, shaper, locale = locale)
        // The same mark keeps its tooltip in place, but on a surface the values follow the pointer.
        if (hit?.key != pointed?.hit?.key || hit?.text != pointed?.hit?.text || pointed?.view != state.view) pointed = hit?.let { Pointed(it, state.view, isTouch) }
    }
    Box(modifier.plotSize().onSizeChanged { size = it }) {
        Spacer(
            Modifier.matchParentSize()
                .semantics {
                    contentDescription = spec.summaryIn(locale)
                    if (interactive) customActions = listOf(
                        action(words.turnLeft) { state.view = state.view.orbited(KEY_ACTION, 0.0) },
                        action(words.turnRight) { state.view = state.view.orbited(-KEY_ACTION, 0.0) },
                        action(words.resetView) { state.reset() },
                    )
                }
                .then(
                    if (interactive) Modifier.orbitInput(state, wheelZoom, animate && !isMotionReduced(), onFocus = { isFocused = it }, onPoint = onPoint) { w, h ->
                        spec.panelIn(w / density.density, h / density.density, theme, shaper, locale)
                    } else Modifier,
                )
                // The block runs again when the view or the size changes. A turn does not recompose the plot.
                .drawWithCache {
                    val scene = spec.toScene(
                        this.size.width / this.density, this.size.height / this.density, state.view, theme, shaper, locale, renderer ?: if (isMoving) quick else fine,
                        pixelScale = if (isMoving && renderer == null) minOf(this.density, 1f) else this.density,
                    )
                    onDrawBehind {
                        drawScene(scene, measurer)
                        if (isFocused) {
                            val w = 2.dp.toPx()
                            val ink = theme.typography.legend.color.toColor()
                            drawRoundRect(ink, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), CornerRadius(4.dp.toPx()), style = Stroke(w))
                        }
                    }
                },
        )
        // A turn moves the marks, so the tooltip of the last view goes away. A resting mouse then finds the mark of the new one.
        val shown = pointed
        val isCurrent by remember(state, spec) { derivedStateOf { pointed?.view == state.view } }
        if (tooltip != null && shown != null && isCurrent) {
            PlotPopup(Offset(shown.hit.x * density.density, shown.hit.y * density.density), shown.isTouch) { tooltip(shown.hit) }
        }
    }
}

/** The mark under the pointer, in the view that it was found in. */
private class Pointed(val hit: PlotHit, val view: View3D, val isTouch: Boolean)

// How long the view rests before the plot draws all pixels again.
private const val REST_MILLIS = 150L
private const val KEY_ACTION = 30.0

private fun action(label: String, block: () -> Unit) = CustomAccessibilityAction(label) { block(); true }

/** Fills the space that the parent offers. Where that space has no end, the plot takes a default size. */
private fun Modifier.plotSize(): Modifier = layout { measurable, c ->
    val w = if (c.hasBoundedWidth) c.maxWidth else maxOf(c.minWidth, 320.dp.roundToPx())
    val h = if (c.hasBoundedHeight) c.maxHeight else maxOf(c.minHeight, 320.dp.roundToPx())
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(w, h) { placeable.place(0, 0) }
}
