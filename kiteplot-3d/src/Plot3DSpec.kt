/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.KitePlotDsl
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.theme.Theme

/** A 3D plot: its marks, its axes and the shape of its axis box. Make one with [plot3D]. It never changes. */
public class Plot3DSpec internal constructor(
    internal val title: String?,
    internal val theme: Theme?,
    internal val axes: List<Axis3D>,
    internal val size: DoubleArray,
    internal val layers: List<Layer3D>,
) {
    /** The title, the marks and the range of each axis in words, for screen readers. */
    public val summary: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val parts = ArrayList<String>()
        title?.let { parts += it }
        val marks = layers.groupingBy { if (it is Layer3D.Triangles) "surface" else if (it is Layer3D.Points) "point layer" else "line" }.eachCount()
        parts += if (marks.isEmpty()) "Empty 3D plot" else "3D plot with " + marks.entries.joinToString { (name, n) -> if (n == 1) "1 $name" else "$n ${name}s" }
        axes.forEachIndexed { axis, a ->
            var low = Double.POSITIVE_INFINITY
            var high = Double.NEGATIVE_INFINITY
            for (layer in layers) for (i in axis until layer.points.size step 3) {
                val v = layer.points[i]
                if (v.isFinite()) { low = minOf(low, v); high = maxOf(high, v) }
            }
            val format = a.format ?: NumberFormat.significant(3)
            if (low <= high) parts += "${a.title ?: "xyz"[axis]} from ${format.format(low)} to ${format.format(high)}"
        }
        parts.joinToString(". ")
    }

    override fun toString(): String = "Plot3DSpec(${title ?: "untitled"}, ${layers.size} layers)"
}

/**
 * Builds a 3D plot. x and y span the floor and z points up.
 *
 * ```kotlin
 * val spec = plot3D {
 *     zAxis { title = "Height" }
 *     surface(ValueGrid.of(50, 50) { c, r -> sin(c / 8.0) * cos(r / 8.0) })
 * }
 * ```
 */
public fun plot3D(block: Plot3DScope.() -> Unit): Plot3DSpec = Plot3DScope().apply(block).build()

internal class Axis3D(val title: String?, val format: NumberFormat?)

/** The data of one mark. [points] holds x, y, z for each vertex. */
internal sealed class Layer3D(val points: DoubleArray) {
    /** [indices] names three vertices for each triangle. A null [color] takes the color of the z value from [colormap]. */
    class Triangles(points: DoubleArray, val indices: IntArray, val color: PlotColor?, val colormap: Colormap?, val lit: Boolean) : Layer3D(points)
    class Points(points: DoubleArray, val color: PlotColor?, val size: Float?) : Layer3D(points)
    class Line(points: DoubleArray, val color: PlotColor?, val width: Float?) : Layer3D(points)
}

/** The content of a 3D plot. */
@KitePlotDsl
public class Plot3DScope internal constructor() {
    public var title: String? = null

    /** The theme, or null for the one that the host gives. */
    public var theme: Theme? = null

    private val axes = List(3) { Axis3DScope() }
    private val layers = ArrayList<Layer3D>()
    private var size = doubleArrayOf(1.0, 1.0, 0.7)

    public fun xAxis(block: Axis3DScope.() -> Unit) { axes[0].block() }
    public fun yAxis(block: Axis3DScope.() -> Unit) { axes[1].block() }
    public fun zAxis(block: Axis3DScope.() -> Unit) { axes[2].block() }

    /** The edge lengths of the axis box, compared with each other. The default is 1, 1 and 0.7. */
    public fun boxSize(x: Double, y: Double, z: Double) {
        require(listOf(x, y, z).all { it > 0 && it.isFinite() }) { "the box needs positive, finite edges, got $x, $y, $z" }
        size = doubleArrayOf(x, y, z)
    }

    /**
     * A surface with the height [grid] at each node. The columns of the grid spread evenly over [x] and its rows over [y].
     * A value that is not finite leaves a hole.
     */
    public fun surface(
        grid: ValueGrid,
        x: ClosedFloatingPointRange<Double> = 0.0..(grid.columns - 1).toDouble(),
        y: ClosedFloatingPointRange<Double> = 0.0..(grid.rows - 1).toDouble(),
        block: MeshScope.() -> Unit = {},
    ) {
        val w = grid.columns
        val h = grid.rows
        require(w >= 2 && h >= 2) { "a surface needs at least two columns and two rows, got $w × $h" }
        val points = DoubleArray(w * h * 3)
        for (r in 0 until h) for (c in 0 until w) {
            val at = (r * w + c) * 3
            points[at] = x.start + (x.endInclusive - x.start) * c / (w - 1)
            points[at + 1] = y.start + (y.endInclusive - y.start) * r / (h - 1)
            points[at + 2] = grid[c, r].toDouble()
        }
        val indices = IntArray((w - 1) * (h - 1) * 6)
        var k = 0
        for (r in 0 until h - 1) for (c in 0 until w - 1) {
            val a = r * w + c
            for (v in intArrayOf(a, a + 1, a + w + 1, a, a + w + 1, a + w)) indices[k++] = v
        }
        add(points, indices, block)
    }

    /** Triangles between free points. [vertices] holds x, y, z for each point, and [indices] three points for each triangle. */
    public fun mesh(vertices: DoubleArray, indices: IntArray, block: MeshScope.() -> Unit = {}) {
        require(vertices.size % 3 == 0) { "vertices must hold x, y and z for each point, got ${vertices.size} numbers" }
        require(indices.size % 3 == 0) { "indices must name three points for each triangle, got ${indices.size}" }
        require(indices.all { it in 0 until vertices.size / 3 }) { "an index names no vertex" }
        add(vertices.copyOf(), indices.copyOf(), block)
    }

    /** One point for each row. A row with a missing value draws nothing. */
    public fun <T> point(rows: List<T>, x: (T) -> Number?, y: (T) -> Number?, z: (T) -> Number?, block: Point3DScope.() -> Unit = {}) {
        val s = Point3DScope().apply(block)
        layers += Layer3D.Points(read(rows, x, y, z), s.color, s.size)
    }

    /** One line through the rows in their order. A row with a missing value breaks it. */
    public fun <T> line(rows: List<T>, x: (T) -> Number?, y: (T) -> Number?, z: (T) -> Number?, block: Line3DScope.() -> Unit = {}) {
        val s = Line3DScope().apply(block)
        layers += Layer3D.Line(read(rows, x, y, z), s.color, s.width)
    }

    private fun add(points: DoubleArray, indices: IntArray, block: MeshScope.() -> Unit) {
        val s = MeshScope().apply(block)
        layers += Layer3D.Triangles(points, indices, s.color, s.colormap, s.lighting)
    }

    private fun <T> read(rows: List<T>, x: (T) -> Number?, y: (T) -> Number?, z: (T) -> Number?): DoubleArray {
        val out = DoubleArray(rows.size * 3)
        for ((i, row) in rows.withIndex()) {
            out[i * 3] = x(row)?.toDouble() ?: Double.NaN
            out[i * 3 + 1] = y(row)?.toDouble() ?: Double.NaN
            out[i * 3 + 2] = z(row)?.toDouble() ?: Double.NaN
        }
        return out
    }

    internal fun build() = Plot3DSpec(title, theme, axes.map { Axis3D(it.title, it.format) }, size, layers.toList())
}

/** The settings of one axis of a 3D plot. */
@KitePlotDsl
public class Axis3DScope internal constructor() {
    public var title: String? = null

    /** How the tick labels are written, or null for the shortest text that keeps them apart. */
    public var format: NumberFormat? = null
}

/** The look of a surface or a mesh. */
@KitePlotDsl
public class MeshScope internal constructor() {
    /** One color for the whole mesh, or null to color it by its z value. */
    public var color: PlotColor? = null

    /** The colors of the z values, or null for the colormap of the theme. */
    public var colormap: Colormap? = null

    /** True to shade the mesh with a light at the viewer. */
    public var lighting: Boolean = true
}

/** The look of 3D points. */
@KitePlotDsl
public class Point3DScope internal constructor() {
    /** The color, or null for the next one of the palette. */
    public var color: PlotColor? = null

    /** The diameter, or null for the point size of the theme. */
    public var size: Float? = null
}

/** The look of a 3D line. */
@KitePlotDsl
public class Line3DScope internal constructor() {
    /** The color, or null for the next one of the palette. */
    public var color: PlotColor? = null

    /** The width, or null for the line width of the theme. */
    public var width: Float? = null
}
