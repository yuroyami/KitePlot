/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.coord

import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * A coordinate system: it maps two scale positions, `u` for x and `v` for y, each from 0 to 1, to a point in a
 * panel, and back.
 *
 * Implement it to add a coordinate system. A system that is not linear returns false from [isLinear], and lines
 * are then split until they stay within a tolerance of the true curve.
 */
@SubclassOptInRequired(KitePlotExtensionApi::class)
public interface Coordinates {
    public companion object {
        /** A quarter of a scene unit: the error of a curve is then not visible. */
        public const val DEFAULT_TOLERANCE: Float = 0.25f
    }

    /** True when a straight line in data stays straight on screen. */
    public val isLinear: Boolean

    /** Writes the point of ([u], [v]) in [panel] into [out] at [offset]: x, then y. */
    public fun forward(u: Double, v: Double, panel: SceneRect, out: FloatArray, offset: Int)

    /** The positions `u` and `v` of the screen point ([x], [y]), or null when the point maps to none. */
    public fun inverse(x: Float, y: Float, panel: SceneRect): DoubleArray?

    /**
     * Calls [emit] with the points of the line from (u0, v0) to (u1, v1), the end point included and the start
     * point left out. A linear system emits only the end point. Others split the line until each piece stays
     * within [tolerance] scene units of the true curve. [DEFAULT_TOLERANCE] is a good value.
     */
    public fun line(u0: Double, v0: Double, u1: Double, v1: Double, panel: SceneRect, tolerance: Float, emit: (Float, Float) -> Unit) {
        val buf = FloatArray(6)
        forward(u1, v1, panel, buf, 0)
        if (isLinear) {
            emit(buf[0], buf[1])
            return
        }
        forward(u0, v0, panel, buf, 2)
        split(u0, v0, buf[2], buf[3], u1, v1, buf[0], buf[1], panel, tolerance, 14, emit)
    }

    private fun split(
        u0: Double, v0: Double, x0: Float, y0: Float, u1: Double, v1: Double, x1: Float, y1: Float,
        panel: SceneRect, tolerance: Float, depth: Int, emit: (Float, Float) -> Unit,
    ) {
        val um = (u0 + u1) / 2
        val vm = (v0 + v1) / 2
        val m = FloatArray(2)
        forward(um, vm, panel, m, 0)
        // The distance of the true midpoint from the chord.
        val dx = x1 - x0
        val dy = y1 - y0
        val len = hypot(dx, dy)
        val dist = if (len < 1e-6f) hypot(m[0] - x0, m[1] - y0) else kotlin.math.abs((m[0] - x0) * dy - (m[1] - y0) * dx) / len
        if (depth == 0 || dist <= tolerance) {
            emit(x1, y1)
            return
        }
        split(u0, v0, x0, y0, um, vm, m[0], m[1], panel, tolerance, depth - 1, emit)
        split(um, vm, m[0], m[1], u1, v1, x1, y1, panel, tolerance, depth - 1, emit)
    }
}

/** Cartesian coordinates: u runs to the right and v up. [flip] swaps them, for horizontal bars. */
public class Cartesian(public val flip: Boolean = false) : Coordinates {
    override val isLinear: Boolean get() = true

    override fun forward(u: Double, v: Double, panel: SceneRect, out: FloatArray, offset: Int) {
        val a = if (flip) v else u
        val b = if (flip) u else v
        out[offset] = (panel.left + a * panel.width).toFloat()
        out[offset + 1] = (panel.bottom - b * panel.height).toFloat()
    }

    override fun inverse(x: Float, y: Float, panel: SceneRect): DoubleArray {
        val a = (x - panel.left).toDouble() / panel.width
        val b = (panel.bottom - y).toDouble() / panel.height
        return if (flip) doubleArrayOf(b, a) else doubleArrayOf(a, b)
    }

    override fun equals(other: Any?): Boolean = other is Cartesian && other.flip == flip
    override fun hashCode(): Int = flip.hashCode()
}

/**
 * Polar coordinates in the largest circle that fits the panel. The angle comes from u and the radius from v,
 * or the other way round when [thetaFromV] is true, as in a pie.
 *
 * [startDegrees] is clockwise from 12 o'clock. [innerRadius] is the empty center as a share of the radius.
 */
public class Polar(
    public val startDegrees: Double = 0.0,
    public val clockwise: Boolean = true,
    public val innerRadius: Double = 0.0,
    public val thetaFromV: Boolean = false,
) : Coordinates {
    override val isLinear: Boolean get() = false

    /** The center and the outer radius in [panel]. */
    public fun radius(panel: SceneRect): Float = min(panel.width, panel.height) / 2f
    public fun centerX(panel: SceneRect): Float = (panel.left + panel.right) / 2f
    public fun centerY(panel: SceneRect): Float = (panel.top + panel.bottom) / 2f

    /** The screen angle in radians of the angle position [t], from 0 to 1. Zero radians points right. */
    public fun angle(t: Double): Double {
        val deg = startDegrees + (if (clockwise) 1 else -1) * t * 360.0
        return (deg - 90.0) * PI / 180.0
    }

    override fun forward(u: Double, v: Double, panel: SceneRect, out: FloatArray, offset: Int) {
        val t = if (thetaFromV) v else u
        val r = if (thetaFromV) u else v
        val outer = radius(panel)
        val rr = outer * (innerRadius + (1 - innerRadius) * r)
        val a = angle(t)
        out[offset] = (centerX(panel) + rr * cos(a)).toFloat()
        out[offset + 1] = (centerY(panel) + rr * sin(a)).toFloat()
    }

    override fun inverse(x: Float, y: Float, panel: SceneRect): DoubleArray? {
        val outer = radius(panel)
        if (outer <= 0f) return null
        val dx = (x - centerX(panel)).toDouble()
        val dy = (y - centerY(panel)).toDouble()
        val r = (hypot(dx, dy) / outer - innerRadius) / (1 - innerRadius)
        var deg = atan2(dy, dx) * 180.0 / PI + 90.0 - startDegrees
        if (!clockwise) deg = -deg
        val t = ((deg % 360.0) + 360.0) % 360.0 / 360.0
        return if (thetaFromV) doubleArrayOf(r, t) else doubleArrayOf(t, r)
    }

    override fun equals(other: Any?): Boolean = other is Polar && other.startDegrees == startDegrees &&
        other.clockwise == clockwise && other.innerRadius == innerRadius && other.thetaFromV == thetaFromV

    override fun hashCode(): Int = startDegrees.hashCode() * 31 + innerRadius.hashCode()
}
