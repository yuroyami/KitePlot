/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.RasterImage
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** A dot for each row. A scatter with very many rows in view draws as an image of how many rows share each spot. */
internal object PointMark : Mark("scatter") {
    override val legendKey get() = LegendKey.Dot
    override val morph get() = Morph.Rows
    override val padsX get() = true
    override val hasTrend get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        if (spec.name in lay.density) return density(canvas)
        // One batch for each shape, because a batch has one outline.
        val one = if (layer.paint.shapes == null) Dots(layer.markerShape) else null
        val dots = LinkedHashMap<MarkerShape, Dots>()
        val sizes = layer.sizes
        for (i in 0 until layer.n) {
            if (!place(i) || isPlaceOutside) continue
            at(placeU, placeV)
            val size = if (sizes == null) plot.theme.pointSize else if (sizes.size == layer.n) sizes[i] else sizes[0]
            (one ?: layer.shapeOf(i).let { shape -> dots.getOrPut(shape) { Dots(shape) } }).add(buf[0], buf[1], size, layer.colorOf(i))
            canvas.pointAnchor(this, i, buf[0], buf[1], size / 2)
        }
        one?.takeIf { !it.isEmpty }?.let { canvas.add(it.build()) }
        for (batch in dots.values) canvas.add(batch.build())
    }

    // The value behind the size, and the shape when the color does not name it already.
    override fun MarkFrame.text(i: Int): String {
        val shape = layer.rows.shapeKeys?.categories?.get(i) ?: ""
        val size = layer.rows.sizeValues?.get(i)?.takeIf { it.isFinite() }?.let { "size ${NumberFormat.significant(4).format(it)}" } ?: ""
        return sentence(groupText(i), if (shape == groupText(i)) "" else shape, xText(i), yText(i), size)
    }

    // A count of points per bin of two device pixels, colored on a log scale. Empty bins stay clear.
    private fun MarkFrame.density(canvas: MarkCanvas) {
        val bw = max(1, ceil(panel.width * canvas.pixelScale / 2f).toInt())
        val bh = max(1, ceil(panel.height * canvas.pixelScale / 2f).toInt())
        val counts = IntArray(bw * bh)
        var most = 0
        for (i in 0 until layer.n) {
            val u = u(i)
            if (u !in 0.0..1.0) continue
            val v = v(i)
            if (v !in 0.0..1.0) continue
            val bx = min(bw - 1, (u * bw).toInt())
            val by = min(bh - 1, ((1.0 - v) * bh).toInt())
            most = max(most, ++counts[by * bw + bx])
        }
        if (most == 0) return
        val colormap = plot.spec.colormap ?: plot.theme.colormap
        val logMost = ln(1.0 + most)
        fun color(c: Int) = if (c == 0) 0 else colormap.map(ln(1.0 + c) / logMost).argb
        // One color per count, up to a limit, so each bin is a table lookup.
        val table = IntArray(min(most, 65_536) + 1) { color(it) }
        val pixels = IntArray(counts.size) { k -> counts[k].let { if (it < table.size) table[it] else color(it) } }
        canvas.add(RasterImage(pixels, bw, bh, panel, smooth = false))
    }
}
