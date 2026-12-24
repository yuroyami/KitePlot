/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.floor

/** Finds the triangles at a place on the screen without a look at all of them. It is good for one [view] and one [panel]. */
internal class HitIndex(
    val view: View3D, val panel: SceneRect, layers: List<Layer3D>,
    /** For each layer, the screen x, the screen y and the depth of each vertex. */
    val placed: List<DoubleArray>,
    isPlaced: (layer: Layer3D, vertex: Int) -> Boolean,
) {
    private var left = Double.POSITIVE_INFINITY
    private var top = Double.POSITIVE_INFINITY
    private var columns = 0
    private var rows = 0

    /** The triangles of field i are at [starts] of i until [starts] of i + 1 in the two lists: their layer and their place in its indices. */
    private val starts: IntArray
    private val layerOf: IntArray
    private val placeOf: IntArray

    init {
        var right = Double.NEGATIVE_INFINITY
        var bottom = Double.NEGATIVE_INFINITY
        for ((l, layer) in layers.withIndex()) if (layer is Layer3D.Triangles) for (i in 0 until layer.points.size / 3) if (isPlaced(layer, i)) {
            val x = placed[l][i * 3]; val y = placed[l][i * 3 + 1]
            left = minOf(left, x); right = maxOf(right, x)
            top = minOf(top, y); bottom = maxOf(bottom, y)
        }
        if (left <= right) {
            // A deep zoom puts most of the plot outside of the panel, where no pointer goes.
            left = maxOf(left, panel.left - MARGIN); top = maxOf(top, panel.top - MARGIN)
            columns = ((minOf(right, panel.right + MARGIN) - left) / FIELD).toInt() + 1
            rows = ((minOf(bottom, panel.bottom + MARGIN) - top) / FIELD).toInt() + 1
        }
        if (columns <= 0 || rows <= 0) { columns = 0; rows = 0 }
        val counts = IntArray(columns * rows + 1)
        fun each(use: (field: Int, layer: Int, place: Int) -> Unit) {
            for ((l, layer) in layers.withIndex()) {
                if (layer !is Layer3D.Triangles) continue
                val at = placed[l]
                val v = layer.indices
                for (t in v.indices step 3) {
                    val a = v[t]; val b = v[t + 1]; val c = v[t + 2]
                    if (!isPlaced(layer, a) || !isPlaced(layer, b) || !isPlaced(layer, c)) continue
                    val x0 = column(minOf(at[a * 3], at[b * 3], at[c * 3])); val x1 = column(maxOf(at[a * 3], at[b * 3], at[c * 3]))
                    val y0 = row(minOf(at[a * 3 + 1], at[b * 3 + 1], at[c * 3 + 1])); val y1 = row(maxOf(at[a * 3 + 1], at[b * 3 + 1], at[c * 3 + 1]))
                    for (y in maxOf(y0, 0)..minOf(y1, rows - 1)) for (x in maxOf(x0, 0)..minOf(x1, columns - 1)) use(y * columns + x, l, t)
                }
            }
        }
        each { field, _, _ -> counts[field + 1]++ }
        for (i in 1 until counts.size) counts[i] += counts[i - 1]
        starts = counts
        val next = counts.copyOf()
        layerOf = IntArray(counts.last())
        placeOf = IntArray(counts.last())
        each { field, layer, place -> val i = next[field]++; layerOf[i] = layer; placeOf[i] = place }
    }

    private fun column(x: Double) = floor((x - left) / FIELD).coerceIn(-1.0, 1e6).toInt()
    private fun row(y: Double) = floor((y - top) / FIELD).coerceIn(-1.0, 1e6).toInt()

    /** Calls [use] with the layer and the first index of each triangle that can be at ([x], [y]). */
    inline fun near(x: Float, y: Float, use: (layer: Int, place: Int) -> Unit) {
        val c = column(x.toDouble())
        val r = row(y.toDouble())
        if (c !in 0 until columns || r !in 0 until rows) return
        val field = r * columns + c
        for (i in starts[field] until starts[field + 1]) use(layerOf[i], placeOf[i])
    }

    private companion object {
        /** The width of a field in pixels. */
        const val FIELD = 8.0

        /** The room around the panel that marks and pointers still reach. */
        const val MARGIN = 64.0
    }
}
