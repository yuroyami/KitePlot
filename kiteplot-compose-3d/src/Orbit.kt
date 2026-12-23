/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.three

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Velocity
import io.github.yuroyami.kiteplot.compose.WheelZoom
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.pow

/** The pointer and keyboard input of a 3D plot. With [glides], a quick drag keeps turning for a moment. [panel] gives the panel in dp for a plot size in pixels. */
@Composable
internal fun Modifier.orbitInput(
    state: Plot3DState, wheelZoom: WheelZoom, glides: Boolean, onFocus: (Boolean) -> Unit, onPoint: (at: Offset?, isTouch: Boolean) -> Unit,
    panel: (width: Float, height: Float) -> SceneRect,
): Modifier {
    val latest by rememberUpdatedState(panel)
    val point by rememberUpdatedState(onPoint)
    val scope = rememberCoroutineScope()
    val glide = remember(state, scope, glides) { if (glides) Glide(state, scope) else null }
    return pointerInput(state, wheelZoom, glide) {
        val gestures = OrbitGestures(state, wheelZoom, glide, density, viewConfiguration.touchSlop, viewConfiguration.doubleTapTimeoutMillis, { at, touch -> point(at, touch) }) {
            latest(size.width.toFloat(), size.height.toFloat())
        }
        awaitPointerEventScope { with(gestures) { handleAll() } }
    }.onKeyEvent { onOrbitKey(state, it) }.onFocusChanged { onFocus(it.isFocused) }.focusable()
}

private class OrbitGestures(
    private val state: Plot3DState,
    private val wheelZoom: WheelZoom,
    private val glide: Glide?,
    private val density: Float,
    private val slop: Float,
    private val doubleTapMillis: Long,
    private val onPoint: (at: Offset?, isTouch: Boolean) -> Unit,
    private val panel: () -> SceneRect,
) {
    private var lastTap: PointerInputChange? = null

    suspend fun AwaitPointerEventScope.handleAll() {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull() ?: continue
            when (event.type) {
                PointerEventType.Press -> if (!change.isConsumed) press(change)
                PointerEventType.Scroll -> wheel(event, change)
                PointerEventType.Move, PointerEventType.Enter -> if (change.type == PointerType.Mouse && !change.pressed) onPoint(change.position, false)
                PointerEventType.Exit -> if (change.type == PointerType.Mouse) onPoint(null, false)
            }
        }
    }

    private fun wheel(event: PointerEvent, change: PointerInputChange) {
        val keys = event.keyboardModifiers
        if (wheelZoom == WheelZoom.Never || (wheelZoom == WheelZoom.WithModifier && !keys.isCtrlPressed && !keys.isMetaPressed)) return
        zoomBy(1.1.pow(-change.scrollDelta.y.toDouble()), change.position)
        change.consume()
    }

    private fun zoomBy(factor: Double, at: Offset) {
        val p = panel()
        val x = (at.x / density - (p.left + p.right) / 2) / p.width
        val y = (at.y / density - (p.top + p.bottom) / 2) / p.height
        state.view = state.view.zoomedAt(factor, x.toDouble(), y.toDouble())
    }

    private fun move(by: Offset) {
        val p = panel()
        val v = state.view
        state.view = v.copy(panX = v.panX + by.x / density / p.width, panY = v.panY + by.y / density / p.height)
    }

    // A drag across the whole plot turns it by half a circle, and the near side follows the finger.
    private fun AwaitPointerEventScope.turn(by: Offset) {
        state.view = state.view.orbited(-by.x * degreesPerPixel(), by.y * degreesPerPixel())
    }

    private fun AwaitPointerEventScope.degreesPerPixel(): Double = 180.0 / minOf(size.width, size.height).coerceAtLeast(1)

    // The end of a turn: it goes on at the speed of the finger, or rests here.
    private fun AwaitPointerEventScope.letGo(speed: Velocity) {
        if (glide == null) state.view = state.view.snapped() else glide.start(-speed.x * degreesPerPixel(), speed.y * degreesPerPixel())
    }

    // Follows the fingers from the first one down to the last one up.
    private suspend fun AwaitPointerEventScope.press(down: PointerInputChange) {
        var moved = Offset.Zero
        var isDrag = false
        var turned = false
        val speed = VelocityTracker()
        speed.addPointerInputChange(down)
        glide?.stop()
        while (true) {
            val event = awaitPointerEvent()
            val fingers = event.changes.count { it.pressed }
            if (fingers == 0) {
                if (turned) {
                    if (event.changes.size == 1) speed.addPointerInputChange(event.changes.first())
                    letGo(speed.calculateVelocity())
                }
                if (!isDrag && event.changes.none { it.isConsumed }) tap(event.changes.first())
                return
            }
            // A parent took this gesture.
            if (!isDrag && event.changes.any { it.isConsumed }) {
                do { val next = awaitPointerEvent() } while (next.changes.any { it.pressed })
                return
            }
            if (fingers == 1 && !event.keyboardModifiers.isShiftPressed) event.changes.first { it.pressed }.let(speed::addPointerInputChange) else speed.resetTracking()
            var pan = event.calculatePan()
            if (!isDrag) {
                moved += pan
                isDrag = fingers >= 2 || moved.getDistance() >= slop
                if (!isDrag) continue
                // The way to the slop counts too, so the plot stays under the finger.
                pan = moved
            }
            if (fingers >= 2) {
                val zoom = event.calculateZoom()
                val center = event.calculateCentroid(useCurrent = false)
                if (zoom != 1f && center != Offset.Unspecified) zoomBy(zoom.toDouble(), center)
                move(pan)
            } else if (event.keyboardModifiers.isShiftPressed) {
                move(pan)
            } else {
                turn(pan)
                turned = true
            }
            event.changes.forEach { it.consume() }
        }
    }

    private fun tap(up: PointerInputChange) {
        up.consume()
        val before = lastTap
        val isDouble = before != null && up.uptimeMillis - before.uptimeMillis <= doubleTapMillis && (up.position - before.position).getDistance() < slop * 4
        lastTap = if (isDouble) null else up
        if (isDouble) {
            onPoint(null, false)
            state.reset()
        } else {
            onPoint(up.position, up.type != PointerType.Mouse)
        }
    }
}

private const val KEY_TURN = 5.0
private const val KEY_MOVE = 0.05
private const val KEY_ZOOM = 1.25

private fun onOrbitKey(state: Plot3DState, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    fun arrow(x: Int, y: Int) {
        val v = state.view
        state.view = if (e.isShiftPressed) v.copy(panX = v.panX + x * KEY_MOVE, panY = v.panY + y * KEY_MOVE) else v.orbited(-x * KEY_TURN, y * KEY_TURN)
    }
    when (e.key) {
        Key.DirectionLeft -> arrow(-1, 0)
        Key.DirectionRight -> arrow(1, 0)
        Key.DirectionUp -> arrow(0, -1)
        Key.DirectionDown -> arrow(0, 1)
        Key.Plus, Key.Equals, Key.NumPadAdd -> state.view = state.view.zoomedAt(KEY_ZOOM)
        Key.Minus, Key.NumPadSubtract -> state.view = state.view.zoomedAt(1 / KEY_ZOOM)
        Key.Zero, Key.Escape -> state.reset()
        else -> return false
    }
    return true
}
