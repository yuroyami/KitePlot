/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.scene.TriangleMesh

/** A hexagon for each row, colored by its count. Each one is a fan of four triangles, and all of them form one mesh. */
internal object HexMark : Mark("hexagon") {
    // The corners in shares of the width and the height, from the upper right and around.
    private val CORNERS = doubleArrayOf(0.5, 1.0 / 6, 0.0, 1.0 / 3, -0.5, 1.0 / 6, -0.5, -1.0 / 6, 0.0, -1.0 / 3, 0.5, -1.0 / 6)

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        if (isPolar) return
        val size = layer.hexagons ?: return
        val xs = layer.x?.numbers ?: return
        val ys = layer.y?.numbers ?: return
        val vertices = FloatList()
        val colors = IntList()
        val indices = IntList()
        for (i in 0 until layer.n) {
            if (!place(i) || isPlaceOutside) continue
            val base = vertices.size / 2
            for (c in 0 until 6) {
                at(plot.x.edgeOf(xs[i] + CORNERS[2 * c] * size.width), edge(ys[i] + CORNERS[2 * c + 1] * size.height))
                vertices.add(buf[0], buf[1])
                colors.add(layer.colorOf(i).argb)
            }
            for (t in 1..4) { indices.add(base); indices.add(base + t); indices.add(base + t + 1) }
            at(placeU, placeV)
            canvas.pointAnchor(this, i, buf[0], buf[1], 4f)
        }
        if (indices.size > 0) canvas.add(TriangleMesh(vertices.toArray(), colors.toArray(), indices.toArray()))
    }

    override fun MarkFrame.text(i: Int): String = sentence(groupText(i), xText(i), yText(i), cellValue(i))
}
