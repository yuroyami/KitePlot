/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.KitePlotDsl
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.DomainBuilder
import io.github.yuroyami.kiteplot.theme.Theme

/** A 3D plot: its marks, its axes and the shape of its axis box. Make one with [plot3D]. It never changes. */
public class Plot3DSpec internal constructor(
    internal val title: String?,
    internal val theme: Theme?,
    internal val axes: List<Axis3D>,
    internal val size: DoubleArray,
    internal val layers: List<Layer3D>,
    public val locale: PlotLocale? = null,
) {
    /** The range of each axis. A plot never changes, so all frames of a turn share these values. */
    internal val domains: List<Interval> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        List(3) { axis ->
            val domain = DomainBuilder()
            for (layer in layers) for (i in axis until layer.points.size step 3) domain.add(layer.points[i])
            domain.build().domain
        }
    }

    /** The range of the numbers that color points. */
    internal val valueDomain: Interval by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val domain = DomainBuilder()
        for (layer in layers) if (layer is Layer3D.Points) layer.values?.forEach(domain::add)
        domain.build().domain
    }

    /** The shapes for a [Renderer3D] and the theme that gave them their colors. Two threads can make them twice, which does no harm. */
    internal var shapes: Pair<Theme, Shapes3D>? = null

    /** Where the marks are in the view that a pointer looked at last. */
    internal var hits: HitIndex? = null

    /** The title, the marks and the range of each axis in words, for screen readers. */
    public val summary: String by lazy(LazyThreadSafetyMode.PUBLICATION) { summaryIn(PlotLocale.English) }

    /** The [summary] with the words and numbers of [locale]. A plot with its own locale does not use it. */
    public fun summaryIn(locale: PlotLocale): String {
        val used = this.locale ?: locale
        val parts = ArrayList<String>()
        title?.let { parts += it }
        val surfaces = layers.count { it is Layer3D.Triangles }
        val points = layers.count { it is Layer3D.Points }
        val volumes = layers.count { it is Layer3D.Volume }
        parts += used.words.plot3D(surfaces, lines = layers.size - surfaces - points - volumes, pointLayers = points, volumes = volumes)
        axes.forEachIndexed { axis, a ->
            var low = Double.POSITIVE_INFINITY
            var high = Double.NEGATIVE_INFINITY
            for (layer in layers) for (i in axis until layer.points.size step 3) {
                val v = layer.points[i]
                if (v.isFinite()) { low = minOf(low, v); high = maxOf(high, v) }
            }
            val format = a.format?.inLocale(used.numbers) ?: NumberFormat.significant(3, used.numbers)
            if (low <= high) parts += used.words.range(a.title ?: "xyz"[axis].toString(), format.format(low), format.format(high))
        }
        return parts.joinToString(". ")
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

/** The data of one mark. [points] holds x, y, z for each vertex, and a [name] gives the mark a legend entry. */
internal sealed class Layer3D(val points: DoubleArray, val name: String?) {
    /** [indices] names three vertices for each triangle. A null [color] takes the color of the z value from [colormap]. */
    class Triangles(
        points: DoubleArray, name: String?, val indices: IntArray, val color: PlotColor?, val colormap: Colormap?, val lit: Boolean, val colorbar: Boolean,
    ) : Layer3D(points, name)

    /** [values] or [levels] gives each point the value that its color stands for. */
    class Points(
        points: DoubleArray, name: String?, val color: PlotColor?, val size: Float?, val values: DoubleArray?, val levels: List<String?>?, val colormap: Colormap?,
    ) : Layer3D(points, name)

    /** [points] holds two opposite corners. [values] go from 0 at [low] to 1 at [high]. */
    class Volume(
        points: DoubleArray, name: String?, val cube: ValueCube, val low: Double, val high: Double, val colormap: Colormap?, val colorbar: Boolean, val opacity: (Double) -> Double,
    ) : Layer3D(points, name)

    class Line(points: DoubleArray, name: String?, val color: PlotColor?, val width: Float?) : Layer3D(points, name)
}

/** The content of a 3D plot. */
@KitePlotDsl
public class Plot3DScope internal constructor() {
    public var title: String? = null

    /** The theme, or null for the one that the host gives. */
    public var theme: Theme? = null

    /** How the labels write numbers, or null for the locale that the host gives. */
    public var locale: PlotLocale? = null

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
    public fun <T> point(rows: List<T>, x: (T) -> Number?, y: (T) -> Number?, z: (T) -> Number?, block: Point3DScope<T>.() -> Unit = {}) {
        val s = Point3DScope<T>().apply(block)
        val keys = s.key?.let { rows.map(it) }
        val numbers = keys?.takeIf { k -> k.any { it is Number } && k.all { it == null || it is Number } }
        layers += Layer3D.Points(
            read(rows, x, y, z), s.name, s.color, s.size, numbers?.let { k -> DoubleArray(k.size) { (k[it] as Number?)?.toDouble() ?: Double.NaN } },
            keys?.takeIf { numbers == null }?.map { it?.toString() }, s.colormap,
        )
    }

    /** One line through the rows in their order. A row with a missing value breaks it. */
    public fun <T> line(rows: List<T>, x: (T) -> Number?, y: (T) -> Number?, z: (T) -> Number?, block: Line3DScope.() -> Unit = {}) {
        val s = Line3DScope().apply(block)
        layers += Layer3D.Line(read(rows, x, y, z), s.name, s.color, s.width)
    }

    /**
     * A cloud whose colors come from the values of [cube]. Its columns spread evenly over [x], its rows over [y] and its layers
     * over [z]. A value that is not finite is empty space.
     *
     * An SVG or a PNG of the plot holds all its marks as one image. A tooltip does not read the values of a volume.
     */
    public fun volume(
        cube: ValueCube,
        x: ClosedFloatingPointRange<Double> = 0.0..(cube.columns - 1).toDouble(),
        y: ClosedFloatingPointRange<Double> = 0.0..(cube.rows - 1).toDouble(),
        z: ClosedFloatingPointRange<Double> = 0.0..(cube.layers - 1).toDouble(),
        block: VolumeScope.() -> Unit = {},
    ) {
        val s = VolumeScope().apply(block)
        val found = DomainBuilder()
        if (s.range == null) for (v in cube.values) found.add(v.toDouble())
        val range = s.range ?: found.build().domain.let { it.low..it.high }
        require(range.start < range.endInclusive) { "the range of a volume must not be empty, got $range" }
        val corners = doubleArrayOf(x.start, y.start, z.start, x.endInclusive, y.endInclusive, z.endInclusive)
        require(corners.all { it.isFinite() } && !x.isEmpty() && !y.isEmpty() && !z.isEmpty()) { "a volume needs finite ranges, got $x, $y, $z" }
        layers += Layer3D.Volume(corners, s.name, cube, range.start, range.endInclusive, s.colormap, s.colorbar, s.opacity)
    }

    private fun add(points: DoubleArray, indices: IntArray, block: MeshScope.() -> Unit) {
        val s = MeshScope().apply(block)
        layers += Layer3D.Triangles(points, s.name, indices, s.color, s.colormap, s.lighting, s.colorbar)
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

    internal fun build() = Plot3DSpec(title, theme, axes.map { Axis3D(it.title, it.format) }, size, layers.toList(), locale)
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
    /** The name of the mark in the legend and the tooltip, or null for no legend entry. */
    public var name: String? = null

    /** One color for the whole mesh, or null to color it by its z value. */
    public var color: PlotColor? = null

    /** The colors of the z values, or null for the colormap of the theme. */
    public var colormap: Colormap? = null

    /** True to shade the mesh with a light at the viewer. */
    public var lighting: Boolean = true

    /** True to show the colors of the z values in a colorbar next to the plot. */
    public var colorbar: Boolean = false
}

/** The look of a volume. */
@KitePlotDsl
public class VolumeScope internal constructor() {
    /** The title of the colorbar, or null for none. */
    public var name: String? = null

    /** The colors of the values, or null for the colormap of the theme. */
    public var colormap: Colormap? = null

    /** The values of the first and the last color, or null for the lowest and the highest value. Values outside take the nearest color. */
    public var range: ClosedFloatingPointRange<Double>? = null

    /** True to show the colors of the values in a colorbar next to the plot. */
    public var colorbar: Boolean = false

    internal var opacity: (Double) -> Double = { it * it }

    /**
     * How much of what is behind a volume it covers, from 0 to 1, when all of it has one value. [read] gets the place of that
     * value in the range, from 0 to 1. The default is the square of the place, so low values are clear.
     */
    public fun opacity(read: (place: Double) -> Double) {
        opacity = read
    }
}

/** The look of 3D points. */
@KitePlotDsl
public class Point3DScope<T> internal constructor() {
    /** The name of the mark in the legend and the tooltip, or null for no legend entry. */
    public var name: String? = null

    /** The color, or null for the next one of the palette. */
    public var color: PlotColor? = null

    /** The diameter, or null for the point size of the theme. */
    public var size: Float? = null

    /** The colors of the numbers of [colorBy], or null for the colormap of the theme. */
    public var colormap: Colormap? = null

    internal var key: ((T) -> Any?)? = null

    /**
     * Colors each point by the value that [read] gives. Numbers take their color from [colormap] and get a colorbar. Any
     * other value is a category with its own color and legend entry. A missing value takes [color], or gray.
     */
    public fun colorBy(read: (T) -> Any?) {
        key = read
    }
}

/** The look of a 3D line. */
@KitePlotDsl
public class Line3DScope internal constructor() {
    /** The name of the mark in the legend and the tooltip, or null for no legend entry. */
    public var name: String? = null

    /** The color, or null for the next one of the palette. */
    public var color: PlotColor? = null

    /** The width, or null for the line width of the theme. */
    public var width: Float? = null
}
