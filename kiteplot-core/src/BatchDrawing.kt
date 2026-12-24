/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.mark.MarkCanvas
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.LineJoin
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.theme.Theme

/**
 * Draws all rows of a layer at once, for a mark with very many rows. The block of [CustomMarkScope.drawAll] reads the place, the
 * color and the size of each row by its number, and adds shapes to a few batches:
 *
 * ```kotlin
 * val spikes = markOf<Sample>("spikes") {
 *     drawAll {
 *         val lines = lines()
 *         for (i in 0 until size) if (isShown(i)) lines.segment(x(i), y(i), x(i), panel.bottom)
 *     }
 * }
 * ```
 *
 * The batches keep their memory from frame to frame, so a frame of a million rows allocates almost nothing. Use them only inside of the block.
 */
@KitePlotDsl
public class BatchDrawScope internal constructor(private val frame: MarkFrame, private val canvas: MarkCanvas) {
    /** The number of rows. */
    public val size: Int get() = frame.layer.n

    /** The plot area, in scene units. */
    public val panel: SceneRect get() = frame.panel
    public val theme: Theme get() = frame.plot.theme

    /** Output pixels per scene unit. Shapes closer than one pixel can share one shape. */
    public val pixelScale: Float get() = canvas.pixelScale

    private val open = ArrayList<Batch>(2)
    private var at = -1
    private var hasPlace = false

    private fun place(i: Int): Boolean {
        if (at != i) {
            at = i
            hasPlace = frame.place(i) && !frame.isPlaceOutside
            if (hasPlace) frame.at(frame.placeU, frame.placeV)
        }
        return hasPlace
    }

    /** False for a row without a value, outside of the view or in a hidden series. Such a row has no place. */
    public fun isShown(i: Int): Boolean = place(i)

    /** The scene x of row [i], or NaN when it is not shown. */
    public fun x(i: Int): Float = if (place(i)) frame.buf[0] else Float.NaN

    /** The scene y of row [i], or NaN when it is not shown. */
    public fun y(i: Int): Float = if (place(i)) frame.buf[1] else Float.NaN

    /** The color of row [i]: its own, the one of its category, or the one of the layer. */
    public fun color(i: Int): PlotColor = frame.layer.colorOf(i)

    /** The number of the color group of row [i], from 0. */
    public fun group(i: Int): Int = frame.layer.rows.groupOf(i)

    /** The size of row [i] from `size` or `sizeBy`, or the point size of the theme. */
    public fun size(i: Int): Float = frame.layer.sizes?.let { if (it.size == 1) it[0] else it[i] } ?: theme.pointSize

    /** Starts a batch of lines with one [color] and one [width]. */
    public fun lines(color: PlotColor = frame.layer.seriesColor, width: Float = frame.spec.lineWidth ?: theme.lineWidth, dash: FloatArray? = null): LineBatch =
        canvas.batches.lines().also { it.begin(Stroke(color, width, LineCap.Round, LineJoin.Round, dash)); open += it }

    /** Starts a batch of points with one [shape]. */
    public fun points(shape: MarkerShape = MarkerShape.Circle): DotBatch = canvas.batches.dots().also { it.begin(shape); open += it }

    /** Starts a batch of filled rectangles. */
    public fun rects(): BoxBatch = canvas.batches.boxes().also { it.begin(); open += it }

    internal fun finish() {
        for (batch in open) batch.build()?.let { canvas.add(it) }
    }

    /** Shapes of one kind that draw together. */
    public sealed class Batch {
        internal abstract fun build(): SceneItem?
    }

    /** Open lines. */
    public class LineBatch internal constructor() : Batch() {
        private var points = FloatArray(0)
        private var starts = IntArray(0)
        private var count = 0
        private var lines = 0
        private var stroke: Stroke? = null

        internal fun begin(stroke: Stroke) {
            // The same stroke object as in the last frame, so a renderer finds what it made for it.
            if (this.stroke != stroke) this.stroke = stroke
            count = 0
            lines = 0
        }

        /** Starts a new line at ([x], [y]). */
        public fun moveTo(x: Float, y: Float) {
            if (lines == starts.size) starts = starts.copyOf(maxOf(64, lines * 2))
            starts[lines++] = count
            add(x, y)
        }

        /** Goes on to ([x], [y]). Call [moveTo] first. */
        public fun lineTo(x: Float, y: Float) {
            check(lines > 0) { "call moveTo before lineTo" }
            add(x, y)
        }

        /** One line from ([x0], [y0]) to ([x1], [y1]). */
        public fun segment(x0: Float, y0: Float, x1: Float, y1: Float) {
            moveTo(x0, y0)
            add(x1, y1)
        }

        private fun add(x: Float, y: Float) {
            if (count * 2 == points.size) points = points.copyOf(maxOf(128, count * 4))
            points[count * 2] = x
            points[count * 2 + 1] = y
            count++
        }

        override fun build(): SceneItem? = if (lines == 0) null else PolylineBatch(points, starts, stroke!!, count, lines)
    }

    /** Points of one shape, each with its size and its color. */
    public class DotBatch internal constructor() : Batch() {
        private var shape = MarkerShape.Circle
        private var points = FloatArray(0)
        private var sizes = FloatArray(0)
        private var fills = IntArray(0)
        private var count = 0

        internal fun begin(shape: MarkerShape) {
            this.shape = shape
            count = 0
        }

        /** A point with its middle at ([x], [y]). [size] is its diameter. */
        public fun add(x: Float, y: Float, size: Float, color: PlotColor) {
            if (count == fills.size) {
                val n = maxOf(64, count * 2)
                points = points.copyOf(n * 2)
                sizes = sizes.copyOf(n)
                fills = fills.copyOf(n)
            }
            points[count * 2] = x
            points[count * 2 + 1] = y
            sizes[count] = size
            fills[count++] = color.argb
        }

        override fun build(): SceneItem? = if (count == 0) null else PointBatch(shape, points, sizes, fills, count = count)
    }

    /** Filled rectangles, each with its color. */
    public class BoxBatch internal constructor() : Batch() {
        private var rects = FloatArray(0)
        private var fills = IntArray(0)
        private var count = 0

        internal fun begin() {
            count = 0
        }

        public fun add(left: Float, top: Float, right: Float, bottom: Float, color: PlotColor) {
            if (count == fills.size) {
                val n = maxOf(64, count * 2)
                rects = rects.copyOf(n * 4)
                fills = fills.copyOf(n)
            }
            rects[count * 4] = left
            rects[count * 4 + 1] = top
            rects[count * 4 + 2] = right
            rects[count * 4 + 3] = bottom
            fills[count++] = color.argb
        }

        override fun build(): SceneItem? = if (count == 0) null else RectBatch(rects, fills, count = count)
    }
}

/**
 * The batches of [BatchDrawScope], kept between frames. Each one rotates through three, so a scene stays valid while the next two
 * are written.
 */
internal class BatchPool {
    private class Kind<B>(private val make: () -> B) {
        private val kept = ArrayList<List<B>>()
        var used = 0

        fun next(frame: Int): B {
            if (used == kept.size) kept += List(3) { make() }
            return kept[used++][frame % 3]
        }
    }

    private val lines = Kind { BatchDrawScope.LineBatch() }
    private val dots = Kind { BatchDrawScope.DotBatch() }
    private val boxes = Kind { BatchDrawScope.BoxBatch() }
    private var frame = 0

    fun nextFrame() {
        frame++
        lines.used = 0
        dots.used = 0
        boxes.used = 0
    }

    fun lines(): BatchDrawScope.LineBatch = lines.next(frame)
    fun dots(): BatchDrawScope.DotBatch = dots.next(frame)
    fun boxes(): BatchDrawScope.BoxBatch = boxes.next(frame)
}
