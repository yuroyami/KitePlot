/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.finance

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.area
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.shape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private val UP = PlotColor.rgb(0x26A69A)
private val DOWN = PlotColor.rgb(0xEF5350)

private fun box(left: Double, bottom: Double, right: Double, top: Double) =
    PlotShape(listOf(listOf(doubleArrayOf(left, bottom, right, bottom, right, top, left, top))))

private fun text(value: Double): String = NumberFormat.significant(6).format(value)

/** A Renko chart: the bricks of [renko] side by side. There is no time axis, so the x axis is hidden. */
public fun CartesianScope.renkoChart(close: DoubleArray, size: Double, up: PlotColor = UP, down: PlotColor = DOWN) {
    xAxis { hide() }
    shape(renko(close, size).withIndex().toList(), { (i, b) -> box(i.toDouble(), minOf(b.from, b.to), i + 1.0, maxOf(b.from, b.to)) }) {
        color { if (it.value.isRising) up else down }
        describe { "${if (it.value.isRising) "up" else "down"} from ${text(it.value.from)} to ${text(it.value.to)}" }
        showInLegend = false
    }
}

/**
 * A straight part of a Kagi line. It is thick after the price passes its last high, and thin after it falls below its last
 * low. A column is one move of the price in one direction, and it has a second part when the thickness changes on the way.
 */
public class KagiPart(public val column: Int, public val from: Double, public val to: Double, public val isThick: Boolean) {
    override fun toString(): String = "KagiPart($column, $from to $to${if (isThick) ", thick" else ""})"
}

/** The parts of a Kagi chart. The line turns when the close moves back by [reversal] or more. */
public fun kagi(close: DoubleArray, reversal: Double): List<KagiPart> {
    require(reversal > 0 && reversal.isFinite()) { "the reversal must be positive, got $reversal" }
    // The turning points: the first price, then the end of each column.
    val turns = ArrayList<Double>()
    if (close.isNotEmpty()) turns += close[0]
    var end = close.firstOrNull() ?: 0.0
    for (price in close) {
        val rising = end > turns.last()
        when {
            turns.size == 1 && end == turns[0] -> if (abs(price - end) >= reversal) end = price
            if (rising) price > end else price < end -> end = price
            abs(price - end) >= reversal -> { turns += end; end = price }
        }
    }
    if (turns.isNotEmpty() && end != turns.last()) turns += end
    val out = ArrayList<KagiPart>()
    var thick = false
    for (c in 0 until turns.size - 1) {
        val from = turns[c]
        val to = turns[c + 1]
        val rising = to > from
        if (c == 0) thick = rising
        // The last high for a rising column, and the last low for a falling one.
        val last = if (c == 0) from else turns[c - 1]
        val changes = c > 0 && thick != rising && (if (rising) to > last else to < last)
        if (changes) {
            if (last != from) out += KagiPart(c, from, last, thick)
            thick = rising
            out += KagiPart(c, last, to, thick)
        } else {
            out += KagiPart(c, from, to, thick)
        }
    }
    return out
}

// Hides the x axis and keeps half a column free on both sides, so the panel does not cut the outer strokes.
private fun CartesianScope.columnAxis(columns: Int) {
    xAxis {
        hide()
        if (columns > 0) limits(-0.5, columns - 0.5)
    }
}

/** A Kagi chart: one line that goes up and down with the price and ignores time. [up] colors the thick parts and [down] the thin ones. */
public fun CartesianScope.kagiChart(close: DoubleArray, reversal: Double, up: PlotColor = UP, down: PlotColor = DOWN) {
    val parts = kagi(close, reversal)
    columnAxis(if (parts.isEmpty()) 0 else parts.last().column + 1)
    val starts = parts.indices.filter { it == 0 || parts[it - 1].column != parts[it].column }.toSet()
    for (thick in listOf(false, true)) {
        val shown = parts.withIndex().filter { it.value.isThick == thick }
        if (shown.isEmpty()) continue
        shape(shown, { (i, p) ->
            val x = p.column.toDouble()
            // The first part of a column starts with the short line from the column before it.
            val line = if (i in starts && p.column > 0) doubleArrayOf(x - 1, p.from, x, p.from, x, p.to) else doubleArrayOf(x, p.from, x, p.to)
            PlotShape(emptyList(), listOf(line))
        }) {
            color(if (thick) up else down)
            lineWidth(if (thick) 3.5f else 1.4f)
            describe { "from ${text(it.value.from)} to ${text(it.value.to)}" }
            showInLegend = false
        }
    }
}

/** A column of a point and figure chart: rising or falling through the levels [low] to [high]. A level times the box size is a price. */
public class PointAndFigureColumn(public val isRising: Boolean, public val low: Int, public val high: Int) {
    override fun equals(other: Any?): Boolean = other is PointAndFigureColumn && other.isRising == isRising && other.low == low && other.high == high
    override fun hashCode(): Int = (low * 31 + high) * 2 + if (isRising) 1 else 0
    override fun toString(): String = "PointAndFigureColumn(${if (isRising) "rising" else "falling"}, $low to $high)"
}

/** The columns of a point and figure chart of closing prices. A new column starts when the price moves back by [reversal] boxes. */
public fun pointAndFigure(close: DoubleArray, box: Double, reversal: Int = 3): List<PointAndFigureColumn> {
    require(box > 0 && box.isFinite()) { "the size of a box must be positive, got $box" }
    require(reversal >= 1) { "the reversal must be 1 box or more, got $reversal" }
    val out = ArrayList<PointAndFigureColumn>()
    if (close.isEmpty()) return out
    // A price right on a level counts, also when the division is a little off.
    fun below(price: Double) = floor(price / box + 1e-9).toInt()
    fun above(price: Double) = ceil(price / box - 1e-9).toInt()
    var low = below(close[0])
    var high = low
    var rising: Boolean? = null
    for (price in close) {
        val down = above(price)
        val up = below(price)
        when (rising) {
            null -> if (up > high) { rising = true; high = up } else if (down < low) { rising = false; low = down }
            true -> if (up > high) high = up else if (down <= high - reversal) {
                out += PointAndFigureColumn(true, low, high)
                rising = false; high--; low = down
            }
            false -> if (down < low) low = down else if (up >= low + reversal) {
                out += PointAndFigureColumn(false, low, high)
                rising = true; low++; high = up
            }
        }
    }
    rising?.let { out += PointAndFigureColumn(it, low, high) }
    return out
}

/** A point and figure chart: a column of crosses while the price rises, and a column of circles while it falls. */
public fun CartesianScope.pointAndFigureChart(close: DoubleArray, box: Double, reversal: Int = 3, up: PlotColor = UP, down: PlotColor = DOWN) {
    val columns = pointAndFigure(close, box, reversal)
    columnAxis(columns.size)
    shape(columns.withIndex().toList(), { (i, c) ->
        PlotShape(emptyList(), (c.low..c.high).flatMap { level ->
            val y = level * box
            if (c.isRising) listOf(doubleArrayOf(i - 0.36, y - 0.36 * box, i + 0.36, y + 0.36 * box), doubleArrayOf(i - 0.36, y + 0.36 * box, i + 0.36, y - 0.36 * box))
            else listOf(DoubleArray(50) { k -> val a = (k / 2) * PI / 12; if (k % 2 == 0) i + 0.38 * cos(a) else y + 0.38 * box * sin(a) })
        })
    }) {
        color { if (it.value.isRising) up else down }
        lineWidth(1.6f)
        describe { "${if (it.value.isRising) "up" else "down"} from ${text((if (it.value.isRising) it.value.low else it.value.high) * box)} to ${text((if (it.value.isRising) it.value.high else it.value.low) * box)}" }
        showInLegend = false
    }
}

/** The volume that was traded between two prices. */
public class VolumeLevel(public val from: Double, public val to: Double, public val volume: Double)

/** The volume at each price: the range of [price] in [levels] equal steps, each with the sum of its [volume]. Rows with a missing value are left out. */
public fun volumeProfile(price: DoubleArray, volume: DoubleArray, levels: Int = 24): List<VolumeLevel> {
    require(price.size == volume.size) { "each price needs a volume, got ${price.size} prices and ${volume.size} volumes" }
    require(levels >= 1) { "a volume profile needs 1 level or more, got $levels" }
    val rows = price.indices.filter { price[it].isFinite() && volume[it].isFinite() }
    if (rows.isEmpty()) return emptyList()
    val low = rows.minOf { price[it] }
    val high = rows.maxOf { price[it] }
    // One price alone still gets a level with a height.
    val step = if (high > low) (high - low) / levels else maxOf(abs(low) * 1e-3, 1e-9)
    val sums = DoubleArray(if (high > low) levels else 1)
    for (i in rows) sums[((price[i] - low) / step).toInt().coerceIn(sums.indices)] += volume[i]
    return sums.indices.map { VolumeLevel(low + it * step, low + (it + 1) * step, sums[it]) }
}

/** A volume profile: a bar to the right for the volume at each price. */
public fun CartesianScope.volumeProfileChart(price: DoubleArray, volume: DoubleArray, levels: Int = 24, color: PlotColor = PlotColor.rgb(0x5B8DEF)) {
    shape(volumeProfile(price, volume, levels), { box(0.0, it.from, it.volume, it.to) }) {
        color(color)
        describe { "${text(it.from)} to ${text(it.to)}: volume ${text(it.volume)}" }
        showInLegend = false
    }
}

/** An open order in an order book. */
public class Order(public val price: Double, public val size: Double)

/** The total size of the open orders between the market and [price]. */
public class Depth(public val price: Double, public val total: Double)

/** The depth of one side of an order book, by rising price. For [isBid] the total grows towards low prices, and for asks towards high ones. */
public fun depth(orders: List<Order>, isBid: Boolean): List<Depth> {
    val sorted = orders.filter { it.price.isFinite() && it.size.isFinite() }.sortedBy { if (isBid) -it.price else it.price }
    var total = 0.0
    val out = ArrayList<Depth>()
    for ((i, o) in sorted.withIndex()) {
        total += o.size
        if (i + 1 == sorted.size || sorted[i + 1].price != o.price) out += Depth(o.price, total)
    }
    return if (isBid) out.reversed() else out
}

/** A depth chart: how much can be sold and bought before the price reaches each value. */
public fun CartesianScope.depthChart(bids: List<Order>, asks: List<Order>, bidColor: PlotColor = UP, askColor: PlotColor = DOWN) {
    area(depth(bids, isBid = true), x = { it.price }, y = { it.total }) { name = "Bids"; color(bidColor); curve(Curve.StepBefore); alpha(0.5f) }
    area(depth(asks, isBid = false), x = { it.price }, y = { it.total }) { name = "Asks"; color(askColor); curve(Curve.StepAfter); alpha(0.5f) }
}
