/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.TickRule
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.coord.Polar
import io.github.yuroyami.kiteplot.guide.AxisTicks
import io.github.yuroyami.kiteplot.mark.Lines
import io.github.yuroyami.kiteplot.markupOf
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.theme.LineElement
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The side of the panel where an axis sits. */
internal enum class Side { Bottom, Left, Right }

/**
 * One straight axis: it picks its ticks, says how much room it needs beside the panel, and draws its grid lines, its
 * line, its ticks and its texts. The room and the drawing come from the same numbers, so no text leaves the plot.
 *
 * [fit] runs during the layout. After it, the axis only draws.
 */
internal class Axis(
    val side: Side,
    val scale: PositionScale,
    private val rule: TickRule?,
    private val name: String?,
    private val showLabels: Boolean,
    private val text: LayoutEngine,
    private val theme: Theme,
    /** The size of the whole plot. Every text stays inside it. */
    private val width: Float,
    private val height: Float,
    private val hasGrid: Boolean,
    /** True in a language that runs from right to left. Turned labels then lean the other way. */
    private val mirrored: Boolean = false,
) {
    private val style = theme.typography.tickLabel
    private val titleStyle = theme.typography.axisTitle
    private val line = text.h("0", style)
    private val titleRoom = if (name == null) 0f else text.h(name.ifEmpty { "0" }, titleStyle) + theme.spacing / 2
    private val gap = if (showLabels || theme.tickLength > 0f) GAP else 0f
    private var labelRoom = if (showLabels && side == Side.Bottom) line else 0f
    private var most = Int.MAX_VALUE
    private var isTurned = false

    // The two lines of each category label that is wider than its step.
    private var wrapped: Map<String, Pair<String, String>> = emptyMap()

    /** How far the panel moved right after the layout, as with equal units on both axes. The title of a left axis moves with it. */
    var shift: Float = 0f

    /** The ticks of the last [fit], or of an animation frame. */
    var ticks: AxisTicks = AxisTicks(DoubleArray(0), emptyList(), DoubleArray(0), null)
        private set

    /** What the ticks count in, such as `km` or `+1,000`, or null for plain numbers. Labels that the caller wrote do not follow a prefix. */
    val countsIn: String? get() = (scale as? PositionScale.Continuous)?.titledFormat?.let { if (rule?.labels != null) it.symbol else it.inTitle(ticks.values) }

    // The name with the unit that the ticks count in, as in "Distance (km)".
    private val title: String? get() {
        if (name == null) return null
        val symbol = markupOf(countsIn ?: return name)
        return if (name.isEmpty()) symbol else "$name ($symbol)"
    }

    /** The room the axis needs beside the panel. */
    val depth: Float get() = theme.tickLength + gap + labelRoom + titleRoom

    /** The room above the panel for the label that all ticks share, such as a year. */
    val headRoom: Float get() = if (side != Side.Bottom && showLabels && ticks.context != null) line + 2f else 0f

    /**
     * Picks the ticks for a panel that gives this axis [length], and grows the room for their labels when they need
     * more. True when nothing changed, so the panel can stay.
     */
    fun fit(length: Float): Boolean {
        val before = depth + headRoom
        val mostBefore = most
        ticks = scale.ticks(rule, length, side == Side.Bottom, most).let { t -> rule?.minors?.let { t.withMinors(minorsBetween(t.values, it)) } ?: t }
        if (showLabels && ticks.labels.isNotEmpty()) {
            val widest = ticks.labels.maxOf { text.w(it, style) }
            labelRoom = max(labelRoom, if (side == Side.Bottom) bottomRoom(length, widest) else min(widest, width * MAX_SHARE))
        }
        return depth + headRoom == before && most == mostBefore
    }

    // The positions of [count] ticks between each two of [majors], and on past the first and the last one up to the end of the axis.
    private fun minorsBetween(majors: DoubleArray, count: Int): DoubleArray {
        if (count == 0 || majors.size < 2 || scale is PositionScale.Category) return DoubleArray(0)
        val at = majors.sortedArray()
        val steps = listOf(2 * at[0] - at[1]) + at.toList() + (2 * at[at.size - 1] - at[at.size - 2])
        return steps.zipWithNext().flatMap { (a, b) -> (1..count).map { scale.positionOf(a + (b - a) * it / (count + 1)) } }.filter { it in 0.0..1.0 }.toDoubleArray()
    }

    private fun bottomRoom(length: Float, widest: Float): Float {
        val count = ticks.labels.size
        if (scale is PositionScale.Category) {
            val step = length / count
            wrapped = emptyMap()
            if (!isTurned) {
                if (widest <= step * 0.9f) return line
                wrapped = inTwoLines(step * 0.9f)
                if (wrapped.isNotEmpty()) return line * 2
            }
            isTurned = true
            // Turned labels can still collide: keep every k-th one.
            if (line * 1.5f > step) most = max(1, floor(length / (line * 1.6f)).toInt())
            return min(widest * SLANT + line * SLANT, height * MAX_SHARE)
        }
        // Ticks that the caller chose keep every label that has room next to its neighbors.
        if (rule?.values != null && labelsFit(length)) return if (ticks.context == null) line else line * 2 + 2f
        // Long numbers get fewer ticks. They never turn, because a turned number is hard to read.
        val room = widest + 8f
        if (count > 2 && room * count > length) most = min(most, max(2, floor(length / room).toInt()))
        return if (ticks.context == null) line else line * 2 + 2f
    }

    // Each label wider than [room], split at the space that leaves the shortest lines. Empty when one of them does not fit in two lines.
    private fun inTwoLines(room: Float): Map<String, Pair<String, String>> {
        val out = HashMap<String, Pair<String, String>>()
        for (label in ticks.labels) {
            if (text.w(label, style) <= room) continue
            // A split inside of a formula or a bold part would break it.
            if (label.any { it in "$*" }) return emptyMap()
            val best = label.indices.filter { label[it] == ' ' }.map { label.substring(0, it).trim() to label.substring(it).trim() }
                .minByOrNull { (a, b) -> max(text.w(a, style), text.w(b, style)) } ?: return emptyMap()
            if (max(text.w(best.first, style), text.w(best.second, style)) > room) return emptyMap()
            out[label] = best
        }
        return out
    }

    private fun labelsFit(length: Float): Boolean {
        val order = ticks.positions.indices.sortedBy { ticks.positions[it] }
        return order.zipWithNext().all { (a, b) ->
            (ticks.positions[b] - ticks.positions[a]) * length >= (text.w(ticks.labels[a], style) + text.w(ticks.labels[b], style)) / 2 + 8f
        }
    }

    /** The same axis in a frame of an animation, with [ticks] in place of its own. */
    fun with(ticks: AxisTicks?): Axis = Axis(side, scale, rule, name, showLabels, text, theme, width, height, hasGrid, mirrored).also {
        it.labelRoom = labelRoom
        it.isTurned = isTurned
        it.wrapped = wrapped
        it.ticks = ticks ?: this.ticks
    }

    private fun at(panel: SceneRect, position: Double): Float =
        (if (side == Side.Bottom) panel.left + position * panel.width else panel.bottom - position * panel.height).toFloat()

    /** The grid lines of this axis over [panel]. */
    fun grid(panel: SceneRect, out: MutableList<SceneItem>) {
        if (!hasGrid) return
        lines(panel, theme.gridMinor, ticks.minor, null, out) { across(panel, it) }
        lines(panel, theme.gridMajor, ticks.positions, ticks, out) { across(panel, it) }
    }

    private fun across(panel: SceneRect, at: Float): FloatArray =
        if (side == Side.Bottom) floatArrayOf(at, panel.top, at, panel.bottom) else floatArrayOf(panel.left, at, panel.right, at)

    // One line for each position. The ones of a tick in [fading] take the opacity of that tick.
    private inline fun lines(
        panel: SceneRect, element: LineElement, positions: DoubleArray, fading: AxisTicks?, out: MutableList<SceneItem>, line: (Float) -> FloatArray,
    ) {
        if (!element.visible || positions.isEmpty()) return
        val solid = Lines()
        for (i in positions.indices) {
            val p = line(snap(at(panel, positions[i])))
            val alpha = fading?.alphaAt(i) ?: 1f
            // A tick that fades during an animation is a batch of its own with its own opacity.
            val target = if (alpha < 1f) Lines() else solid
            target.through(p[0], p[1], p[2], p[3])
            if (alpha < 1f) out += target.build(stroke(element, element.color.withAlpha(element.color.alpha / 255f * alpha)))
        }
        if (!solid.isEmpty) out += solid.build(stroke(element, element.color))
    }

    /** The line of this axis along [panel], and its ticks. */
    fun marks(panel: SceneRect, out: MutableList<SceneItem>) {
        val c = theme.axisLine
        if (c.visible) {
            val edge = Lines()
            when (side) {
                Side.Bottom -> snap(panel.bottom).let { edge.through(panel.left, it, panel.right, it) }
                Side.Left -> snap(panel.left).let { edge.through(it, panel.top, it, panel.bottom) }
                Side.Right -> snap(panel.right).let { edge.through(it, panel.top, it, panel.bottom) }
            }
            out += edge.build(stroke(c, c.color))
        }
        if (theme.tickLength <= 0f) return
        lines(panel, theme.tick, ticks.positions, ticks, out) { tick(panel, it, theme.tickLength) }
        // Minor ticks show how a log axis spreads its values. On an even axis they show only when the user asks.
        if (!scale.isEven || rule?.minors != null) lines(panel, theme.tick, ticks.minor, null, out) { tick(panel, it, theme.tickLength / 2) }
    }

    private fun tick(panel: SceneRect, at: Float, length: Float): FloatArray = when (side) {
        Side.Bottom -> floatArrayOf(at, panel.bottom, at, panel.bottom + length)
        Side.Left -> floatArrayOf(panel.left - length, at, panel.left, at)
        Side.Right -> floatArrayOf(panel.right, at, panel.right + length, at)
    }

    /** The labels, the label they share, and the title. */
    fun texts(panel: SceneRect, out: MutableList<SceneItem>) {
        val reach = theme.tickLength + gap
        if (showLabels) for (i in ticks.positions.indices) label(panel, reach, i, out)
        val shared = ticks.context.takeIf { showLabels }
        when (side) {
            Side.Bottom -> {
                shared?.let { out += text.place(it, panel.right, panel.bottom + reach + line + 2f, style, TOP_END) }
                title?.let {
                    val fitted = text.fit(it, titleStyle, width)
                    out += text.place(fitted, inside((panel.left + panel.right) / 2, text.w(fitted, titleStyle), width), panel.bottom + reach + labelRoom + 4f, titleStyle, TextAnchor.TopCenter)
                }
            }
            Side.Left -> {
                shared?.let { out += text.place(it, max(panel.left - reach, text.w(it, style)), panel.top - line / 2 - 2f, style, BOTTOM_END) }
                title?.let { upright(it, theme.spacing + shift, -90f, panel, out) }
            }
            Side.Right -> {
                shared?.let { out += text.place(it, min(panel.right + reach, width - text.w(it, style)), panel.top - line / 2 - 2f, style, BOTTOM_START) }
                // Turned a quarter clockwise, so the top of the text faces right.
                title?.let { upright(it, panel.right + reach + labelRoom + 4f + text.h(it, titleStyle), 90f, panel, out) }
            }
        }
    }

    private fun upright(title: String, x: Float, turn: Float, panel: SceneRect, out: MutableList<SceneItem>) {
        val fitted = text.fit(title, titleStyle, height)
        out += text.place(fitted, x, inside((panel.top + panel.bottom) / 2, text.w(fitted, titleStyle), height), titleStyle, TextAnchor.TopCenter, turn)
    }

    private fun label(panel: SceneRect, reach: Float, i: Int, out: MutableList<SceneItem>) {
        val at = at(panel, ticks.positions[i])
        val look = style.faded(ticks.alphaAt(i))
        val full = ticks.labels[i]
        wrapped[full]?.takeIf { side == Side.Bottom && !isTurned }?.let { (first, second) ->
            for ((k, part) in listOf(first, second).withIndex()) {
                out += text.place(part, inside(at, text.w(part, style), width), panel.bottom + reach - 1f + k * line, look, TextAnchor.TopCenter)
            }
            return
        }
        out += when {
            isTurned -> {
                // A turned label runs down to the left, or mirrored to the right. It stops at the edge of the plot and at the end of its room.
                val room = min((if (mirrored) width - at else at) - line / 2 * SLANT, labelRoom - line * SLANT) / SLANT
                text.place(text.fit(full, style, max(room, line)), at, panel.bottom + reach, look, if (mirrored) TextAnchor.MiddleStart else TextAnchor.MiddleEnd, if (mirrored) 45f else -45f)
            }
            // A label at the end of an axis moves inward when it would leave the plot.
            side == Side.Bottom -> text.place(full, inside(at, text.w(full, style), width), panel.bottom + reach - 1f, look, TextAnchor.TopCenter)
            side == Side.Left -> text.place(text.fit(full, style, max(labelRoom, line)), panel.left - reach, inside(at, line, height), look, TextAnchor.MiddleEnd)
            else -> text.place(text.fit(full, style, max(labelRoom, line)), panel.right + reach, inside(at, line, height), look, TextAnchor.MiddleStart)
        }
    }

    private companion object {
        /** The space between a tick and its label. */
        const val GAP = 4f

        /** The sine of 45 degrees, the turn of long category labels. */
        const val SLANT = 0.71f

        /** The most of the plot that the labels of one axis can take. Longer labels get an ellipsis. */
        const val MAX_SHARE = 0.4f

        val TOP_END = TextAnchor(TextAnchor.Horizontal.End, TextAnchor.Vertical.Top)
        val BOTTOM_START = TextAnchor(TextAnchor.Horizontal.Start, TextAnchor.Vertical.Bottom)
        val BOTTOM_END = TextAnchor(TextAnchor.Horizontal.End, TextAnchor.Vertical.Bottom)

        /** The center nearest to [center] that keeps a text of length [size] between 0 and [end]. */
        fun inside(center: Float, size: Float, end: Float): Float = if (size >= end) end / 2 else center.coerceIn(size / 2, end - size / 2)
    }
}

/** The rings, the spokes and the angle labels of a polar plot. */
internal class PolarAxes(plot: BuiltPlot, private val coords: Polar, private val text: LayoutEngine, showLabels: Boolean) : BentAxes {
    private val theme = plot.theme
    private val style = theme.typography.tickLabel
    private val line = text.h("0", style)
    private val x = plot.x
    private val y = plot.y
    private val xRule = plot.spec.x.ticks
    private val yRule = plot.spec.y.ticks

    /** A pie has no scale to show. */
    private val isPlain = coords.thetaFromV
    private val showLabels = showLabels && !isPlain

    private val xGrid = plot.spec.x.hasGrid
    private val yGrid = plot.spec.y.hasGrid

    private fun spokes(radius: Float): AxisTicks = x.ticks(xRule, radius * 6.28f, true)

    // The first and the last angle of a full turn meet, so the last label would cover the first.
    private fun isCovered(ticks: AxisTicks, i: Int): Boolean = ticks.positions[i] - ticks.positions[0] > 1 - 1e-6

    /** The largest square in [area] that leaves room for the labels around it. */
    fun panel(area: SceneRect): SceneRect {
        val w = max(1f, area.width) / 2
        val h = max(1f, area.height) / 2
        var r = min(w, h)
        if (showLabels) {
            val ticks = spokes(r)
            var fits = r
            for (i in ticks.positions.indices) {
                if (isCovered(ticks, i)) continue
                val a = coords.angle(ticks.positions[i])
                val dx = abs(cos(a)).toFloat()
                val dy = abs(sin(a)).toFloat()
                val wide = text.w(ticks.labels[i], style)
                // A label beside the circle needs its whole width. A label above or below it needs half.
                if (dx > UPRIGHT) fits = min(fits, (w - wide) / dx - GAP) else fits = min(fits, h - line - GAP)
                if (dy > UPRIGHT) fits = min(fits, (h - line / 2 - line / 2 * dy) / dy - GAP)
            }
            // Long labels never take more than half of the circle. They get an ellipsis instead.
            r = max(fits, r / 2)
        }
        val cx = (area.left + area.right) / 2
        val cy = (area.top + area.bottom) / 2
        return SceneRect(cx - r, cy - r, cx + r, cy + r)
    }

    override fun grid(panel: SceneRect, out: MutableList<SceneItem>) {
        val g = theme.gridMajor
        if (isPlain || !g.visible) return
        val lines = Lines()
        val buf = FloatArray(4)
        if (yGrid) for (v in y.ticks(yRule, coords.radius(panel), false).positions) {
            lines.start()
            for (i in 0..RING_POINTS) {
                coords.forward(i.toDouble() / RING_POINTS, v, panel, buf, 0)
                lines.points.add(buf[0], buf[1])
            }
        }
        if (xGrid) for (u in spokes(coords.radius(panel)).positions) {
            coords.forward(u, 0.0, panel, buf, 0)
            coords.forward(u, 1.0, panel, buf, 2)
            lines.through(buf[0], buf[1], buf[2], buf[3])
        }
        if (!lines.isEmpty) out += lines.build(stroke(g, g.color))
    }

    /** The labels around the circle, inside a plot of [width] by [height]. */
    override fun texts(panel: SceneRect, width: Float, height: Float, out: MutableList<SceneItem>) {
        if (!showLabels) return
        val r = coords.radius(panel)
        val ticks = spokes(r)
        for (i in ticks.positions.indices) {
            if (isCovered(ticks, i)) continue
            val a = coords.angle(ticks.positions[i])
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            val px = coords.centerX(panel) + (r + GAP) * dx
            val py = coords.centerY(panel) + (r + GAP + line / 2 * abs(dy)) * dy
            val align = when {
                dx > UPRIGHT -> TextAnchor.Horizontal.Start
                dx < -UPRIGHT -> TextAnchor.Horizontal.End
                else -> TextAnchor.Horizontal.Center
            }
            val room = when (align) {
                TextAnchor.Horizontal.Start -> width - px
                TextAnchor.Horizontal.End -> px
                TextAnchor.Horizontal.Center -> 2 * min(px, width - px)
            }
            out += text.place(text.fit(ticks.labels[i], style, room), px, py.coerceIn(line / 2, max(line / 2, height - line / 2)), style, TextAnchor(align, TextAnchor.Vertical.Middle))
        }
    }

    private companion object {
        const val RING_POINTS = 96

        /** The space between the circle and a label. */
        const val GAP = 6f

        /** Below this, a direction counts as straight up or down, and the label sits centered. */
        const val UPRIGHT = 0.1f
    }
}

/** The middle of the pixel under [v], so a thin line is sharp. */
internal fun snap(v: Float): Float = floor(v) + 0.5f

internal fun stroke(element: LineElement, color: PlotColor): Stroke = Stroke(color, element.width, dash = element.dash)

/** This style at [share] of its own opacity. */
internal fun TextStyle.faded(share: Float): TextStyle =
    if (share >= 1f) this else TextStyle(size, color.withAlpha(color.alpha / 255f * share), weight, family, italic, tabularFigures)
