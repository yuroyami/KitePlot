/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.abs
import kotlin.math.pow

/** The pointer and keyboard input of a plot. With [interactive] false, a press still holds a live plot. */
internal fun Modifier.plotInput(
    host: PlotHost, readout: PlotReadout, brush: BrushMode, wheelZoom: WheelZoom, interactive: Boolean, isLive: Boolean,
): Modifier {
    if (!interactive && !isLive) return this
    val pointer = pointerInput(host, readout, brush, wheelZoom, interactive, isLive) {
        val gestures = PlotGestures(this, host, readout, brush, wheelZoom, interactive, isLive)
        awaitPointerEventScope { with(gestures) { handleAll() } }
    }
    if (!interactive) return pointer
    return pointer.onKeyEvent { onPlotKey(host, readout, it) }.onFocusChanged { host.isFocused = it.isFocused }.focusable()
}

/** What the fingers on the plot do. A press starts [Undecided] and takes one of the others. */
private enum class Drag {
    Undecided,

    /** A drag that belongs to a parent, such as a scrolling page. */
    Foreign,

    /** Two fingers zoom and pan, and one finger pans a zoomed plot. */
    Transform,

    /** One finger moves through the history of a live plot. */
    Scrub,

    /** A box for [BrushMode]. */
    Brush,

    /** A drag of a side, a corner or the whole of the box that made the selection. */
    Resize,

    /** A finger after a long press, with the tooltip under it. */
    Inspect,

    /** The gesture already did its work, and the rest of it does nothing. */
    Done,
}

/** One detector for all pointer input, so two gestures never act on the same event. */
private class PlotGestures(
    private val scope: PointerInputScope,
    private val host: PlotHost,
    private val readout: PlotReadout,
    private val brush: BrushMode,
    private val wheelZoom: WheelZoom,
    private val interactive: Boolean,
    private val isLive: Boolean,
) {
    private val slop = scope.viewConfiguration.touchSlop
    private var lastTap: PointerInputChange? = null
    private var lastMouse: Offset? = null

    // Compose lets only functions of its own scope wait for pointer events.
    suspend fun AwaitPointerEventScope.handleAll() {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull() ?: continue
            when (event.type) {
                PointerEventType.Press -> if (!change.isConsumed) press(event, change)
                PointerEventType.Scroll -> if (interactive) wheel(event, change)
                PointerEventType.Move, PointerEventType.Enter -> if (interactive && change.type == PointerType.Mouse && !change.pressed) {
                    // Compose reports a resting mouse again when something moves under it, such as the tooltip. That must
                    // not take the focus from the keyboard.
                    val isResting = change.position == lastMouse && readout.focusedMark != null
                    lastMouse = change.position
                    if (!isResting) point(change.position, isTouch = false)
                }
                PointerEventType.Exit -> if (interactive && change.type == PointerType.Mouse) {
                    host.pointer = null
                    highlight(null)
                    if (readout.focusedMark == null) readout.hits = emptyList()
                }
            }
        }
    }

    private fun legendAt(at: Offset): String? = host.frame?.legendAt(at.x / host.density, at.y / host.density)

    private fun highlight(series: String?) {
        if (host.state.view.highlighted != series) host.dispatch(PlotAction.Highlight(series))
    }

    // Shows the tooltip for a point of the plot.
    private fun point(at: Offset, isTouch: Boolean) {
        val x = at.x / host.density
        val y = at.y / host.density
        if (!isTouch) highlight(legendAt(at)?.takeIf { it !in host.state.view.hidden })
        host.pointer = x to y
        val hits = host.hitsAt(x, y, readout.hits.firstOrNull())
        if (hits.map { it.key } == readout.hits.map { it.key }) return
        readout.hitsFromTouch = isTouch
        readout.focusedMark = null
        readout.hits = hits
    }

    private fun shareX(x: Float, panel: SceneRect): Double = ((x / host.density - panel.left) / panel.width).toDouble().coerceIn(0.0, 1.0)
    private fun shareY(y: Float, panel: SceneRect): Double = ((y / host.density - panel.top) / panel.height).toDouble().coerceIn(0.0, 1.0)

    private fun wheel(event: PointerEvent, change: PointerInputChange) {
        val keys = event.keyboardModifiers
        if (wheelZoom == WheelZoom.Never || (wheelZoom == WheelZoom.WithModifier && !keys.isCtrlPressed && !keys.isMetaPressed)) return
        val panel = host.frame?.panel ?: return
        host.dispatch(PlotAction.ZoomAt(1.1.pow(-change.scrollDelta.y.toDouble()), shareX(change.position.x, panel), shareY(change.position.y, panel)))
        change.consume()
    }

    // Follows the fingers from the first one down to the last one up.
    private suspend fun AwaitPointerEventScope.press(first: PointerEvent, down: PointerInputChange) {
        val isMouse = down.type == PointerType.Mouse
        val heldAt = if (isLive) host.frame?.streamNewest else null
        host.pressPause = heldAt
        var drag = Drag.Undecided
        if (interactive && isMouse && brush != BrushMode.None && first.keyboardModifiers.isShiftPressed) drag = Drag.Brush
        val entry = if (interactive) legendAt(down.position) else null
        if (entry != null && isMouse && first.keyboardModifiers.isShiftPressed) {
            host.isolate(entry)
            drag = Drag.Done
        }
        val box = if (interactive && brush == BrushMode.Select && entry == null && drag == Drag.Undecided) host.selectionBox else null
        val grip = box?.gripAt(down.position, with(scope) { (if (isMouse) 6.dp else 16.dp).toPx() })
        var now = down
        try {
            while (true) {
                val event = if (drag == Drag.Undecided && interactive && !isMouse) {
                    val left = scope.viewConfiguration.longPressTimeoutMillis - (now.uptimeMillis - down.uptimeMillis)
                    if (left <= 0) null else withTimeoutOrNull(left) { awaitPointerEvent() }
                } else {
                    awaitPointerEvent()
                }
                if (event == null && entry != null) {
                    host.isolate(entry)
                    drag = Drag.Done
                    continue
                }
                if (event == null && grip != null) {
                    drag = Drag.Resize
                    continue
                }
                if (event == null) {
                    drag = if (brush == BrushMode.None) Drag.Inspect else Drag.Brush
                    if (drag == Drag.Inspect) point(now.position, isTouch = true)
                    continue
                }
                val fingers = event.changes.count { it.pressed }
                if (fingers == 0) {
                    if (drag == Drag.Undecided && interactive && event.changes.none { it.isConsumed }) tap(event.changes.first())
                    if (drag == Drag.Brush || drag == Drag.Resize) brushed()
                    return
                }
                if (event.changes.any { it.isConsumed }) drag = Drag.Foreign
                now = event.changes.firstOrNull { it.id == down.id && it.pressed } ?: event.changes.first { it.pressed }
                val total = now.position - down.position
                val isStart = drag == Drag.Undecided
                if (isStart) drag = if (grip != null && fingers == 1 && total.getDistance() >= slop) Drag.Resize else decide(fingers, total, heldAt)
                if (fingers >= 2 && interactive && drag == Drag.Scrub) drag = Drag.Transform
                when (drag) {
                    Drag.Undecided, Drag.Foreign -> continue
                    Drag.Done -> Unit
                    // The way to the slop counts too, so the content stays under the finger.
                    Drag.Transform -> transform(event, if (isStart && fingers == 1) total else event.calculatePan())
                    Drag.Scrub -> scrub(heldAt!!, total.x)
                    Drag.Brush -> if (brush == BrushMode.Lasso) {
                        host.lasso = (host.lasso.ifEmpty { listOf(down.position) }) + now.position
                    } else host.brushBox = Rect(
                        minOf(down.position.x, now.position.x), minOf(down.position.y, now.position.y),
                        maxOf(down.position.x, now.position.x), maxOf(down.position.y, now.position.y),
                    )
                    Drag.Resize -> host.brushBox = box!!.dragged(grip!!, total, host.frame!!.panel.let { p ->
                        val d = host.density
                        Rect(p.left * d, p.top * d, p.right * d, p.bottom * d)
                    })
                    Drag.Inspect -> point(now.position, isTouch = true)
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } finally {
            host.pressPause = null
            host.brushBox = null
            host.lasso = emptyList()
        }
    }

    private fun decide(fingers: Int, total: Offset, heldAt: Long?): Drag = when {
        fingers >= 2 -> if (interactive) Drag.Transform else Drag.Foreign
        total.getDistance() < slop -> Drag.Undecided
        heldAt != null && abs(total.x) > abs(total.y) -> Drag.Scrub
        // In the full view a drag belongs to the page around the plot.
        interactive && host.state.view.isZoomed -> Drag.Transform
        else -> Drag.Foreign
    }

    private fun transform(event: PointerEvent, pan: Offset) {
        val panel = host.frame?.panel ?: return
        val zoom = event.calculateZoom()
        val center = event.calculateCentroid(useCurrent = false)
        if (zoom != 1f && center != Offset.Unspecified) host.dispatch(PlotAction.ZoomAt(zoom.toDouble(), shareX(center.x, panel), shareY(center.y, panel)))
        if (pan != Offset.Zero) {
            host.dispatch(PlotAction.PanBy((pan.x / host.density / panel.width).toDouble(), (pan.y / host.density / panel.height).toDouble()))
        }
    }

    // The trace follows the finger: a drag to the right shows older samples.
    private fun scrub(heldAt: Long, dx: Float) {
        val f = host.frame ?: return
        val window = f.streamWindow ?: return
        val earliest = minOf(heldAt, (f.streamOldest ?: heldAt) + window)
        host.pressPause = (heldAt - (dx / host.density / f.panel.width * window).toLong()).coerceIn(earliest, heldAt)
    }

    private fun tap(up: PointerInputChange) {
        up.consume()
        if (up.type == PointerType.Mouse) lastMouse = up.position
        val series = host.frame?.legendAt(up.position.x / host.density, up.position.y / host.density)
        if (series != null) {
            lastTap = null
            host.dispatch(PlotAction.ToggleSeries(series))
            // A hidden series can not stand out.
            if (up.type == PointerType.Mouse) highlight(series.takeIf { it !in host.state.view.hidden })
            return
        }
        val before = lastTap
        val isDouble = before != null && up.uptimeMillis - before.uptimeMillis <= scope.viewConfiguration.doubleTapTimeoutMillis + scope.viewConfiguration.doubleTapMinTimeMillis &&
            (up.position - before.position).getDistance() < slop * 4
        // The first tap shows the tooltip at once. It does not wait to see whether a second one follows.
        if (isDouble) {
            lastTap = null
            host.pointer = null
            readout.clear()
            host.dispatch(PlotAction.Reset)
        } else {
            lastTap = up
            point(up.position, isTouch = up.type != PointerType.Mouse)
        }
    }

    private fun brushed() {
        if (brush == BrushMode.Lasso) {
            val points = host.lasso
            if (points.size < 3) return
            val outline = FloatArray(points.size * 2) { i -> points[i / 2].let { if (i % 2 == 0) it.x else it.y } / host.density }
            return host.state.select(host.frame?.marksInside(outline).orEmpty())
        }
        val box = host.brushBox ?: return
        val panel = host.frame?.panel ?: return
        val least = with(scope) { 4.dp.toPx() }
        if (box.width < least || box.height < least) return
        when (brush) {
            BrushMode.Zoom -> host.dispatch(
                PlotAction.ZoomToBox(shareX(box.left, panel), shareY(box.top, panel), shareX(box.right, panel), shareY(box.bottom, panel)),
            )
            BrushMode.Select -> host.selectBox(box)
            BrushMode.None, BrushMode.Lasso -> Unit
        }
    }
}

private const val KEY_PAN = 0.1
private const val KEY_ZOOM = 1.25

private fun onPlotKey(host: PlotHost, readout: PlotReadout, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.isShiftPressed) {
        val pan = when (e.key) {
            Key.DirectionLeft -> PlotAction.PanBy(KEY_PAN, 0.0)
            Key.DirectionRight -> PlotAction.PanBy(-KEY_PAN, 0.0)
            Key.DirectionUp -> PlotAction.PanBy(0.0, KEY_PAN)
            Key.DirectionDown -> PlotAction.PanBy(0.0, -KEY_PAN)
            else -> null
        }
        if (pan != null) {
            host.dispatch(pan)
            return true
        }
    }
    when (e.key) {
        Key.DirectionLeft -> moveFocus(host, readout) { at, _ -> at - 1 }
        Key.DirectionRight -> moveFocus(host, readout) { at, _ -> at + 1 }
        Key.DirectionUp -> moveFocus(host, readout, series = -1)
        Key.DirectionDown -> moveFocus(host, readout, series = 1)
        Key.MoveHome -> moveFocus(host, readout) { _, _ -> 0 }
        Key.MoveEnd -> moveFocus(host, readout) { _, count -> count - 1 }
        Key.PageUp -> moveFocus(host, readout) { at, count -> at - maxOf(1, count / 10) }
        Key.PageDown -> moveFocus(host, readout) { at, count -> at + maxOf(1, count / 10) }
        Key.Enter, Key.NumPadEnter -> host.state.select(setOf(readout.focusedMark ?: return false))
        Key.Plus, Key.Equals, Key.NumPadAdd -> host.dispatch(PlotAction.ZoomAt(KEY_ZOOM))
        Key.Minus, Key.NumPadSubtract -> host.dispatch(PlotAction.ZoomAt(1 / KEY_ZOOM))
        Key.Zero -> host.dispatch(PlotAction.Reset)
        Key.S -> return host.toggleSound()
        Key.Escape -> if (host.audio?.isPlaying == true) {
            host.toggleSound()
        } else if (readout.focusedMark != null || host.state.view.selection.isNotEmpty()) {
            readout.clear()
            host.dispatch(PlotAction.ClearSelection)
        } else {
            host.dispatch(PlotAction.Reset)
        }
        else -> return false
    }
    return true
}

/**
 * Moves the keyboard focus, then shows and announces the mark. [series] steps to another series, to its mark that is
 * nearest in x. [to] gives the new place in the series from the old place and the number of marks.
 */
private fun moveFocus(host: PlotHost, readout: PlotReadout, series: Int = 0, to: (at: Int, count: Int) -> Int = { at, _ -> at }) {
    val all: List<List<PlotHit>> = host.frame?.marks.orEmpty().groupBy { it.series }.values.map { marks -> marks.sortedBy { it.x } }
    if (all.isEmpty()) return
    val current = readout.focusedMark
    val s = all.indexOfFirst { list -> list.any { it.key == current } }
    val marks: List<PlotHit>
    val m: Int
    if (s < 0) {
        marks = all[0]
        m = 0
    } else {
        val from = all[s].first { it.key == current }
        marks = all[(s + series).coerceIn(0, all.lastIndex)]
        m = if (series != 0) marks.indices.minBy { abs(marks[it].x - from.x) } else to(marks.indexOf(from), marks.size).coerceIn(0, marks.lastIndex)
    }
    val mark = marks[m]
    readout.focusedMark = mark.key
    readout.hitsFromTouch = false
    readout.hits = listOf(mark)
    readout.announcement = "${mark.text}, ${m + 1} of ${marks.size}"
    host.audio?.play(host.frame ?: return, mark)
}
