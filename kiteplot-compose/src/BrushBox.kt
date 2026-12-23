/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.abs

/** The box of a finished [BrushMode.Select], with what the plot showed then. It goes away when any of that changes. */
internal class KeptBox(val box: Rect, val panel: SceneRect, val x: ViewRange?, val y: ViewRange?, val selection: Set<MarkKey>)

/** The sides of a box that a drag moves. All four move the whole box. */
internal data class Grip(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
    val isWhole: Boolean get() = left && top && right && bottom

    companion object {
        val Whole = Grip(left = true, top = true, right = true, bottom = true)
    }
}

/** What a press at [at] takes hold of: a side or a corner within [reach], or the whole box from inside. Null is outside. */
internal fun Rect.gripAt(at: Offset, reach: Float): Grip? {
    if (!inflate(reach).contains(at)) return null
    // On a box that is smaller than the reach, the nearer side wins.
    val left = abs(at.x - left) <= reach && abs(at.x - left) <= abs(at.x - right)
    val right = !left && abs(at.x - right) <= reach
    val top = abs(at.y - top) <= reach && abs(at.y - top) <= abs(at.y - bottom)
    val bottom = !top && abs(at.y - bottom) <= reach
    return if (left || right || top || bottom) Grip(left, top, right, bottom) else Grip.Whole
}

/** This box after a drag of [grip] by [by]. It stays inside of [area], and a side can pass the one across from it. */
internal fun Rect.dragged(grip: Grip, by: Offset, area: Rect): Rect {
    if (grip.isWhole) {
        val dx = by.x.coerceIn(minOf(0f, area.left - left), maxOf(0f, area.right - right))
        val dy = by.y.coerceIn(minOf(0f, area.top - top), maxOf(0f, area.bottom - bottom))
        return translate(dx, dy)
    }
    val x0 = if (grip.left) (left + by.x).coerceIn(area.left, area.right) else left
    val x1 = if (grip.right) (right + by.x).coerceIn(area.left, area.right) else right
    val y0 = if (grip.top) (top + by.y).coerceIn(area.top, area.bottom) else top
    val y1 = if (grip.bottom) (bottom + by.y).coerceIn(area.top, area.bottom) else bottom
    return Rect(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1))
}

/** The middles of the eight handles: the corners and the middles of the sides. */
internal fun Rect.handles(): List<Offset> =
    listOf(topLeft, topCenter, topRight, centerLeft, centerRight, bottomLeft, bottomCenter, bottomRight)
