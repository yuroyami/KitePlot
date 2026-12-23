/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.FigureFrame
import io.github.yuroyami.kiteplot.pipeline.FigureHit
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.theme.Theme

/**
 * Draws a [FigureSpec]: several plots on one grid with aligned plot areas and one legend. Screen readers hear the
 * figure title and a summary of each panel.
 *
 * With [interactive], the panel under the fingers or the mouse zooms, pans and shows a [tooltip] like a [Plot]. The
 * panels that share an axis with it zoom along on that axis. A double tap shows the panel and its shared axes in full
 * again. With [FigureSpec.shareSelection], a selection covers the same rows in every panel.
 *
 * The legend and the keys work as in a [Plot], for all panels together: a click on an entry hides the series in every panel, and the
 * up and down arrows step from the last series of a panel to the next panel. The other keys act on the panel of the focused mark.
 *
 * @param state the zoom and the selection of each panel, to read them or to change them from outside.
 * @param dark picks the default dark theme. A theme in the spec or in [LocalPlotTheme] wins.
 * @param tooltip the content of the tooltip, or null for none.
 * @param brush what a brush does. A brush is a drag with Shift held on a mouse, or a drag after a long press on a
 *   touch screen.
 * @param wheelZoom when the mouse wheel zooms. Use [WheelZoom.WithModifier] for a figure in a scrolling page.
 */
@OptIn(ExperimentalKitePlotApi::class)
@Composable
public fun Figure(
    spec: FigureSpec,
    modifier: Modifier = Modifier,
    state: FigureState = rememberFigureState(),
    dark: Boolean = isSystemInDarkTheme(),
    interactive: Boolean = true,
    tooltip: (@Composable (hits: List<PlotHit>) -> Unit)? = { PlotTooltip(it, dark) },
    brush: BrushMode = BrushMode.Zoom,
    wheelZoom: WheelZoom = WheelZoom.Always,
) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val theme = LocalPlotTheme.current
    val density = LocalDensity.current
    val readout = remember { PlotReadout() }
    val host = remember(measurer, density) { FigureHost(measurer, density.density) }
    SideEffect {
        host.spec = spec
        host.state = state
        host.dark = dark
        host.theme = theme
    }
    LaunchedEffect(host, readout) { host.follow(readout) }
    val ink = theme?.typography?.legend?.color?.toColor() ?: if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328)
    Box(
        modifier.onSizeChanged { host.size = it }.semantics {
            contentDescription = host.frame?.summary.orEmpty()
            if (interactive) customActions = buildList {
                add(CustomAccessibilityAction("Reset view") { state.reset(); true })
                val legend = host.frame?.legend.orEmpty()
                for (item in legend) {
                    add(CustomAccessibilityAction("${if (item.hidden) "Show" else "Hide"} ${item.label}") { host.dispatch(PlotAction.ToggleSeries(item.series)); true })
                    if (legend.size > 1) add(CustomAccessibilityAction("Show only ${item.label}") { host.isolate(item.series); true })
                }
            }
        },
    ) {
        Canvas(Modifier.matchParentSize().plotInput(host, readout, brush, wheelZoom, interactive)) {
            val frame = host.frame ?: return@Canvas
            state.frame = frame
            drawScene(frame.scene, measurer)
        }
        if (interactive) FocusOverlay(host, readout, brush == BrushMode.Select, ink)
        val mark = readout.hits.firstOrNull()
        if (tooltip != null && mark != null) {
            PlotPopup(host.anchorOf(mark), readout.hitsFromTouch) { tooltip(listOf(mark)) }
        }
    }
}

/** What one [Figure] keeps between compositions. A gesture belongs to the panel where it starts. */
@Stable
private class FigureHost(measurer: TextMeasurer, override val density: Float) : InputTarget {
    var spec: FigureSpec? by mutableStateOf(null)
    var state: FigureState by mutableStateOf(FigureState())
    var dark: Boolean by mutableStateOf(false)
    var theme: Theme? by mutableStateOf(null)
    var size: IntSize by mutableStateOf(IntSize.Zero)

    private val pipeline = FigurePipeline(ComposeTextShaper(measurer, density))
    val frame: FigureFrame? by derivedStateOf {
        val spec = spec
        if (spec == null || size.width <= 0 || size.height <= 0) null
        else pipeline.frame(spec, size.width / density, size.height / density, dark, density, theme, state.view, state.rules)
    }

    private var aimed = 0
    private var lastHit: FigureHit? = null

    override fun aim(at: Offset) {
        aimed = frame?.panelAt(at.x / density, at.y / density) ?: -1
    }

    override val panel: SceneRect? get() = frame?.panels?.getOrNull(aimed)
    override val view: PlotView get() = state.view[aimed]

    override fun dispatch(action: PlotAction) {
        // A gesture can send several actions before the next frame. All of them use the axes in full, which stay the same.
        val now = frame ?: return
        state.frame = now
        state.dispatch(aimed, action)
    }

    override fun reset() = state.reset()

    override fun clearSelection(): Boolean {
        val selected = state.view.panels.filter { state.view[it].selection.isNotEmpty() }
        for (panel in selected) state.dispatch(panel, PlotAction.ClearSelection)
        return selected.isNotEmpty()
    }

    // The frame hides a series in every panel, so any panel knows the state of the legend.
    override val legendView: PlotView get() = state.view.let { all -> all.panels.firstOrNull()?.let { all[it] } ?: PlotView.Initial }
    override fun legendAt(x: Float, y: Float): String? = frame?.legendAt(x, y)

    override fun isolate(series: String) {
        val hidden = legendView.hidden
        val others = frame?.legend.orEmpty().map { it.series }.toSet() - series
        dispatch(PlotAction.HideOnly(if (hidden.containsAll(others) && series !in hidden) hidden - others else others))
    }

    override var isFocused: Boolean by mutableStateOf(false)
    override var focusedPanel: Int by ::aimed

    override val runs: List<MarkRun>
        get() {
            val spec = spec ?: return emptyList()
            return frame?.marks.orEmpty().groupBy { it.panel to it.mark.series }.map { (at, hits) ->
                val plot = spec.panels[at.first].spec
                MarkRun(at.first, (plot.title ?: plot.subtitle ?: "Panel ${at.first + 1}").toString(), hits.map { it.mark }.sortedBy { it.x })
            }
        }

    /** Keeps [readout] true when the figure changes. A selection leaves the marks in place, and any other change clears it unless its mark is still there. */
    suspend fun follow(readout: PlotReadout) {
        var before: FigureFrame? = null
        snapshotFlow { frame }.collect { now ->
            val old = before
            before = now
            if (old == null || (readout.hits.isEmpty() && readout.focusedMark == null)) return@collect
            val stays = now != null && now.panels == old.panels && now.panels.indices.all { now.view[it].x == old.view[it].x && now.view[it].y == old.view[it].y }
            val focused = readout.focusedMark
            val at = pointer
            when {
                !stays -> readout.clear()
                focused != null -> readout.hits = now!!.marks.firstOrNull { it.panel == aimed && it.mark.key == focused }?.let { listOf(it.mark) } ?: return@collect readout.clear()
                at != null -> readout.hits = hitsAt(at.first, at.second, null)
                else -> readout.clear()
            }
        }
    }

    override var pointer: Pair<Float, Float>? = null

    override fun hitsAt(x: Float, y: Float, previous: PlotHit?): List<PlotHit> {
        lastHit = frame?.nearest(x, y, previous = lastHit.takeIf { previous != null })
        return listOfNotNull(lastHit?.mark)
    }

    override val hitPanel: SceneRect? get() = lastHit?.let { frame?.panels?.getOrNull(it.panel) }

    override fun marksInside(outline: FloatArray): Set<MarkKey> = frame?.marksInside(aimed, outline).orEmpty()

    override var brushBox: Rect? by mutableStateOf(null)
    override var lasso: List<Offset> by mutableStateOf(emptyList())
    override var pressPause: Long? = null

    private var kept: KeptBox? by mutableStateOf(null)
    private var keptIn = -1

    override val selectionBox: Rect?
        get() {
            val k = kept ?: return null
            val view = state.view[keptIn]
            return k.box.takeIf { frame?.panels?.getOrNull(keptIn) == k.panel && view.x == k.x && view.y == k.y && view.selection == k.selection }
        }

    override val gripBox: Rect? get() = selectionBox.takeIf { keptIn == aimed }

    override fun selectBox(box: Rect) {
        val area = panel ?: return
        val keys = frame!!.marksIn(aimed, SceneRect(box.left / density, box.top / density, box.right / density, box.bottom / density))
        dispatch(PlotAction.Select(keys))
        keptIn = aimed
        kept = if (keys.isEmpty()) null else state.view[aimed].let { KeptBox(box, area, it.x, it.y, it.selection) }
    }
}
