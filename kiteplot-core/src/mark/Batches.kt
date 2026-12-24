/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.Stroke

/** A growing array of floats, mostly x, y pairs. */
internal class FloatList(capacity: Int = 32) {
    private var data = FloatArray(capacity)
    var size = 0
        private set

    operator fun get(i: Int): Float = data[i]

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(maxOf(8, size * 2))
        data[size++] = v
    }

    fun add(x: Float, y: Float) {
        add(x)
        add(y)
    }

    /** Makes room for [count] more values. */
    fun reserve(count: Int) {
        if (size + count > data.size) data = data.copyOf(maxOf(size + count, size * 2))
    }

    // A full array needs no copy, because the next value moves the list to a new one.
    fun toArray(): FloatArray = if (size == data.size) data else data.copyOf(size)
}

/** A growing array of ints. */
internal class IntList(capacity: Int = 8) {
    private var data = IntArray(capacity)
    var size = 0
        private set

    fun add(v: Int) {
        if (size == data.size) data = data.copyOf(maxOf(8, size * 2))
        data[size++] = v
    }

    fun toArray(): IntArray = data.copyOf(size)

    /** One value when all are equal, else all of them, as the scene batches take them. */
    fun toCompactArray(): IntArray = if (size > 0 && (1 until size).all { data[it] == data[0] }) intArrayOf(data[0]) else toArray()
}

/** Open lines under construction that share one stroke. */
internal class Lines {
    val points = FloatList(0)
    private val starts = IntList()
    val isEmpty: Boolean get() = starts.size == 0

    /** Starts a new line at the next point. */
    fun start() = starts.add(points.size / 2)

    fun segment(x0: Float, y0: Float, x1: Float, y1: Float) {
        start()
        points.add(x0, y0)
        points.add(x1, y1)
    }

    /** One line through the x, y pairs of [xy]. */
    fun through(vararg xy: Float) {
        start()
        for (v in xy) points.add(v)
    }

    fun startArray(): IntArray = starts.toArray()
    fun build(stroke: Stroke): PolylineBatch = PolylineBatch(points.toArray(), starts.toArray(), stroke)
}

/** Lines under construction in one batch per color, in the order the colors first appear. */
internal class ColoredLines {
    private val byColor = LinkedHashMap<Int, Lines>()
    operator fun get(color: PlotColor): Lines = byColor.getOrPut(color.argb) { Lines() }
    fun build(stroke: (PlotColor) -> Stroke): List<SceneItem> = byColor.filter { !it.value.isEmpty }.map { (color, lines) -> lines.build(stroke(PlotColor(color))) }
}

/** Filled rectangles under construction. */
internal class Rects {
    private val rects = FloatList()
    private val fills = IntList()
    val isEmpty: Boolean get() = fills.size == 0

    /** Adds the left, top, right and bottom in [box]. */
    fun add(box: FloatArray, color: PlotColor) {
        for (k in 0 until 4) rects.add(box[k])
        fills.add(color.argb)
    }

    fun build(radius: Float = 0f, isCrisp: Boolean = false): RectBatch =
        RectBatch(rects.toArray(), fills.toCompactArray(), if (radius > 0f) floatArrayOf(radius) else null, isCrisp = isCrisp)
}

/** Points under construction that share one shape. */
internal class Dots(private val shape: MarkerShape = MarkerShape.Circle) {
    private val xy = FloatList()
    private val sizes = FloatList()
    private val fills = IntList()
    val isEmpty: Boolean get() = fills.size == 0

    fun add(x: Float, y: Float, size: Float, color: PlotColor) {
        xy.add(x, y)
        sizes.add(size)
        fills.add(color.argb)
    }

    fun build(): PointBatch {
        val same = (1 until sizes.size).all { sizes[it] == sizes[0] }
        return PointBatch(shape, xy.toArray(), if (same) floatArrayOf(sizes[0]) else sizes.toArray(), fills.toCompactArray())
    }
}
