/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit

/** A reference line across the panel at one y value. */
internal object HRuleMark : RuleMark(Aes.Y)

/** A reference line up the panel at one x value. */
internal object VRuleMark : RuleMark(Aes.X)

internal abstract class RuleMark(override val ruleAxis: Aes) : Mark("rule") {
    override val legendKey get() = LegendKey.Line
    override val morph get() = Morph.Rows
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val value = spec.ruleValue ?: return
        val color = (spec.channels[Aes.Color] as? ChannelSpec.Constant)?.value as? PlotColor ?: plot.theme.typography.axisTitle.color
        val up = ruleAxis == Aes.X
        val p = if (up) plot.x.positionOf(value) else plot.y.positionOf(value)
        val u0 = if (up) p else 0.0
        val v0 = if (up) 0.0 else p
        val line = Lines()
        line.start()
        at(u0, v0)
        line.points.add(buf[0], buf[1])
        lay.coords.line(u0, v0, if (up) p else 1.0, if (up) 1.0 else p, panel, Coordinates.DEFAULT_TOLERANCE) { x, y -> line.points.add(x, y) }
        canvas.add(line.build(stroke(color, spec.lineWidth ?: 1f, spec.dash ?: floatArrayOf(4f, 3f))))
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = null
}
