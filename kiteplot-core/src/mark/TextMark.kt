/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.metricsOf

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
            if (panel.contains(buf[0], buf[1])) {
                val m = canvas.text.shaper.metricsOf(text, style)
                x = inside(x, m.width, panel.left, panel.right)
                y = inside(y, m.ascent + m.descent, panel.top, panel.bottom)
            }
            canvas.add(canvas.text.place(text, x, y, style, TextAnchor.Center))
        }
    }

    // The nearest center to [at] that keeps a text of [size] between [from] and [to]. A text that is too large stays in place.
    private fun inside(at: Float, size: Float, from: Float, to: Float): Float =
        if (size > to - from) at else at.coerceIn(from + size / 2, to - size / 2)
}
