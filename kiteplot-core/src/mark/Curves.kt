/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scene.ScenePath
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
        Curve.Monotone -> {
            val m = monotoneTangents(us, vs)
            for (k in 1 until us.size) {
                val h = us[k] - us[k - 1]
                var pu = us[k - 1]
                var pv = vs[k - 1]
                for (step in 1..MONOTONE_STEPS) {
                    val s = step.toDouble() / MONOTONE_STEPS
                    val nu = us[k - 1] + h * s
                    val nv = (2 * s * s * s - 3 * s * s + 1) * vs[k - 1] + (s * s * s - 2 * s * s + s) * h * m[k - 1] +
                        (3 * s * s - 2 * s * s * s) * vs[k] + (s * s * s - s * s) * h * m[k]
                    to(pu, pv, nu, nv)
                    pu = nu
                    pv = nv
                }
            }
        }
    }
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

private const val MONOTONE_STEPS = 8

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
