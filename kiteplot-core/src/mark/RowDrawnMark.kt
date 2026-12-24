/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.BatchDrawScope
import io.github.yuroyami.kiteplot.PanelDrawScope
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.customRow

/** A mark from `markOf`: code of the user draws each row at its place and in its color. */
internal object RowDrawnMark : Mark("custom") {
    override val legendKey get() = LegendKey.Dot
    override val padsX get() = true

    // The code draws from its own data rows, and a mix of two layers has none.
    override val morph get() = Morph.Fade

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val mark = spec.custom ?: return
        mark.drawAll?.let { drawAll ->
            BatchDrawScope(this, canvas).apply(drawAll).finish()
            for (i in 0 until minOf(layer.n, MarkCanvas.MAX_ANCHORS)) {
                if (!place(i) || isPlaceOutside) continue
                at(placeU, placeV)
                canvas.pointAnchor(this, i, buf[0], buf[1], mark.hitRadius ?: 6f, "mark")
            }
            return
        }
        val scope = PanelDrawScope(plot, lay.coords, panel, plot.theme, canvas.text.shaper, canvas.items)
        for (i in 0 until layer.n) {
            if (!place(i) || isPlaceOutside) continue
            at(placeU, placeV)
            val x = buf[0]
            val y = buf[1]
            scope.color = layer.colorOf(i)
            mark.drawAny(scope, customRow(layer, i), x, y)
            canvas.pointAnchor(this, i, x, y, mark.hitRadius ?: 6f, "mark")
        }
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? =
        tester.nearestRow(this, px, py, spec.custom?.hitRadius ?: radius)

    override fun MarkFrame.text(i: Int): String =
        customRow(layer, i)?.let { spec.custom?.describeAny(it) } ?: sentence(groupText(i), xText(i), yText(i))
}
