/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.MarkerScales
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A line whose width follows a value: one filled outline, half the width to each side of the line. */
internal object TrailMark : Mark("trail") {
    override val colorsByGroup get() = true
    override val legendKey get() = LegendKey.Line
    override val inRowOrder get() = true

    // The width is in proportion to the value, so zero is no width.
    override fun sizes(values: DoubleArray, spec: LayerSpec, theme: Theme, scales: MarkerScales): FloatArray {
        val top = values.filter { it.isFinite() }.maxOfOrNull { abs(it) }?.takeIf { it > 0.0 } ?: 1.0
        val max = spec.lineWidth ?: 12f
        return FloatArray(values.size) { i -> if (values[i].isFinite()) (abs(values[i]) / top * max).toFloat() else Float.NaN }
    }

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val widths = layer.sizes ?: return
        for (rows in groups) {
            val b = ScenePath.Builder()
            var any = false
            for (run in runs(rows) { isPlaced(it) && widths.getOrElse(it) { Float.NaN }.isFinite() }) {
                if (run.size < 2) continue
                outline(run, widths, b)
                any = true
            }
            if (any) canvas.add(PathItem(b.build(), fill = layer.colorOf(rows[0])))
        }
    }

    // At a corner the outline follows the mean normal of the two pieces, stretched up to twice to keep the width.
    private fun MarkFrame.outline(run: IntArray, widths: FloatArray, b: ScenePath.Builder) {
        val n = run.size
        val x = FloatArray(n)
        val y = FloatArray(n)
        for (k in 0 until n) { at(u(run[k]), v(run[k])); x[k] = buf[0]; y[k] = buf[1] }
        // The unit normal of the piece from k to k + 1. A piece of no length has none.
        val px = FloatArray(n - 1)
        val py = FloatArray(n - 1)
        for (k in 0 until n - 1) {
            val length = hypot(x[k + 1] - x[k], y[k + 1] - y[k])
            if (length > 0f) { px[k] = -(y[k + 1] - y[k]) / length; py[k] = (x[k + 1] - x[k]) / length }
        }
        val ox = FloatArray(n)
        val oy = FloatArray(n)
        for (k in 0 until n) {
            val before = max(0, k - 1)
            val after = min(k, n - 2)
            var mx = px[before] + px[after]
            var my = py[before] + py[after]
            val length = hypot(mx, my)
            if (length < 1e-6f) { mx = px[before]; my = py[before] } else { mx /= length; my /= length }
            val half = widths[run[k]] / 2 / max(0.5f, mx * px[before] + my * py[before])
            ox[k] = mx * half
            oy[k] = my * half
        }
        b.moveTo(x[0] + ox[0], y[0] + oy[0])
        for (k in 1 until n) b.lineTo(x[k] + ox[k], y[k] + oy[k])
        for (k in n - 1 downTo 0) b.lineTo(x[k] - ox[k], y[k] - oy[k])
        b.close()
    }
}
