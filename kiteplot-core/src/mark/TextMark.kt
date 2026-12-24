/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.metricsOf
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The label of each row, centered on its place. A label of a place inside the panel stays inside the panel as a whole. */
internal object TextMark : Mark("text") {
    override val legendKey get() = LegendKey.Dot
    override val morph get() = Morph.Rows
    override val padsX get() = true

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val base = plot.theme.typography.dataLabel
        val color = (spec.channels[Aes.Color] as? ChannelSpec.Constant)?.value as? PlotColor ?: base.color
        val size = (spec.channels[Aes.Size] as? ChannelSpec.Constant)?.value as? Float ?: base.size
        val style = TextStyle(size, color, base.weight, base.family)
        val nudge = layer.position as? PositionSpec.Nudge
        for (i in 0 until layer.n) {
            val text = layer.labels?.get(i) ?: continue
            if (!place(i)) continue
            at(placeU, placeV)
            var x = buf[0] + (nudge?.right ?: 0f)
            var y = buf[1] - (nudge?.up ?: 0f)
            // The label of a place outside goes out with it, as in a zoomed plot.
            val m = canvas.text.shaper.metricsOf(text, style)
            if (panel.contains(buf[0], buf[1])) {
                x = inside(x, m.width, panel.left, panel.right)
                y = inside(y, m.ascent + m.descent, panel.top, panel.bottom)
            }
            if (spec.lineLabels) leader(x, y, m.width / 2 + GAP, (m.ascent + m.descent) / 2 + GAP, buf[0], buf[1])?.let { line ->
                canvas.add(PolylineBatch(line, intArrayOf(0), Stroke(style.color.withAlpha(0.6f * style.color.alpha / 255f), 1f)))
            }
            canvas.add(canvas.text.place(text, x, y, style, TextAnchor.Center))
        }
    }

    // The line from the edge of a text to its place, with a gap before the marker there. Null when they are too close for a line.
    private fun leader(x: Float, y: Float, halfWidth: Float, halfHeight: Float, toX: Float, toY: Float): FloatArray? {
        val dx = toX - x
        val dy = toY - y
        val length = hypot(dx, dy)
        val from = min(if (dx == 0f) Float.MAX_VALUE else halfWidth / abs(dx), if (dy == 0f) Float.MAX_VALUE else halfHeight / abs(dy))
        val to = 1f - MARKER_GAP / max(length, 1e-3f)
        if ((to - from) * length < SHORTEST) return null
        return floatArrayOf(x + dx * from, y + dy * from, x + dx * to, y + dy * to)
    }

    private const val GAP = 2f
    private const val MARKER_GAP = 5f
    private const val SHORTEST = 3f

    // The nearest center to [at] that keeps a text of [size] between [from] and [to]. A text that is too large stays in place.
    private fun inside(at: Float, size: Float, from: Float, to: Float): Float =
        if (size > to - from) at else at.coerceIn(from + size / 2, to - size / 2)
}
