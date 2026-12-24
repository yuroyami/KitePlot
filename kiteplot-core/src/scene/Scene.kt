/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scene

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.pipeline.FixedRow
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.RowReader
import io.github.yuroyami.kiteplot.text.TextMetrics

/**
 * The drawing of one plot: a list of [layers] in a [width] by [height] area.
 *
 * Every output draws from the scene: the screen, PNG, SVG, PDF, the accessibility tree and sound. So an export
 * always matches the screen. [dump] writes a stable text form that tests compare.
 */
@ExperimentalKitePlotApi
public class Scene(public val width: Float, public val height: Float, public val layers: List<Layer>) {
    /**
     * A stable text form of the scene, the same on every platform. Each group of items lists at most [maxAnchors]
     * semantic anchors, then their number.
     */
    public fun dump(maxAnchors: Int = Int.MAX_VALUE): String = SceneDump.write(this, maxAnchors)

    /** The semantic anchors of the scene in drawing order, for accessibility and hit tests. */
    public fun anchors(): List<SemanticAnchor> = buildList {
        fun walk(items: List<SceneItem>) {
            for (item in items) when (item) {
                is SemanticAnchor -> add(item)
                is Group -> walk(item.items)
                else -> Unit
            }
        }
        layers.forEach { walk(it.items) }
    }
}

/**
 * One layer of a [Scene].
 *
 * A backend can cache a layer while its [version] stays the same. A [volatile] layer changes often, for example a
 * crosshair, so a backend draws it on its own surface and does not cache it.
 */
@ExperimentalKitePlotApi
public class Layer(
    public val id: String,
    public val items: List<SceneItem>,
    /** The area that shows, in the coordinates of the items. Null shows everything. */
    public val clip: Clip? = null,
    public val transform: Transform = Transform.Identity,
    /** The opacity and the [blend] mode apply to the finished layer, not to each item. */
    public val opacity: Float = 1f,
    public val blend: BlendMode = BlendMode.Normal,
    public val volatile: Boolean = false,
    public val version: Long = 0L,
)

/** One thing to draw. Coordinates are `Float` scene units relative to the layer origin. */
@ExperimentalKitePlotApi
public sealed class SceneItem

/** A vector path with a fill, a stroke, or both. */
@ExperimentalKitePlotApi
public class PathItem(public val path: ScenePath, public val fill: Fill? = null, public val stroke: Stroke? = null) : SceneItem() {
    /** A path filled with one color. */
    public constructor(path: ScenePath, fill: PlotColor, stroke: Stroke? = null) : this(path, Fill.Solid(fill), stroke)
}

/**
 * Many lines with one [stroke]. [points] holds x, y pairs. Line i runs from point `starts[i]` up to the start of
 * the next line, or to the end.
 */
@ExperimentalKitePlotApi
public class PolylineBatch(
    public val points: FloatArray,
    public val starts: IntArray,
    public val stroke: Stroke,
    /** The number of points in use. [points] can be longer, as when a live plot reuses its buffers. */
    public val pointCount: Int = points.size / 2,
    /** The number of lines in use. [starts] can be longer. */
    public val lineCount: Int = starts.size,
) : SceneItem() {
    init {
        require(points.size % 2 == 0) { "points must hold x, y pairs" }
        require(pointCount in 0..points.size / 2) { "pointCount must be between 0 and ${points.size / 2}, got $pointCount" }
        require(lineCount in 0..starts.size) { "lineCount must be between 0 and ${starts.size}, got $lineCount" }
        require(lineCount == 0 || starts[0] == 0) { "the first line must start at point 0" }
    }

    /** The number of points in line [index]. */
    public fun lineLength(index: Int): Int = (if (index + 1 < lineCount) starts[index + 1] else pointCount) - starts[index]
}

/** One line with a color per point, blended along each segment. */
@ExperimentalKitePlotApi
public class GradientPolyline(public val points: FloatArray, public val colors: IntArray, public val width: Float) : SceneItem() {
    init {
        require(points.size == colors.size * 2) { "there must be one color per point" }
    }
}

/**
 * Many point markers. [sizes] and [fills] hold one value for all points or one per point. A size is the marker
 * diameter in scene units. A fill is an ARGB color.
 */
@ExperimentalKitePlotApi
public class PointBatch(
    public val shape: MarkerShape,
    public val points: FloatArray,
    public val sizes: FloatArray,
    public val fills: IntArray,
    public val stroke: Stroke? = null,
    /** The number of points in use. The arrays can be longer, as when a plot reuses its buffers. */
    public val count: Int = points.size / 2,
) : SceneItem() {
    init {
        require(points.size % 2 == 0) { "points must hold x, y pairs" }
        require(count in 0..points.size / 2) { "count must be between 0 and ${points.size / 2}, got $count" }
        require(sizes.size == 1 || sizes.size == points.size / 2) { "sizes must hold 1 or ${points.size / 2} values" }
        require(fills.size == 1 || fills.size == points.size / 2) { "fills must hold 1 or ${points.size / 2} values" }
    }

    public fun sizeAt(index: Int): Float = if (sizes.size == 1) sizes[0] else sizes[index]
    public fun fillAt(index: Int): PlotColor = PlotColor(if (fills.size == 1) fills[0] else fills[index])
}

/**
 * Many rectangles. [rects] holds left, top, right, bottom for each one. [fills] and [radii] hold one value for all
 * or one per rectangle. [radii] is null for square corners. [isCrisp] ends square rectangles at whole pixels, so two that
 * touch show no line between them.
 */
@ExperimentalKitePlotApi
public class RectBatch(
    public val rects: FloatArray,
    public val fills: IntArray,
    public val radii: FloatArray? = null,
    public val stroke: Stroke? = null,
    public val isCrisp: Boolean = false,
    /** The number of rectangles in use. The arrays can be longer, as when a plot reuses its buffers. */
    public val count: Int = rects.size / 4,
) : SceneItem() {
    init {
        require(rects.size % 4 == 0) { "rects must hold 4 values per rectangle" }
        require(count in 0..rects.size / 4) { "count must be between 0 and ${rects.size / 4}, got $count" }
        require(fills.size == 1 || fills.size == rects.size / 4) { "fills must hold 1 or ${rects.size / 4} values" }
        require(radii == null || radii.size == 1 || radii.size == rects.size / 4) { "radii must hold 1 or ${rects.size / 4} values" }
    }

    public fun fillAt(index: Int): PlotColor = PlotColor(if (fills.size == 1) fills[0] else fills[index])
}

/**
 * Triangles with a color per vertex. [vertices] holds x, y pairs. [indices] holds three vertex indices per
 * triangle, or is null when every three vertices form one triangle.
 */
@ExperimentalKitePlotApi
public class TriangleMesh(public val vertices: FloatArray, public val colors: IntArray, public val indices: IntArray? = null) : SceneItem() {
    init {
        require(vertices.size == colors.size * 2) { "there must be one color per vertex" }
        require((indices?.size ?: (vertices.size / 2)) % 3 == 0) { "triangles need vertices in threes" }
    }

    public val triangleCount: Int get() = (indices?.size ?: (vertices.size / 2)) / 3

    /**
     * Calls [run] for each run of neighboring triangles with the same flat color (the mix of the three vertex
     * colors), with their points as x, y pairs. Every triangle turns the same way, so a renderer can fill a run
     * as one path with the nonzero rule and leave no seam on the shared edges.
     */
    public fun forEachFlatRun(run: (color: Int, points: FloatArray) -> Unit) {
        val idx = indices
        var color = 0
        var pts = ArrayList<Float>()
        for (t in 0 until triangleCount) {
            val a = idx?.get(t * 3) ?: (t * 3)
            var b = idx?.get(t * 3 + 1) ?: (t * 3 + 1)
            var c = idx?.get(t * 3 + 2) ?: (t * 3 + 2)
            val flat = mix3(colors[a], colors[b], colors[c])
            if (pts.isNotEmpty() && flat != color) { run(color, pts.toFloatArray()); pts = ArrayList() }
            color = flat
            val cross = (vertices[b * 2] - vertices[a * 2]) * (vertices[c * 2 + 1] - vertices[a * 2 + 1]) -
                (vertices[b * 2 + 1] - vertices[a * 2 + 1]) * (vertices[c * 2] - vertices[a * 2])
            if (cross < 0) { val s = b; b = c; c = s }
            for (v in intArrayOf(a, b, c)) { pts += vertices[v * 2]; pts += vertices[v * 2 + 1] }
        }
        if (pts.isNotEmpty()) run(color, pts.toFloatArray())
    }

    private fun mix3(a: Int, b: Int, c: Int): Int {
        if (a == b && b == c) return a
        fun ch(v: Int, s: Int) = (v ushr s) and 0xFF
        fun avg(s: Int) = (ch(a, s) + ch(b, s) + ch(c, s) + 1) / 3
        return (avg(24) shl 24) or (avg(16) shl 16) or (avg(8) shl 8) or avg(0)
    }
}

/** An image of ARGB [pixels], drawn into [destination]. [smooth] picks bilinear filtering over nearest pixel. */
@ExperimentalKitePlotApi
public class RasterImage(
    public val pixels: IntArray,
    public val pixelWidth: Int,
    public val pixelHeight: Int,
    public val destination: SceneRect,
    public val smooth: Boolean = false,
) : SceneItem() {
    init {
        require(pixels.size == pixelWidth * pixelHeight) { "pixels must hold $pixelWidth × $pixelHeight values" }
    }
}

/**
 * One line of text on its baseline. ([x], [y]) is the point of the baseline that [align] names: its start, its
 * center or its end. The run turns by [rotation] degrees around that point.
 *
 * [metrics] is the size that the layout measured. A backend with other fonts still keeps the text on this
 * baseline, with its start, center or end in place.
 */
@ExperimentalKitePlotApi
public class TextRun(
    public val text: String,
    public val x: Float,
    public val y: Float,
    public val style: TextStyle,
    public val metrics: TextMetrics,
    public val align: TextAnchor.Horizontal = TextAnchor.Horizontal.Start,
    public val rotation: Float = 0f,
) : SceneItem() {
    /** The box around the measured text, turned text included. */
    public fun bounds(): SceneRect {
        val left = when (align) {
            TextAnchor.Horizontal.Start -> 0f
            TextAnchor.Horizontal.Center -> -metrics.width / 2
            TextAnchor.Horizontal.End -> -metrics.width
        }
        return Transform.rotate(rotation).then(Transform.translate(x, y))
            .map(SceneRect(left, -metrics.ascent, left + metrics.width, metrics.descent))
    }
}

/** Items drawn together with their own transform, clip and opacity. */
@ExperimentalKitePlotApi
public class Group(
    public val items: List<SceneItem>,
    public val transform: Transform = Transform.Identity,
    public val clip: Clip? = null,
    public val opacity: Float = 1f,
) : SceneItem()

/**
 * Draws nothing. It marks an area that a reader can reach: a screen reader reads [label], a hit test returns
 * [key]. [role] names the kind of element, for example "point", "bar" or "axis".
 */
@ExperimentalKitePlotApi
public class SemanticAnchor private constructor(
    public val bounds: SceneRect,
    public val role: String,
    private val reader: RowReader,
    /** The row of the mark in its layer, or -1 for an anchor that is not a mark. */
    public val row: Int,
    /** The series that a legend entry stands for, or null for other anchors. */
    public val series: String?,
) : SceneItem() {
    public constructor(bounds: SceneRect, role: String, label: String, key: MarkKey? = null, row: Int = -1, series: String? = null) :
        this(bounds, role, FixedRow(key, label), row, series)

    /** An anchor of a mark. Most frames of a pan have nobody who reads, so [reader] writes the key and the label on demand. */
    internal constructor(bounds: SceneRect, role: String, reader: RowReader, row: Int) : this(bounds, role, reader, row, null)

    /** The key of the mark, or null for an anchor that is not a mark. */
    public val key: MarkKey? get() = reader.keyOf(row)
    public val label: String get() = reader.textOf(row)

    /** The hit of this mark at the middle of its box, or null for an anchor that is not a mark. */
    internal fun hit(): PlotHit? = if (isMark) PlotHit(reader, row, (bounds.left + bounds.right) / 2, (bounds.top + bounds.bottom) / 2, 0f) else null

    /** True when the anchor stands for a mark, that is for one row of the data. */
    public val isMark: Boolean get() = reader !is FixedRow || reader.key != null
}
