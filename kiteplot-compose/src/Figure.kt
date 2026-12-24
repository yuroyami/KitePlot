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
import io.github.yuroyami.kiteplot.FigureLegend
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.PlotWords
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.DrawingDrag
import io.github.yuroyami.kiteplot.pipeline.FigureFrame
import io.github.yuroyami.kiteplot.pipeline.FigureHit
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlinx.coroutines.flow.collectLatest
import io.github.yuroyami.kiteplot.theme.Theme

/**
 * Draws a [FigureSpec]: several plots on one grid with aligned plot areas and one legend. Screen readers hear the
 * figure title and a summary of each panel.
 *
 * With [interactive], the panel under the fingers or the mouse zooms, pans and shows a [tooltip] like a [Plot]. The
 * panels that share an axis with it zoom along on that axis. A double tap shows the panel and its shared axes in full
 * again. With [FigureSpec.shareSelection], a selection covers the same rows in every panel.
 *
 * The legend and the keys work as in a [Plot]. A click on an entry of the shared legend hides the series in every panel, and the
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
    val locale = currentPlotLocale()
    val zone = currentPlotTimeZone()
    val zoned = remember(spec, zone) { spec.inTimeZone(zone) }
    val words = locale.words
    val density = LocalDensity.current
    val readout = remember { PlotReadout() }
    val moves = !reducedMotion()
    val throwsErrors = plotErrorsThrow()
    val host = remember(measurer, density) { FigureHost(measurer, density.density) }
    SideEffect {
        host.spec = zoned
        host.state = state
        host.dark = dark
        host.theme = theme
        host.locale = locale
        host.throwsErrors = throwsErrors
    }
    LaunchedEffect(host) { host.prepareLargeSpecs() }
    LaunchedEffect(host, readout) { host.follow(readout) }
    LaunchedEffect(host, moves) { host.calm.settle { moves } }
    val ink = theme?.typography?.legend?.color?.toColor() ?: if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328)
    Box(
        modifier.onSizeChanged { host.size = it }.semantics {
            contentDescription = host.frame?.summary.orEmpty()
            if (interactive) customActions = buildList {
                add(CustomAccessibilityAction(words.resetView) { state.reset(); true })
                val isShared = spec.legend == FigureLegend.Shared
                for (panel in if (isShared) listOf(0) else spec.panels.indices.toList()) {
                    val legend = host.frame?.legendOf(panel).orEmpty()
                    val where = if (isShared) null else host.nameOf(panel)
                    for (item in legend) {
                        val label = item.label.toString()
                        add(CustomAccessibilityAction(if (item.hidden) words.show(label, where) else words.hide(label, where)) { host.useLegend(panel); host.dispatch(PlotAction.ToggleSeries(item.series)); true })
                        if (legend.size > 1) add(CustomAccessibilityAction(words.showOnly(label, where)) { host.useLegend(panel); host.isolate(item.series); true })
                    }
                }
            }
        },
    ) {
        Canvas(Modifier.matchParentSize().plotInput(host, readout, brush, wheelZoom, interactive)) {
            val frame = host.frame ?: return@Canvas
            state.frame = frame
            drawScene(frame.scene, measurer)
        }
        host.error?.let { PlotFailure(it, dark) }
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
    var locale: PlotLocale by mutableStateOf(PlotLocale.English)
    override val words: PlotWords get() = locale.words
    var size: IntSize by mutableStateOf(IntSize.Zero)

    private val pipeline = FigurePipeline(ComposeTextShaper(measurer, density))

    /** What a build depends on. Two keys with the same spec object are equal, so a comparison reads no data. */
    private class BuildKey(val spec: FigureSpec, val dark: Boolean, val theme: Theme?, val locale: PlotLocale) {
        override fun equals(other: Any?): Boolean = other is BuildKey && other.spec === spec && other.dark == dark && other.theme == theme && other.locale == locale
        override fun hashCode(): Int = locale.hashCode()
    }

    // The large figure that still has to be read in slices, or null when a frame can be made at once.
    private val toPrepare: BuildKey?
        get() = spec?.takeIf { s -> s.panels.sumOf { it.spec.rowCount.toLong() } > LARGE_ROWS && s.panels.none { it.spec.isLive } }?.let { BuildKey(it, dark, theme, locale) }
    private var prepared: BuildKey? by mutableStateOf(null)
    private var last: Pair<FigureFrame?, PlotSpecException?> = null to null

    /** Reads the data of a large figure between the frames of the screen. A new figure ends the work on the one before it. */
    suspend fun prepareLargeSpecs(): Unit = snapshotFlow { toPrepare }.collectLatest { key ->
        if (key == null) return@collectLatest
        val budget = FrameBudget()
        try {
            pipeline.prepare(key.spec, key.dark, key.theme, key.locale) { budget.pause() }
        } catch (_: PlotSpecException) {
            // The frame throws it again, where the error shows.
        }
        prepared = key
    }

    private val shown: Pair<FigureFrame?, PlotSpecException?> by derivedStateOf {
        if (toPrepare.let { it != null && it != prepared }) last else make().also { last = it }
    }

    private fun make(): Pair<FigureFrame?, PlotSpecException?> {
        val spec = spec
        pipeline.marginHold = calm.hold
        return if (spec == null || size.width <= 0 || size.height <= 0) null to null
        else try {
            pipeline.frame(spec, size.width / density, size.height / density, dark, density, theme, state.view, state.rules, locale) to null
        } catch (e: PlotSpecException) {
            if (throwsErrors) throw e
            null to e
        }
    }
    val frame: FigureFrame? get() = shown.first

    /** Why there is no frame, when the spec can not be built and errors do not throw. */
    val error: PlotSpecException? get() = shown.second
    var throwsErrors: Boolean by mutableStateOf(true)
    override val calm: CalmMargins = CalmMargins()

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
        val isOnSeries = action is PlotAction.ToggleSeries || action is PlotAction.HideOnly || action is PlotAction.Highlight
        calm.on(action)
        state.dispatch(if (isOnSeries) legendPanel else aimed, action)
    }

    // The panel of the legend entry that the pointer met last. It can differ from the panel that the keys act on.
    private var legendPanel = 0

    /** Makes the legend of [panel] the one that the next action on a series belongs to. */
    fun useLegend(panel: Int) {
        if (panel == legendPanel) return
        if (legendView.highlighted != null) dispatch(PlotAction.Highlight(null))
        legendPanel = panel
    }

    /** The name of a panel for screen readers. */
    fun nameOf(panel: Int): String = spec?.panels?.get(panel)?.spec.let { (it?.title ?: it?.subtitle ?: locale.words.panel(panel + 1)).toString() }

    override fun reset() = state.reset()

    override fun clearSelection(): Boolean {
        val selected = state.view.panels.filter { state.view[it].selection.isNotEmpty() }
        for (panel in selected) state.dispatch(panel, PlotAction.ClearSelection)
        return selected.isNotEmpty()
    }

    // A shared legend hides a series in every panel, so the first panel knows its state too.
    override val legendView: PlotView get() = state.view[legendPanel]

    override fun legendAt(x: Float, y: Float): String? {
        val now = frame ?: return null
        val series = now.legendAt(x, y) ?: return null
        useLegend(if (spec?.legend == FigureLegend.PerPanel) now.panelAt(x, y) ?: 0 else 0)
        return series
    }

    override fun isolate(series: String) {
        val hidden = legendView.hidden
        val others = frame?.legendOf(legendPanel).orEmpty().map { it.series }.toSet() - series
        dispatch(PlotAction.HideOnly(if (hidden.containsAll(others) && series !in hidden) hidden - others else others))
    }

    override var isFocused: Boolean by mutableStateOf(false)
    override var focusedPanel: Int by ::aimed

    override val runs: List<MarkRun>
        get() {
            return frame?.marks.orEmpty().groupBy { it.panel to it.mark.series }.map { (at, hits) ->
                MarkRun(at.first, nameOf(at.first), hits.map { it.mark }.sortedBy { it.x })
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
                focused != null -> readout.hits = now.marks.firstOrNull { it.panel == aimed && it.mark.key == focused }?.let { listOf(it.mark) } ?: return@collect readout.clear()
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
    override val tool: DrawingTool? get() = state.tool
    override fun startDrawing(at: Offset, reach: Float): DrawingDrag? = tool?.let { frame?.drawingDrag(aimed, it, at.x / density, at.y / density, reach / density) }
    override val drawingHandles: FloatArray get() = frame?.drawingHandles() ?: FloatArray(0)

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
