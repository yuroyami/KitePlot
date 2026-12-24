/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import io.github.yuroyami.kiteplot.format.PlotWords
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.DrawingDrag
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.SceneRect

/** What the gestures act on: the one panel of a [Plot], or the panel of a [Figure] where a gesture starts. */
internal interface InputTarget {
    /** Pixels per scene unit. */
    val density: Float

    /** The words for announcements. */
    val words: PlotWords

    /** Picks the panel at the pixel [at] for the gesture that starts there. */
    fun aim(at: Offset) {}

    /** The plot area of the picked panel in scene units, or null while there is none. */
    val panel: SceneRect?

    /** The view of the picked panel. */
    val view: PlotView

    fun dispatch(action: PlotAction)

    /** Shows everything in full again. */
    fun reset() = dispatch(PlotAction.Reset)

    /** Ends every selection. False when there is none. */
    fun clearSelection(): Boolean {
        if (view.selection.isEmpty()) return false
        dispatch(PlotAction.ClearSelection)
        return true
    }

    /** The hidden and the highlighted series that the legend shows. */
    val legendView: PlotView get() = view

    /** The series whose legend entry is at a scene point, or null. */
    fun legendAt(x: Float, y: Float): String?
    fun isolate(series: String)

    /** Where the mouse is, or where the last tap was, in scene units. */
    var pointer: Pair<Float, Float>?
    fun hitsAt(x: Float, y: Float, previous: PlotHit?): List<PlotHit>
    /** The plot area that holds the marks of the last [hitsAt]. */
    val hitPanel: SceneRect? get() = panel

    /**
     * Where the tooltip of [mark] points to, in pixels. After a zoom, the middle of a large mark can be out of view. Then it
     * is the pointer, or without one the nearest place in the plot area.
     */
    fun anchorOf(mark: PlotHit): Offset {
        val area = hitPanel
        if (area == null || area.contains(mark.x, mark.y)) return Offset(mark.x * density, mark.y * density)
        val (x, y) = pointer ?: (mark.x.coerceIn(area.left, area.right) to mark.y.coerceIn(area.top, area.bottom))
        return Offset(x * density, y * density)
    }

    fun marksInside(outline: FloatArray): Set<MarkKey>

    /** What a drag draws, or null. */
    val tool: DrawingTool?

    /** Starts a drag of [tool] at the pixel [at] in the picked panel. */
    fun startDrawing(at: Offset, reach: Float): DrawingDrag?

    /** The points of all drawings in scene units, as x, y pairs. */
    val drawingHandles: FloatArray

    /** The box of a brush in progress, in pixels. */
    var brushBox: Rect?

    /** The points of a lasso in progress, in pixels. */
    var lasso: List<Offset>

    /** The box that made the current selection, in pixels, while the picture still shows the same place. */
    val selectionBox: Rect?

    /** The [selectionBox] when it belongs to the picked panel. */
    val gripBox: Rect? get() = selectionBox

    /** Selects the marks in [box], and keeps the box for its handles when it holds any. */
    fun selectBox(box: Rect)

    /** True while the keyboard acts on this target. */
    var isFocused: Boolean

    /** The marks that the arrow keys visit, series by series. */
    val runs: List<MarkRun>

    /** The panel of the mark with keyboard focus. The other keys act on it. */
    var focusedPanel: Int

    /** Plays the target as sound, or ends the sound. False when it has none. */
    fun toggleSound(): Boolean = false
    val isPlaying: Boolean get() = false

    /** Plays one mark, when the target has sound. */
    fun play(mark: PlotHit) {}

    /** What keeps the plot area still during a gesture. */
    val calm: CalmMargins

    /** The stream time that a press holds, or null. */
    var pressPause: Long?
    val streamNewest: Long? get() = null
    val streamOldest: Long? get() = null
    val streamWindow: Long? get() = null
}

/** The marks of one series in the order of x. [place] names the panel for screen readers, or it is null in a plot with one panel. */
internal class MarkRun(val panel: Int, val place: String?, val marks: List<PlotHit>)

/** Draws the brush in progress and, with [keepsBox], the box of the selection with its handles. */
internal fun DrawScope.drawBrush(target: InputTarget, keepsBox: Boolean, ink: Color) {
    val selected = if (keepsBox && target.brushBox == null) target.selectionBox else null
    (target.brushBox ?: selected)?.let { box ->
        drawRect(ink.copy(alpha = 0.12f), box.topLeft, Size(box.width, box.height))
        drawRect(ink.copy(alpha = 0.6f), box.topLeft, Size(box.width, box.height), style = Stroke(1.dp.toPx()))
    }
    selected?.handles()?.forEach { drawCircle(ink, 3.5.dp.toPx(), it) }
    if (target.tool != null) {
        val handles = target.drawingHandles
        for (i in handles.indices step 2) drawCircle(ink, 3.5.dp.toPx(), Offset(handles[i] * target.density, handles[i + 1] * target.density))
    }
    val lasso = target.lasso
    if (lasso.size > 1) {
        val outline = Path().apply { moveTo(lasso[0].x, lasso[0].y); for (k in 1 until lasso.size) lineTo(lasso[k].x, lasso[k].y); close() }
        drawPath(outline, ink.copy(alpha = 0.12f))
        drawPath(outline, ink.copy(alpha = 0.6f), style = Stroke(1.dp.toPx()))
    }
}
