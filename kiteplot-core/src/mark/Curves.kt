/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scene.ScenePath
import kotlin.math.hypot
import kotlin.math.sqrt

/** Writes the scene points of the curve through ([us], [vs]) into [out], in the style of [curve]. */
internal fun MarkFrame.curve(us: DoubleArray, vs: DoubleArray, curve: Curve, out: FloatList) {
    at(us[0], vs[0])
    out.add(buf[0], buf[1])
    val emit: (Float, Float) -> Unit = { x, y -> out.add(x, y) }
    val chords = isRadar
    fun to(u0: Double, v0: Double, u1: Double, v1: Double) {
        if (chords) { at(u1, v1); out.add(buf[0], buf[1]) } else lay.coords.line(u0, v0, u1, v1, panel, Coordinates.DEFAULT_TOLERANCE, emit)
    }
    when (curve) {
        Curve.Linear -> for (k in 1 until us.size) to(us[k - 1], vs[k - 1], us[k], vs[k])
        Curve.StepAfter -> for (k in 1 until us.size) { to(us[k - 1], vs[k - 1], us[k], vs[k - 1]); to(us[k], vs[k - 1], us[k], vs[k]) }
        Curve.StepBefore -> for (k in 1 until us.size) { to(us[k - 1], vs[k - 1], us[k - 1], vs[k]); to(us[k - 1], vs[k], us[k], vs[k]) }
        Curve.StepMiddle -> for (k in 1 until us.size) {
            val m = (us[k - 1] + us[k]) / 2
            to(us[k - 1], vs[k - 1], m, vs[k - 1]); to(m, vs[k - 1], m, vs[k]); to(m, vs[k], us[k], vs[k])
        }
        Curve.Monotone, Curve.CatmullRom, Curve.Natural -> {
            val w = panel.width.toDouble()
            val h = panel.height.toDouble()
            val t = if (curve == Curve.Monotone) us else knots(us, vs, w, h, curve)
            val mu = when (curve) {
                Curve.Monotone -> DoubleArray(us.size) { 1.0 }
                Curve.CatmullRom -> catmullRomTangents(t, us)
                else -> naturalTangents(t, us)
            }
            val mv = when (curve) {
                Curve.Monotone -> monotoneTangents(us, vs)
                Curve.CatmullRom -> catmullRomTangents(t, vs)
                else -> naturalTangents(t, vs)
            }
            for (k in 1 until us.size) {
                val steps = (hypot((us[k] - us[k - 1]) * w, (vs[k] - vs[k - 1]) * h) / PIXELS_PER_STEP).let { if (it.isFinite()) it.toInt().coerceIn(8, 48) else 8 }
                var pu = us[k - 1]
                var pv = vs[k - 1]
                for (step in 1..steps) {
                    val s = step.toDouble() / steps
                    val nu = if (step == steps) us[k] else hermite(t, us, mu, k, s)
                    val nv = if (step == steps) vs[k] else hermite(t, vs, mv, k, s)
                    to(pu, pv, nu, nv)
                    pu = nu
                    pv = nv
                }
            }
        }
    }
}

// The value at the part s of the piece from point k - 1 to point k, for the values p with the slopes m over t.
private fun hermite(t: DoubleArray, p: DoubleArray, m: DoubleArray, k: Int, s: Double): Double {
    val h = t[k] - t[k - 1]
    val s2 = s * s
    val s3 = s2 * s
    return (2 * s3 - 3 * s2 + 1) * p[k - 1] + (s3 - 2 * s2 + s) * h * m[k - 1] + (3 * s2 - 2 * s3) * p[k] + (s3 - s2) * h * m[k]
}

/**
 * The parameter of a spline at each point. A natural spline over rising x values is a function of x. Every other spline
 * runs along the distance on the screen, and Catmull-Rom takes its square root, so it makes no loops.
 */
internal fun knots(us: DoubleArray, vs: DoubleArray, width: Double, height: Double, curve: Curve): DoubleArray {
    if (curve == Curve.Natural && (1 until us.size).all { us[it] > us[it - 1] }) return us
    val t = DoubleArray(us.size)
    for (k in 1 until us.size) {
        val d = hypot((us[k] - us[k - 1]) * width, (vs[k] - vs[k - 1]) * height)
        t[k] = t[k - 1] + maxOf(1e-6, if (curve == Curve.CatmullRom) sqrt(d) else d)
    }
    return t
}

/** The slopes of a Catmull-Rom spline through [p] at the knots [t]. The curvature is zero at both ends. */
internal fun catmullRomTangents(t: DoubleArray, p: DoubleArray): DoubleArray {
    val n = p.size
    val m = DoubleArray(n)
    if (n < 2) return m
    fun slope(k: Int) = (p[k + 1] - p[k]) / (t[k + 1] - t[k])
    for (k in 1 until n - 1) {
        val before = t[k] - t[k - 1]
        val after = t[k + 1] - t[k]
        m[k] = (slope(k - 1) * after + slope(k) * before) / (before + after)
    }
    if (n == 2) { m[0] = slope(0); m[1] = slope(0); return m }
    m[0] = (3 * slope(0) - m[1]) / 2
    m[n - 1] = (3 * slope(n - 2) - m[n - 2]) / 2
    return m
}

/** The slopes of the natural cubic spline through [p] at the knots [t]: the curvature is continuous, and zero at both ends. */
internal fun naturalTangents(t: DoubleArray, p: DoubleArray): DoubleArray {
    val n = p.size
    val m = DoubleArray(n)
    if (n < 2) return m
    // One equation per point, solved from the first to the last and back (the Thomas algorithm).
    val c = DoubleArray(n)
    for (k in 0 until n) {
        val before = if (k > 0) 1 / (t[k] - t[k - 1]) else 0.0
        val after = if (k < n - 1) 1 / (t[k + 1] - t[k]) else 0.0
        var right = 0.0
        if (k > 0) right += 3 * (p[k] - p[k - 1]) * before * before
        if (k < n - 1) right += 3 * (p[k + 1] - p[k]) * after * after
        val pivot = 2 * (before + after) - if (k > 0) before * c[k - 1] else 0.0
        c[k] = after / pivot
        m[k] = (right - if (k > 0) before * m[k - 1] else 0.0) / pivot
    }
    for (k in n - 2 downTo 0) m[k] -= c[k] * m[k + 1]
    return m
}

/** The closed shape between two curves over the rows of [run]. Both edges follow the same [curve]. */
internal fun MarkFrame.ribbon(run: IntArray, curve: Curve, lower: (Int) -> Double, upper: FloatList): ScenePath {
    val under = FloatList(run.size * 2)
    this.curve(DoubleArray(run.size) { u(run[it]) }, DoubleArray(run.size) { lower(run[it]) }, curve, under)
    val b = ScenePath.Builder()
    b.moveTo(upper[0], upper[1])
    for (k in 2 until upper.size step 2) b.lineTo(upper[k], upper[k + 1])
    for (k in under.size - 2 downTo 0 step 2) b.lineTo(under[k], under[k + 1])
    return b.close().build()
}

/** Categories around a circle make a radar chart: lines are straight chords between the spokes. */
internal val MarkFrame.isRadar: Boolean
    get() {
        val polar = lay.coords as? Polar ?: return false
        return (if (polar.thetaFromV) plot.y else plot.x) is PositionScale.Category
    }

/** The length of one straight piece of a smooth curve. */
private const val PIXELS_PER_STEP = 5.0

/** Fritsch and Carlson tangents: the curve through the points never overshoots them. */
internal fun monotoneTangents(x: DoubleArray, y: DoubleArray): DoubleArray {
    val n = x.size
    val m = DoubleArray(n)
    if (n < 2) return m
    val d = DoubleArray(n - 1) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]).let { h -> if (h == 0.0) 1e-12 else h } }
    m[0] = d[0]
    m[n - 1] = d[n - 2]
    for (k in 1 until n - 1) m[k] = if (d[k - 1] * d[k] <= 0) 0.0 else (d[k - 1] + d[k]) / 2
    for (k in 0 until n - 1) {
        if (d[k] == 0.0) { m[k] = 0.0; m[k + 1] = 0.0; continue }
        val a = m[k] / d[k]
        val b = m[k + 1] / d[k]
        val s = a * a + b * b
        if (s > 9) {
            val t = 3 / sqrt(s)
            m[k] = t * a * d[k]
            m[k + 1] = t * b * d[k]
        }
    }
    return m
}
