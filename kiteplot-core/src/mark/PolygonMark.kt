/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.ScenePath

/** One filled and outlined shape for each group, through its rows in row order. */
internal object PolygonMark : Mark("polygon") {
    override val colorsByGroup get() = true
    override val inRowOrder get() = true
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        for (rows in groups) {
            val run = rows.filter { isPlaced(it) }
            if (run.size < 3) continue
            val b = ScenePath.Builder()
            for ((k, i) in run.withIndex()) {
                at(u(i), v(i))
                if (k == 0) b.moveTo(buf[0], buf[1]) else b.lineTo(buf[0], buf[1])
            }
            val color = layer.colorOf(run[0])
            // A see-through fill by default. An alpha that the layer sets is already in the color, so it fills as it is.
            val fill = if (Aes.Alpha in spec.channels) color else color.faded(0.35f)
            canvas.add(PathItem(b.close().build(), fill = fill, stroke = stroke(color, spec.lineWidth ?: 1.2f)))
        }
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = null
}
