/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle

/** The label of each row, centered on its place. */
internal object TextMark : Mark("text") {
    override val legendKey get() = LegendKey.Dot
    override val morph get() = Morph.Rows
    override val padsX get() = true

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val base = plot.theme.typography.dataLabel
        val color = (spec.channels[Aes.Color] as? ChannelSpec.Constant)?.value as? PlotColor ?: base.color
        val size = (spec.channels[Aes.Size] as? ChannelSpec.Constant)?.value as? Float ?: base.size
        val style = TextStyle(size, color, base.weight, base.family)
        for (i in 0 until layer.n) {
            val text = layer.labels?.get(i) ?: continue
            if (!place(i)) continue
            at(placeU, placeV)
            canvas.add(TextRun(text, buf[0], buf[1], style, TextAnchor.Center))
        }
    }
}
