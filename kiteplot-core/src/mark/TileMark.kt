/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.pipeline.Rows
import io.github.yuroyami.kiteplot.pipeline.Values
import io.github.yuroyami.kiteplot.pipeline.smallestStep
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A filled cell for each row. Cells touch: a category cell fills its whole step, a number cell half the gap on each side. */
internal object TileMark : BoxMark("heatmap") {
    override val fillsPanel get() = true

    override fun withEdges(rows: Rows): Rows {
        val x = rows.x?.plainNumbers()
        val y = rows.y?.plainNumbers()
        val dx = (x?.let { smallestStep(it) } ?: 1.0) / 2
        val dy = (y?.let { smallestStep(it) } ?: 1.0) / 2
        return rows.copy(
            xStart = x?.let { v -> DoubleArray(rows.n) { v[it] - dx } }, xEnd = x?.let { v -> DoubleArray(rows.n) { v[it] + dx } },
            yMin = y?.let { v -> DoubleArray(rows.n) { v[it] - dy } }, yMax = y?.let { v -> DoubleArray(rows.n) { v[it] + dy } },
        )
    }

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val rects = Rects()
        val b = FloatArray(4)
        // Without smooth edges, a cell thinner than a pixel can vanish.
        var isWide = true
        for (i in 0 until layer.n) {
            if (!box(i, b)) continue
            rects.add(b, layer.colorOf(i))
            isWide = isWide && abs(b[2] - b[0]) >= 2f && abs(b[3] - b[1]) >= 2f
            canvas.anchor(this, i, "bar", b)
        }
        if (!rects.isEmpty) canvas.add(rects.build(isCrisp = isWide))
    }

    override fun MarkFrame.box(i: Int, out: FloatArray): Boolean {
        if (isPolar || isHidden(i)) return false
        val (u0, u1) = span(plot.x, layer.x, i, layer.xStart, layer.xEnd) ?: return false
        val (v0, v1) = span(plot.y, layer.y, i, layer.yMin, layer.yMax) ?: return false
        if (max(u0, u1) < 0.0 || min(u0, u1) > 1.0 || max(v0, v1) < 0.0 || min(v0, v1) > 1.0) return false
        box(u0, v0, u1, v1, out)
        return true
    }

    override fun MarkFrame.text(i: Int): String = sentence(groupText(i), xText(i), yText(i), cellValue(i))

    // The two edges of a cell on one axis, as positions.
    private fun span(scale: PositionScale, values: Values?, i: Int, lo: DoubleArray?, hi: DoubleArray?): Pair<Double, Double>? {
        if (scale is PositionScale.Category) {
            val level = scale.indexOf(values?.categories?.get(i))
            if (level < 0) return null
            val c = scale.band.center(level)
            val a = scale.toWindow(c - scale.band.step / 2)
            val b = scale.toWindow(c + scale.band.step / 2)
            return if (scale.reversed) 1 - a to 1 - b else a to b
        }
        if (lo == null || hi == null) return null
        val a = scale.positionOf(lo[i])
        val b = scale.positionOf(hi[i])
        return if (a.isFinite() && b.isFinite()) a to b else null
    }
}

/** The value behind the color of a cell, or an empty text. */
internal fun MarkFrame.cellValue(i: Int): String = layer.colorKeys?.numbers?.get(i)?.takeIf { it.isFinite() }?.let { plot.colorText(it) } ?: ""
