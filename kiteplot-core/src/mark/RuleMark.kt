/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.coord.Coordinates
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.PositionScale

/** A reference line across the panel at one y value. */
internal object HRuleMark : RuleMark(Aes.Y)

/** A reference line up the panel at one x value. */
internal object VRuleMark : RuleMark(Aes.X)

internal abstract class RuleMark(override val ruleAxis: Aes) : Mark("rule") {
    override val dash get() = floatArrayOf(4f, 3f)
    override val legendKey get() = LegendKey.Line
    override val morph get() = Morph.Rows
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val value = spec.ruleValue ?: return
        val up = ruleAxis == Aes.X
        val scale = if (up) plot.x else plot.y
        val p = if (value is Number) scale.positionOf(value.toDouble()) else scale.positionOfAny(value) ?: return
        if (!p.isFinite()) return
        val u0 = if (up) p else 0.0
        val v0 = if (up) 0.0 else p
        val line = Lines()
        line.start()
        at(u0, v0)
        line.points.add(buf[0], buf[1])
        lay.coords.line(u0, v0, if (up) p else 1.0, if (up) 1.0 else p, panel, Coordinates.DEFAULT_TOLERANCE) { x, y -> line.points.add(x, y) }
        canvas.add(line.build(stroke(layer.seriesColor, spec.lineWidth ?: 1f, spec.dash ?: dash)))
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = null
}

/** A shaded band across the panel between two y values. */
internal object HBandMark : BandMark(Aes.Y)

/** A shaded band up the panel between two x values. */
internal object VBandMark : BandMark(Aes.X)

internal abstract class BandMark(override val ruleAxis: Aes) : Mark("band") {
    override val alpha get() = 0.15f
    override val morph get() = Morph.Rows
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val up = ruleAxis == Aes.X
        val scale = if (up) plot.x else plot.y
        val a = scale.edgeAt(spec.ruleValue ?: return)
        val b = scale.edgeAt(spec.ruleEnd ?: return)
        if (!a.isFinite() || !b.isFinite() || (a < 0 && b < 0) || (a > 1 && b > 1)) return
        val p = a.coerceIn(0.0, 1.0)
        val q = b.coerceIn(0.0, 1.0)
        val box = FloatArray(4)
        if (up) box(p, 0.0, q, 1.0, box) else box(0.0, p, 1.0, q, box)
        canvas.add(Rects().also { it.add(box, layer.seriesColor) }.build())
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = null
}

// An infinite value, or one that the scale cannot show, goes to the end of the axis on its side.
private fun PositionScale.edgeAt(value: Any): Double = if (value is Number) edgeOf(value.toDouble()) else positionOfAny(value) ?: Double.NaN
