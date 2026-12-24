/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.RasterImage
import kotlin.math.ceil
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
        val size = layer.rows.sizeValues?.get(i)?.takeIf { it.isFinite() }?.let { plot.locale.words.size(plot.number(it)) } ?: ""
        return sentence(groupText(i), levelText(i), xText(i), yText(i), size)
    }

    // A count of points per bin of two device pixels, Empty bins stay clear.
    private fun MarkFrame.density(canvas: MarkCanvas) {
        val bw = max(1, ceil(panel.width * canvas.pixelScale / 2f).toInt())
        val bh = max(1, ceil(panel.height * canvas.pixelScale / 2f).toInt())
        val counts = IntArray(bw * bh)
        val xs = layer.x?.numbers
        val ys = layer.y?.numbers
        val ex = plot.x.evenSteps()
        val ey = plot.y.evenSteps()
        if (xs != null && ys != null && ex != null && ey != null && plot.hidden.isEmpty()) {
            val (x0, kx) = ex
            val (y0, ky) = ey
            val byX = layer.rows.byX
            val xn = byX?.xs ?: xs
            val yn = byX?.ys ?: ys
            for (i in byX?.between(plot.x) ?: (0 until layer.n)) {
                val u = (xn[i] - x0) * kx
                val v = (yn[i] - y0) * ky
                // A NaN fails each test.
                if (u >= 0.0 && u <= 1.0 && v >= 0.0 && v <= 1.0) counts[min(bh - 1, ((1.0 - v) * bh).toInt()) * bw + min(bw - 1, (u * bw).toInt())]++
            }
        } else for (i in 0 until layer.n) {
            val u = u(i)
            if (u !in 0.0..1.0) continue
            val v = v(i)
            if (v !in 0.0..1.0) continue
            val bx = min(bw - 1, (u * bw).toInt())
            val by = min(bh - 1, ((1.0 - v) * bh).toInt())
            counts[by * bw + bx]++
        }
        val pixels = CountColors.of(counts, plot.spec.colormap ?: plot.theme.colormap, spec.densityNorm) ?: return
        canvas.add(RasterImage(pixels, bw, bh, panel, smooth = false))
    }
}
