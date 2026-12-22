/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.shape

/** One upright column of an [alluvialChart]: a [name], and the group that [group] gives for each row. */
public class Stage<T>(public val name: String, public val group: (T) -> String)

/** The layout of an alluvial chart, with the names that its nodes show. */
internal class Alluvial(val layout: SankeyLayout, val names: Map<SankeyNode, String>, val origins: List<String>, val originOf: Map<Link, String>)

internal fun <T> alluvial(data: List<T>, stages: List<Stage<T>>, weight: (T) -> Double): Alluvial {
    require(stages.size >= 2) { "an alluvial chart needs 2 stages or more, got ${stages.size}" }
    class Flow(val stage: Int, val from: String, val to: String, val origin: String)
    val flows = LinkedHashMap<List<Any>, Pair<Flow, DoubleArray>>()
    val origins = LinkedHashSet<String>()
    for (row in data) {
        val w = weight(row)
        if (!(w > 0) || !w.isFinite()) continue
        val groups = stages.map { it.group(row) }
        origins += groups[0]
        for (s in 0 until groups.lastIndex) flows.getOrPut(listOf(s, groups[s], groups[s + 1], groups[0])) { Flow(s, groups[s], groups[s + 1], groups[0]) to DoubleArray(1) }.second[0] += w
    }
    // Two stages can have a group with the same name, so the stage is part of the node.
    fun id(stage: Int, group: String) = "$stage\u0000$group"
    val order = origins.toList()
    // Bands with one origin stay together in each node.
    val sorted = flows.values.sortedWith(compareBy({ it.first.stage }, { order.indexOf(it.first.origin) }))
    val originOf = HashMap<Link, String>()
    val links = sorted.map { (f, sum) -> Link(id(f.stage, f.from), id(f.stage + 1, f.to), sum[0]).also { originOf[it] = f.origin } }
    val layout = sankey(links, 1.0, 1.0, nodeWidth = 0.02, gap = 0.03)
    return Alluvial(layout, layout.nodes.associateWith { it.name.substringAfter('\u0000') }, order, originOf)
}

/**
 * An alluvial chart: how the rows of [data] spread over the groups of one [Stage] after the other. The height of a band is the sum of
 * [weight], or the number of rows without one. A band keeps the color of the group where it started, from [color].
 *
 * Use [sankeyChart] for links that you already have.
 */
public fun <T> CartesianScope.alluvialChart(
    data: List<T>, stages: List<Stage<T>>, weight: (T) -> Double = { 1.0 }, color: (group: String, index: Int) -> PlotColor = { _, i -> Palette.Kite10[i] },
) {
    val a = alluvial(data, stages, weight)
    frame(0.0, 1.0, 0.0, 1.08)
    val colors = a.origins.withIndex().associate { (i, name) -> name to color(name, i) }
    shape(a.layout.links, { band(it) }) {
        color { colors.getValue(a.originOf.getValue(it.link)).withAlpha(0.55f) }
        lineWidth(0f)
        describe { "${a.names[it.from]} to ${a.names[it.to]}, from ${a.originOf[it.link]}: ${number(it.link.value)}" }
        showInLegend = false
    }
    val neutral = PlotColor.rgb(0x57606A)
    shape(a.layout.nodes, { PlotShape(listOf(listOf(doubleArrayOf(it.left, it.bottom, it.right, it.bottom, it.right, it.top, it.left, it.top)))) }) {
        color { if (it.column == 0) colors.getValue(a.names.getValue(it)) else neutral }
        describe { "${stages[it.column].name} ${a.names[it]}: ${number(it.value)}" }
        showInLegend = false
    }
    drawAbovePanel {
        for (n in a.layout.nodes) {
            val isLeft = n.left < 0.5
            val p = at(if (isLeft) n.right else n.left, (n.top + n.bottom) / 2) ?: continue
            text(a.names.getValue(n), p.x + if (isLeft) 4f else -4f, p.y, theme.typography.dataLabel, if (isLeft) TextAnchor.MiddleStart else TextAnchor.MiddleEnd)
        }
        for ((i, stage) in stages.withIndex()) {
            val p = at(i.toDouble() / stages.lastIndex, 1.04) ?: continue
            val side = when (i) { 0 -> TextAnchor.Horizontal.Start; stages.lastIndex -> TextAnchor.Horizontal.End; else -> TextAnchor.Horizontal.Center }
            text(stage.name, p.x, p.y, theme.typography.axisTitle, TextAnchor(side, TextAnchor.Vertical.Middle))
        }
    }
}
