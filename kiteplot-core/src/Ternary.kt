/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.scene.TextAnchor
import kotlin.math.sqrt

private val HEIGHT = sqrt(3.0) / 2

/**
 * A ternary plot: a triangle that shows how three parts share a whole, such as sand, silt and clay. [a] names the top corner,
 * [b] the left one and [c] the right one. Every mark in [block] takes three values, and only their shares count.
 *
 * ```kotlin
 * plot {
 *     ternary("Sand", "Silt", "Clay") {
 *         point(soils, a = { it.sand }, b = { it.silt }, c = { it.clay })
 *     }
 * }
 * ```
 */
public fun CartesianScope.ternary(a: String, b: String, c: String, block: TernaryScope.() -> Unit) {
    equalAspect()
    xAxis { hide(); limits(-0.14, 1.14) }
    yAxis { hide(); limits(-0.14, HEIGHT + 0.09) }
    val scope = TernaryScope(this, listOf(a, b, c))
    drawBehindPanel {
        fun side(a0: Double, b0: Double, c0: Double, a1: Double, b1: Double, c1: Double, isEdge: Boolean) {
            val p = scope.place(a0, b0, c0)!!.let { at(it.first, it.second) } ?: return
            val q = scope.place(a1, b1, c1)!!.let { at(it.first, it.second) } ?: return
            line(p.x, p.y, q.x, q.y, if (isEdge) theme.axisLine.color else theme.gridMajor.color, 1f)
        }
        for (k in 1..4) {
            val t = k / 5.0
            side(t, 1 - t, 0.0, t, 0.0, 1 - t, false)
            side(1 - t, t, 0.0, 0.0, t, 1 - t, false)
            side(1 - t, 0.0, t, 0.0, 1 - t, t, false)
        }
        side(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, true)
        side(0.0, 1.0, 0.0, 0.0, 0.0, 1.0, true)
        side(0.0, 0.0, 1.0, 1.0, 0.0, 0.0, true)
        val tick = theme.typography.tickLabel
        for (k in 1..4) {
            val t = k / 5.0
            val label = "${k * 20}%"
            // Each corner has its numbers on the side where its share grows towards it.
            scope.place(t, 0.0, 1 - t)!!.let { at(it.first, it.second) }?.let { text(label, it.x + 5f, it.y, tick, TextAnchor.MiddleStart) }
            scope.place(1 - t, t, 0.0)!!.let { at(it.first, it.second) }?.let { text(label, it.x - 5f, it.y, tick, TextAnchor.MiddleEnd) }
            scope.place(0.0, 1 - t, t)!!.let { at(it.first, it.second) }?.let { text(label, it.x, it.y + 4f, tick, TextAnchor.TopCenter) }
        }
        val name = theme.typography.axisTitle
        at(0.5, HEIGHT)?.let { text(a, it.x, it.y - 6f, name, TextAnchor(TextAnchor.Horizontal.Center, TextAnchor.Vertical.Bottom)) }
        at(0.0, 0.0)?.let { text(b, it.x, it.y + 18f, name, TextAnchor.TopCenter) }
        at(1.0, 0.0)?.let { text(c, it.x, it.y + 18f, name, TextAnchor.TopCenter) }
    }
    scope.block()
}

/** The scope of [ternary]. */
@KitePlotDsl
public class TernaryScope internal constructor(private val plot: CartesianScope, private val names: List<String>) {
    /** The place of three parts in the plane, or null when they do not make a whole. */
    internal fun place(a: Double, b: Double, c: Double): Pair<Double, Double>? {
        val sum = a + b + c
        if (!(a >= 0 && b >= 0 && c >= 0 && sum > 0) || !sum.isFinite()) return null
        return (c + a / 2) / sum to a / sum * HEIGHT
    }

    /** The shares of the three parts at a place in the plane. Outside of the triangle, one of them is below 0. */
    internal fun shares(x: Double, y: Double): Triple<Double, Double, Double> {
        val a = y / HEIGHT
        val c = x - a / 2
        return Triple(a, 1 - a - c, c)
    }

    private fun text(a: Double, b: Double, c: Double): String {
        if (place(a, b, c) == null) return "missing"
        val sum = a + b + c
        val number = NumberFormat.significant(3)
        return listOf(a, b, c).zip(names).joinToString(", ") { (v, n) -> "$n ${number.format(v / sum * 100)}%" }
    }

    /** A point for each row. A row with a missing or negative part gets no point. */
    public fun <T> point(data: List<T>, a: (T) -> Double, b: (T) -> Double, c: (T) -> Double, style: PointScope<T>.() -> Unit = {}) {
        plot.point(data, x = { place(a(it), b(it), c(it))?.first ?: Double.NaN }, y = { place(a(it), b(it), c(it))?.second ?: Double.NaN }) {
            describe { row -> this@TernaryScope.text(a(row), b(row), c(row)) }
            style()
        }
    }

    /** A line through the rows, in their order. */
    public fun <T> line(data: List<T>, a: (T) -> Double, b: (T) -> Double, c: (T) -> Double, style: CurveScope<T>.() -> Unit = {}) {
        plot.inOrder(data, { place(a(it), b(it), c(it))?.first ?: Double.NaN }, { place(a(it), b(it), c(it))?.second ?: Double.NaN }, style)
    }

    /**
     * Contour lines of a function of the three shares, which add up to 1. With [filled], the bands between the levels are filled.
     * The function is read on [gridSize] cells per side.
     */
    public fun contour(levels: DoubleArray? = null, count: Int = 8, filled: Boolean = false, gridSize: Int = 200, f: (a: Double, b: Double, c: Double) -> Double) {
        require(gridSize >= 8) { "gridSize must be 8 or more, got $gridSize" }
        val values = FloatArray(gridSize * gridSize) { i ->
            val (a, b, c) = shares((i % gridSize + 0.5) / gridSize, (i / gridSize + 0.5) / gridSize * HEIGHT)
            if (a < 0 || b < 0 || c < 0) Float.NaN else f(a, b, c).toFloat()
        }
        plot.contour(ValueGrid(gridSize, gridSize, values), 0.0..1.0, 0.0..HEIGHT, levels, count, filled)
    }
}

/** A line through the rows in their own order, not in x order. */
internal fun <T> CartesianScope.inOrder(data: List<T>, x: (T) -> Double, y: (T) -> Double, style: CurveScope<T>.() -> Unit = {}) {
    addLayer(MarkKind.Line, data, null, rowChannel(x, ScaleKind.Continuous), rowChannel(y, ScaleKind.Continuous), CurveScope<T>().apply(style), StatSpec.InOrder)
}
