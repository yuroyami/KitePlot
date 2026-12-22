/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.pipeline.BuiltLayer
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.theme.ThemeValidator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** How far outside the pie an outside label starts. */
internal const val PIE_LEADER = 22f

/** The label of each slice: its name and its percent of the pie. */
internal fun pieLabelTexts(layer: BuiltLayer): List<Pair<Int, String>> {
    val names = layer.colorKeys?.categories ?: return emptyList()
    return (0 until layer.n).mapNotNull { i ->
        val share = share(layer, i)
        if (!share.isFinite() || share <= 0.0) null else i to "${names[i] ?: ""} ${percent(share)}"
    }
}

private fun share(layer: BuiltLayer, i: Int): Double = (layer.y?.numbers?.get(i) ?: Double.NaN) - (layer.yMin?.get(i) ?: 0.0)
private fun percent(share: Double): String = if (share < 0.005) "<1%" else "${round(share * 100).toInt()}%"

/** Writes the labels of a pie: the percent inside each slice, or the name and the percent beside the pie. */
internal fun MarkFrame.pieLabels(canvas: MarkCanvas) {
    val polar = lay.coords as? Polar ?: return
    if (spec.pieLabels == PieLabels.None || !polar.thetaFromV) return
    val labels = pieLabelTexts(layer).filter { (i, _) -> !isHidden(i) }.map { (i, text) ->
        val low = layer.yMin?.get(i) ?: 0.0
        PieLabel(i, text, polar.angle(plot.y.positionOf(low + share(layer, i) / 2)))
    }
    if (spec.pieLabels == PieLabels.Inside) inside(canvas, polar, labels) else outside(canvas, polar, labels)
}

private class PieLabel(val row: Int, val text: String, val angle: Double) {
    var y = 0f
    val cos: Float get() = cos(angle).toFloat()
    val sin: Float get() = sin(angle).toFloat()
}

private fun MarkFrame.inside(canvas: MarkCanvas, polar: Polar, labels: List<PieLabel>) {
    val style = plot.theme.typography.tickLabel
    val at = polar.radius(panel) * (polar.innerRadius + (1 - polar.innerRadius) / 2).toFloat()
    for (l in labels) {
        val share = share(layer, l.row)
        val text = percent(share)
        // The arc at the label radius must hold the text with a little room.
        if (share * 2 * PI * at < canvas.text.w(text, style) + 6f) continue
        val ink = ThemeValidator.inkOn(layer.colorOf(l.row))
        canvas.add(canvas.text.place(text, polar.centerX(panel) + at * l.cos, polar.centerY(panel) + at * l.sin, TextStyle(style.size, ink, FontWeight.Bold, style.family), TextAnchor.Center))
    }
}

// Each side of the pie spreads its labels so no two overlap. A leader line joins each label to its slice.
private fun MarkFrame.outside(canvas: MarkCanvas, polar: Polar, labels: List<PieLabel>) {
    if (labels.isEmpty()) return
    val style = plot.theme.typography.tickLabel
    val lineH = canvas.text.h("0", style)
    val cx = polar.centerX(panel)
    val cy = polar.centerY(panel)
    val r = polar.radius(panel)
    // The elbow of a leader sits on a ring just outside the pie, at the height of its label, so the line stays
    // off the other slices after the label moved.
    val ring = r + 8f
    val leaders = Lines()
    val texts = ArrayList<SceneItem>()
    for (right in listOf(true, false)) {
        val side = labels.filter { (cos(it.angle) >= 0) == right }.sortedBy { sin(it.angle) }
        for (l in side) l.y = cy + ring * l.sin
        spread(side, lineH, panel.top - lineH, panel.bottom + lineH)
        val sign = if (right) 1f else -1f
        val tx = cx + sign * (r + PIE_LEADER)
        for (l in side) {
            val dy = l.y - cy
            val ex = if (abs(dy) < ring) cx + sign * sqrt(ring * ring - dy * dy) else cx + ring * l.cos
            leaders.through(cx + r * l.cos, cy + r * l.sin, ex, l.y, tx, l.y)
            texts += canvas.text.place(l.text, tx + sign * 3f, l.y, style, TextAnchor(if (right) TextAnchor.Horizontal.Start else TextAnchor.Horizontal.End, TextAnchor.Vertical.Middle))
        }
    }
    canvas.add(leaders.build(Stroke(style.color.withAlpha(0.55f), 0.8f)))
    texts.forEach { canvas.add(it) }
}

// Neighbors that are closer than one line move apart by half the overlap each, inside the room above and below
// the pie. Then one pass down and one pass up make the spacing exact.
private fun spread(side: List<PieLabel>, lineH: Float, top: Float, bottom: Float) {
    repeat(60) {
        for (k in 1 until side.size) {
            val overlap = side[k - 1].y + lineH - side[k].y
            if (overlap > 0f) { side[k - 1].y -= overlap / 2; side[k].y += overlap / 2 }
        }
        for (l in side) l.y = l.y.coerceIn(top, bottom)
    }
    for (k in 1 until side.size) side[k].y = max(side[k].y, side[k - 1].y + lineH)
    for (k in side.size - 2 downTo 0) side[k].y = min(side[k].y, side[k + 1].y - lineH)
}
