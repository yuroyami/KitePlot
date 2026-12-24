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

/** The pointer and keyboard input of a plot or a figure. With [interactive] false, a press still holds a live plot. */
internal fun Modifier.plotInput(
    host: InputTarget, readout: PlotReadout, brush: BrushMode, wheelZoom: WheelZoom, interactive: Boolean, isLive: Boolean = false,
): Modifier {
    val pointer = pointerGestures(host, readout, brush, wheelZoom, interactive, isLive)
    if (!interactive) return pointer
    return pointer.onKeyEvent { onPlotKey(host, readout, it) }.onFocusChanged { host.isFocused = it.isFocused }.focusable()
}

/** The pointer input of a plot or a figure. */
private fun Modifier.pointerGestures(
    target: InputTarget, readout: PlotReadout, brush: BrushMode, wheelZoom: WheelZoom, interactive: Boolean, isLive: Boolean = false,
): Modifier {
    if (!interactive && !isLive) return this
    return pointerInput(target, readout, brush, wheelZoom, interactive, isLive) {
        val gestures = PlotGestures(this, target, readout, brush, wheelZoom, interactive, isLive)
        awaitPointerEventScope { with(gestures) { handleAll() } }
    }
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

    /** A drag with a [io.github.yuroyami.kiteplot.interact.DrawingTool]. */
    Draw,

    /** A finger after a long press, with the tooltip under it. */
    Inspect,

    /** The gesture already did its work, and the rest of it does nothing. */
    Done,
}

/** One detector for all pointer input, so two gestures never act on the same event. */
private class PlotGestures(
    private val scope: PointerInputScope,
    private val target: InputTarget,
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
                    target.pointer = null
                    highlight(null)
                    if (readout.focusedMark == null) readout.hits = emptyList()
                }
            }
        }
    }

    private fun legendAt(at: Offset): String? = target.legendAt(at.x / target.density, at.y / target.density)

    private fun highlight(series: String?) {
        if (target.legendView.highlighted != series) target.dispatch(PlotAction.Highlight(series))
    }

    // Shows the tooltip for a point of the plot.
    private fun point(at: Offset, isTouch: Boolean) {
        val x = at.x / target.density
        val y = at.y / target.density
        if (!isTouch) highlight(legendAt(at)?.takeIf { it !in target.legendView.hidden })
        target.pointer = x to y
        val hits = target.hitsAt(x, y, readout.hits.firstOrNull())
        // Two panels of a figure can hold the same key, so the place counts too.
        if (hits.map { Triple(it.key, it.x, it.y) } == readout.hits.map { Triple(it.key, it.x, it.y) }) return
        readout.hitsFromTouch = isTouch
        readout.focusedMark = null
        readout.hits = hits
    }

    private fun shareX(x: Float, panel: SceneRect): Double = ((x / target.density - panel.left) / panel.width).toDouble().coerceIn(0.0, 1.0)
    private fun shareY(y: Float, panel: SceneRect): Double = ((y / target.density - panel.top) / panel.height).toDouble().coerceIn(0.0, 1.0)

    private fun wheel(event: PointerEvent, change: PointerInputChange) {
        val keys = event.keyboardModifiers
        if (wheelZoom == WheelZoom.Never || (wheelZoom == WheelZoom.WithModifier && !keys.isCtrlPressed && !keys.isMetaPressed)) return
        target.aim(change.position)
        val panel = target.panel ?: return
        target.dispatch(PlotAction.ZoomAt(1.1.pow(-change.scrollDelta.y.toDouble()), shareX(change.position.x, panel), shareY(change.position.y, panel)))
        change.consume()
    }

    // Follows the fingers from the first one down to the last one up.
    private suspend fun AwaitPointerEventScope.press(first: PointerEvent, down: PointerInputChange) {
        val isMouse = down.type == PointerType.Mouse
        target.aim(down.position)
        val heldAt = if (isLive) target.streamNewest else null
        target.pressPause = heldAt
        target.calm.isPressed = true
        var drag = Drag.Undecided
        if (interactive && isMouse && brush != BrushMode.None && first.keyboardModifiers.isShiftPressed) drag = Drag.Brush
        val entry = if (interactive) legendAt(down.position) else null
        if (entry != null && isMouse && first.keyboardModifiers.isShiftPressed) {
            target.isolate(entry)
            drag = Drag.Done
        }
        val box = if (interactive && brush == BrushMode.Select && entry == null && drag == Drag.Undecided) target.gripBox else null
        val grip = box?.gripAt(down.position, with(scope) { (if (isMouse) 6.dp else 16.dp).toPx() })
        val drawing = if (interactive && entry == null && drag == Drag.Undecided) target.startDrawing(down.position, with(scope) { (if (isMouse) 6.dp else 16.dp).toPx() }) else null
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
                    target.isolate(entry)
                    drag = Drag.Done
                    continue
                }
                if (event == null && drawing != null) {
                    drag = Drag.Draw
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
                    if (drag == Drag.Undecided && interactive && event.changes.none { it.isConsumed }) {
                        val drawn = drawing?.tap()
                        if (drawn != null) { event.changes.forEach { it.consume() }; target.dispatch(drawn) } else tap(event.changes.first())
                    }
                    if (drag == Drag.Brush || drag == Drag.Resize) brushed()
                    return
                }
                if (event.changes.any { it.isConsumed }) drag = Drag.Foreign
                now = event.changes.firstOrNull { it.id == down.id && it.pressed } ?: event.changes.first { it.pressed }
                val total = now.position - down.position
                val isStart = drag == Drag.Undecided
                if (isStart) drag = when {
                    fingers != 1 || total.getDistance() < slop || (drawing == null && grip == null) -> decide(fingers, total, heldAt)
                    drawing != null -> Drag.Draw
                    else -> Drag.Resize
                }
                if (fingers >= 2 && drag == Drag.Draw) {
                    // The first finger was the start of a pinch.
                    target.dispatch(drawing!!.cancel())
                    drag = Drag.Transform
                }
                if (fingers >= 2 && interactive && drag == Drag.Scrub) drag = Drag.Transform
                when (drag) {
                    Drag.Undecided, Drag.Foreign -> continue
                    Drag.Done -> Unit
                    // The way to the slop counts too, so the content stays under the finger.
                    Drag.Transform -> transform(event, if (isStart && fingers == 1) total else event.calculatePan())
                    Drag.Scrub -> scrub(heldAt!!, total.x)
                    Drag.Brush -> if (brush == BrushMode.Lasso) {
                        target.lasso = (target.lasso.ifEmpty { listOf(down.position) }) + now.position
                    } else target.brushBox = Rect(
                        minOf(down.position.x, now.position.x), minOf(down.position.y, now.position.y),
                        maxOf(down.position.x, now.position.x), maxOf(down.position.y, now.position.y),
                    )
                    Drag.Resize -> target.brushBox = box!!.dragged(grip!!, total, target.panel!!.let { p ->
                        val d = target.density
                        Rect(p.left * d, p.top * d, p.right * d, p.bottom * d)
                    })
                    Drag.Draw -> drawing!!.moveTo(now.position.x / target.density, now.position.y / target.density)?.let { target.dispatch(it) }
                    Drag.Inspect -> point(now.position, isTouch = true)
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } finally {
            target.pressPause = null
            target.calm.isPressed = false
            target.brushBox = null
            target.lasso = emptyList()
        }
    }

    private fun decide(fingers: Int, total: Offset, heldAt: Long?): Drag = when {
        fingers >= 2 -> if (interactive) Drag.Transform else Drag.Foreign
        total.getDistance() < slop -> Drag.Undecided
        heldAt != null && abs(total.x) > abs(total.y) -> Drag.Scrub
        // In the full view a drag belongs to the page around the plot.
        interactive && target.view.isZoomed -> Drag.Transform
        else -> Drag.Foreign
    }

    private fun transform(event: PointerEvent, pan: Offset) {
        val panel = target.panel ?: return
        val zoom = event.calculateZoom()
        val center = event.calculateCentroid(useCurrent = false)
        if (zoom != 1f && center != Offset.Unspecified) target.dispatch(PlotAction.ZoomAt(zoom.toDouble(), shareX(center.x, panel), shareY(center.y, panel)))
        if (pan != Offset.Zero) {
            target.dispatch(PlotAction.PanBy((pan.x / target.density / panel.width).toDouble(), (pan.y / target.density / panel.height).toDouble()))
        }
    }

    // The trace follows the finger: a drag to the right shows older samples.
    private fun scrub(heldAt: Long, dx: Float) {
        val panel = target.panel ?: return
        val window = target.streamWindow ?: return
        val earliest = minOf(heldAt, (target.streamOldest ?: heldAt) + window)
        target.pressPause = (heldAt - (dx / target.density / panel.width * window).toLong()).coerceIn(earliest, heldAt)
    }

    private fun tap(up: PointerInputChange) {
        up.consume()
        if (up.type == PointerType.Mouse) lastMouse = up.position
        val series = target.legendAt(up.position.x / target.density, up.position.y / target.density)
        if (series != null) {
            lastTap = null
            target.dispatch(PlotAction.ToggleSeries(series))
            // A hidden series can not stand out.
            if (up.type == PointerType.Mouse) highlight(series.takeIf { it !in target.legendView.hidden })
            return
        }
        val before = lastTap
        val isDouble = before != null && up.uptimeMillis - before.uptimeMillis <= scope.viewConfiguration.doubleTapTimeoutMillis + scope.viewConfiguration.doubleTapMinTimeMillis &&
            (up.position - before.position).getDistance() < slop * 4
        // The first tap shows the tooltip at once. It does not wait to see whether a second one follows.
        if (isDouble) {
            lastTap = null
            target.pointer = null
            readout.clear()
            target.dispatch(PlotAction.Reset)
        } else {
            lastTap = up
            point(up.position, isTouch = up.type != PointerType.Mouse)
        }
    }

    private fun brushed() {
        if (brush == BrushMode.Lasso) {
            val points = target.lasso
            if (points.size < 3) return
            val outline = FloatArray(points.size * 2) { i -> points[i / 2].let { if (i % 2 == 0) it.x else it.y } / target.density }
            return target.dispatch(PlotAction.Select(target.marksInside(outline)))
        }
        val box = target.brushBox ?: return
        val panel = target.panel ?: return
        val least = with(scope) { 4.dp.toPx() }
        if (box.width < least || box.height < least) return
        when (brush) {
            BrushMode.Zoom -> target.dispatch(
                PlotAction.ZoomToBox(shareX(box.left, panel), shareY(box.top, panel), shareX(box.right, panel), shareY(box.bottom, panel)),
            )
            BrushMode.Select -> target.selectBox(box)
            BrushMode.None, BrushMode.Lasso -> Unit
        }
    }
}

private const val KEY_PAN = 0.1
private const val KEY_ZOOM = 1.25

private fun onPlotKey(host: InputTarget, readout: PlotReadout, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    // A press on the legend of a figure picked no panel.
    if (host.panel == null) host.focusedPanel = 0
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
        Key.Enter, Key.NumPadEnter -> host.dispatch(PlotAction.Select(setOf(readout.focusedMark ?: return false)))
        Key.Plus, Key.Equals, Key.NumPadAdd -> host.dispatch(PlotAction.ZoomAt(KEY_ZOOM))
        Key.Minus, Key.NumPadSubtract -> host.dispatch(PlotAction.ZoomAt(1 / KEY_ZOOM))
        Key.Zero -> host.reset()
        Key.Delete, Key.Backspace -> {
            val drawings = host.view.drawings
            if (host.tool == null || drawings.isEmpty()) return false
            host.dispatch(PlotAction.SetDrawings(drawings.dropLast(1)))
        }
        Key.S -> return host.toggleSound()
        Key.Escape -> if (host.isPlaying) {
            host.toggleSound()
        } else {
            val hadFocus = readout.focusedMark != null
            readout.clear()
            if (!host.clearSelection() && !hadFocus) host.reset()
        }
        else -> return false
    }
    return true
}

/**
 * Moves the keyboard focus, then shows and announces the mark. [series] steps to another series, to its mark that is
 * nearest in x. After the last series of a panel comes the first one of the next panel. [to] gives the new place in the
 * series from the old place and the number of marks.
 */
private fun moveFocus(host: InputTarget, readout: PlotReadout, series: Int = 0, to: (at: Int, count: Int) -> Int = { at, _ -> at }) {
    val runs = host.runs
    if (runs.isEmpty()) return
    val current = readout.focusedMark
    // Two panels can hold the same key, so the panel counts too.
    val s = runs.indexOfFirst { run -> run.panel == host.focusedPanel && run.marks.any { it.key == current } }
    val run: MarkRun
    val m: Int
    if (s < 0) {
        run = runs[0]
        m = 0
    } else {
        val from = runs[s].marks.first { it.key == current }
        run = runs[(s + series).coerceIn(0, runs.lastIndex)]
        m = if (series == 0) to(run.marks.indexOf(from), run.marks.size).coerceIn(0, run.marks.lastIndex)
        // In another panel, the same x can be far away, so the focus starts at its first mark.
        else if (run.panel != runs[s].panel) 0
        else run.marks.indices.minBy { abs(run.marks[it].x - from.x) }
    }
    val mark = run.marks[m]
    val isNewPlace = s < 0 || run.panel != runs[s].panel
    host.focusedPanel = run.panel
    readout.focusedMark = mark.key
    readout.hitsFromTouch = false
    readout.hits = listOf(mark)
    readout.announcement = (if (isNewPlace && run.place != null) "${run.place}: " else "") + "${mark.text}, ${host.words.position(m + 1, run.marks.size)}"
    host.play(mark)
}
