/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.lod.M4
import io.github.yuroyami.kiteplot.lod.MinMaxIndex
import io.github.yuroyami.kiteplot.lod.PointIndex
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.stat.BoxStats

/** What a stat made for a mark that needs more than x and y. */
internal sealed class Shapes {
    /** The numbers of each box, one per row. */
    class Boxes(val boxes: List<BoxStats>) : Shapes()

    /** The numbers of each box, and the y values and densities of each violin, one per row. */
    class Violins(val boxes: List<BoxStats>, val curves: List<Pair<DoubleArray, DoubleArray>>) : Shapes()

    /** The triangles of each row, as x, y pairs in data units, three points per triangle. */
    class Meshes(val meshes: List<DoubleArray>) : Shapes()

    /** The size of a hexagon in x and y, in data units. */
    class Hexagons(val width: Double, val height: Double) : Shapes()
}

/** Which row of a stat holds each of the [data] rows that the stat read, such as the bar of a histogram for each value. */
internal class Holders(private val data: Rows, holderOf: () -> IntArray) {
    /** For each data row, the row that holds it, or -1. */
    private val holders: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION, holderOf)

    private fun idOf(row: Int): String = data.ids?.get(row) ?: data.sourceOf(row).toString()

    /** The ids of the data rows in the rows with the numbers [held]. */
    fun idsIn(held: Set<Int>): Set<String> = holders.indices.filter { holders[it] in held }.mapTo(LinkedHashSet()) { idOf(it) }

    /** Calls [use] with each row that holds a data row with one of [ids]. */
    fun forEachWith(ids: Set<String>, use: (Int) -> Unit) {
        if (ids.isEmpty()) return
        // Row numbers compare as numbers, because a text for each row of a large layer is slow.
        val numbers = if (data.ids == null) ids.mapNotNullTo(HashSet()) { it.toIntOrNull() } else null
        for (row in holders.indices) if (holders[row] >= 0 && (if (numbers != null) data.sourceOf(row) in numbers else idOf(row) in ids)) use(holders[row])
    }
}

/**
 * The rows of one layer. The stages of a build never change rows: a stat or a position returns new ones.
 * Every array that is set holds one value per row, except [extentX] and [extentY].
 */
internal data class Rows(
    val n: Int,
    val x: Values? = null,
    val y: Values? = null,
    /** The lower edge in y units for bars, areas and stacks. Null means zero. */
    val yMin: DoubleArray? = null,
    /** The upper edge in y units for tiles, bands and intervals. */
    val yMax: DoubleArray? = null,
    /** The left and right edge in x units, for bins and tiles. */
    val xStart: DoubleArray? = null,
    val xEnd: DoubleArray? = null,
    /** The far end of a segment. */
    val toX: DoubleArray? = null,
    val toY: DoubleArray? = null,
    /** The open value of a candlestick. */
    val opens: DoubleArray? = null,
    /** Extra values that the x and y domains must cover, such as the edges of a contour grid. */
    val extentX: DoubleArray? = null,
    val extentY: DoubleArray? = null,
    /** The group of each row, from 0, or null when all rows are in group 0. Lines draw one per group, and a stack or a dodge places them in this order. */
    private val groups: IntArray? = null,
    val groupCount: Int = 1,
    /** The raw values of a scaled color channel. */
    val colorKeys: Values? = null,
    /** The raw values of a scaled size channel. */
    val sizeValues: DoubleArray? = null,
    /** The categories of a scaled shape channel. */
    val shapeKeys: Values? = null,
    val labels: Array<String?>? = null,
    /** The id of each row from `key { }`, or null to use the row number. */
    val ids: Array<String>? = null,
    /** The data row that each row came from, or the first data row of its group. Null means row i is data row i. */
    val source: IntArray? = null,
    /** True when each row is one data row, so it keeps the key, the size and the label of that row. */
    val exact: Boolean = true,
    /** For rows that each hold several data rows, such as bars of a count. Null when [exact], and for a curve, which holds none. */
    val holders: Holders? = null,
    /** True when the rows of each group are a path in their own order, not a series sorted by x. */
    val path: Boolean = false,
    val shapes: Shapes? = null,
    /** For a stream: the time of the newest sample shown. */
    val streamNow: Long = 0L,
) {
    /** The rows in x order once a zoom asked for them, or null. */
    var byX: RowsByX? = null
        private set

    /** Sorts the rows by x, once. Null when x or y holds no numbers, or when there are few rows. */
    fun sortedByX(): RowsByX? = byX ?: (if (n < RowsByX.FROM || x?.numbers == null || y?.numbers == null) null else RowsByX(this).also { byX = it })

    /** The data row behind row [i]. */
    fun sourceOf(i: Int): Int = source?.get(i) ?: i

    /** The group of row [i]. */
    fun groupOf(i: Int): Int = groups?.get(i) ?: 0

    // The rows sorted by group and then by x. A missing x comes last, and equal rows keep their order.
    private val order: IntArray by lazy { sortedOrder() }
    private val starts: IntArray by lazy {
        val s = IntArray(groupCount + 1)
        for (i in 0 until n) s[groupOf(i) + 1]++
        for (g in 0 until groupCount) s[g + 1] += s[g]
        s
    }

    /** The rows of group [g], in x order. Rows on a category axis and the rows of a path keep their own order. */
    fun members(g: Int): IntArray = order.copyOfRange(starts[g], starts[g + 1])

    private fun sortedOrder(): IntArray {
        val out = IntArray(n)
        val next = starts.copyOf()
        for (i in 0 until n) out[next[groupOf(i)]++] = i
        val r = x
        if (path || r == null || r.categories != null) return out
        val scratch = IntArray(n)
        val times = r.times
        val numbers = r.numbers
        for (g in 0 until groupCount) {
            if (times != null) {
                mergeSort(out, scratch, starts[g], starts[g + 1]) { a, b -> times[b] != MISSING_TIME && (times[a] == MISSING_TIME || times[b] < times[a]) }
            } else if (numbers != null) {
                mergeSort(out, scratch, starts[g], starts[g + 1]) { a, b -> !numbers[b].isNaN() && (numbers[a].isNaN() || numbers[b] < numbers[a]) }
            }
        }
        return out
    }
}

/** Sorts [a] from [from] to [to] and keeps equal rows in order. [after] is true when its first row belongs after its second. */
private inline fun mergeSort(a: IntArray, scratch: IntArray, from: Int, to: Int, after: (Int, Int) -> Boolean) {
    // Most series arrive sorted, so look first.
    var k0 = from + 1
    while (k0 < to && !after(a[k0 - 1], a[k0])) k0++
    if (k0 >= to) return
    var width = 1
    while (width < to - from) {
        var lo = from
        while (lo < to) {
            val mid = minOf(lo + width, to)
            val hi = minOf(mid + width, to)
            var i = lo
            var j = mid
            for (k in lo until hi) scratch[k] = if (i < mid && (j >= hi || !after(a[i], a[j]))) a[i++] else a[j++]
            lo = hi
        }
        scratch.copyInto(a, from, from, to)
        width *= 2
    }
}

/**
 * The x and y numbers of a large layer in x order, so a view reads only the rows between its edges. The layers that differ in
 * their paint share it.
 */
internal class RowsByX(rows: Rows) {
    val xs: DoubleArray
    val ys: DoubleArray
    val index: MinMaxIndex

    init {
        val x = rows.x!!.numbers!!
        val y = rows.y!!.numbers!!
        val order = IntArray(rows.n) { it }
        mergeSort(order, IntArray(rows.n), 0, rows.n) { a, b -> !x[b].isNaN() && (x[a].isNaN() || x[b] < x[a]) }
        xs = DoubleArray(rows.n) { x[order[it]] }
        ys = DoubleArray(rows.n) { y[order[it]] }
        index = MinMaxIndex(ys)
    }

    /** The first row at [x] or above it, or above it with [isAfter]. A missing x comes last. */
    fun firstAt(x: Double, isAfter: Boolean = false): Int {
        var lo = 0
        var hi = xs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (xs[mid] < x || (isAfter && xs[mid] == x)) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** The rows in the view of [scale], a number axis. */
    fun between(scale: PositionScale): IntRange {
        val a = scale.valueAt(0.0)!!
        val b = scale.valueAt(1.0)!!
        return firstAt(minOf(a, b)) until firstAt(maxOf(a, b), isAfter = true)
    }

    companion object {
        /** Layers with fewer rows are fast enough without it. */
        const val FROM = 100_000
    }
}

/** The colors and sizes of the rows of one layer, set when the color and size scales are trained. */
internal class Paint(
    val colors: IntArray = IntArray(0),
    val seriesColor: PlotColor = PlotColor.Black,
    /** One size for every row, one size per row, or null for the size of the theme. */
    val sizes: FloatArray? = null,
    /** The color of each grid cell of a raster, row 0 at the lowest y. */
    val pixels: IntArray? = null,
    /** One marker shape per row, or null when all rows have the shape of the layer. */
    val shapes: List<MarkerShape>? = null,
)

/** One layer of a built plot: its rows, how it places groups, and its paint. */
internal class BuiltLayer(
    val spec: LayerSpec,
    val index: Int,
    val rows: Rows,
    /** How the layer places its groups. It can differ from the spec: a histogram with groups stacks by default. */
    val position: PositionSpec = spec.position,
    /** The rows before they were stacked, or null when they are not stacked. */
    private val unstacked: Rows? = null,
    val paint: Paint = Paint(),
) {
    val n: Int get() = rows.n
    val x: Values? get() = rows.x
    val y: Values? get() = rows.y
    val yMin: DoubleArray? get() = rows.yMin
    val yMax: DoubleArray? get() = rows.yMax
    val xStart: DoubleArray? get() = rows.xStart
    val xEnd: DoubleArray? get() = rows.xEnd
    val toX: DoubleArray? get() = rows.toX
    val toY: DoubleArray? get() = rows.toY
    val opens: DoubleArray? get() = rows.opens
    val extentX: DoubleArray? get() = rows.extentX
    val extentY: DoubleArray? get() = rows.extentY
    val groupCount: Int get() = rows.groupCount
    val colorKeys: Values? get() = rows.colorKeys
    val labels: Array<String?>? get() = rows.labels
    val ids: Array<String>? get() = rows.ids
    val path: Boolean get() = rows.path
    val streamNow: Long get() = rows.streamNow
    val boxes: List<BoxStats>? get() = (rows.shapes as? Shapes.Boxes)?.boxes ?: (rows.shapes as? Shapes.Violins)?.boxes
    val violins: List<Pair<DoubleArray, DoubleArray>>? get() = (rows.shapes as? Shapes.Violins)?.curves
    val meshes: List<DoubleArray>? get() = (rows.shapes as? Shapes.Meshes)?.meshes
    val hexagons: Shapes.Hexagons? get() = rows.shapes as? Shapes.Hexagons
    val colors: IntArray get() = paint.colors
    val sizes: FloatArray? get() = paint.sizes
    val seriesColor: PlotColor get() = paint.seriesColor
    val rasterPixels: IntArray? get() = paint.pixels

    fun with(rows: Rows = this.rows, position: PositionSpec = this.position, unstacked: Rows? = this.unstacked, paint: Paint = this.paint): BuiltLayer =
        BuiltLayer(spec, index, rows, position, unstacked, paint)

    /** True when the shape of the layer grows from zero, so its axis starts there. */
    val fromZero: Boolean get() = spec.shape.fromZero || spec.custom?.includesZero == true || spec.stat is StatSpec.Density

    /** The key of row [i]: its own id, else the number of its data row, else its number among the rows of a stat. */
    fun markKey(i: Int): MarkKey = MarkKey(spec.name, ids?.getOrNull(i) ?: (if (rows.exact) rows.sourceOf(i) else i).toString())

    /** The color of row [i]. */
    fun colorOf(i: Int): PlotColor = if (i < colors.size) PlotColor(colors[i]) else seriesColor

    /** The marker shape of row [i]. */
    fun shapeOf(i: Int): MarkerShape = paint.shapes?.get(i) ?: markerShape

    /** The one marker shape of the layer. */
    val markerShape: MarkerShape get() = (spec.channels[Aes.Shape] as? ChannelSpec.Constant)?.value as? MarkerShape ?: MarkerShape.Circle

    /** Whether row [i] belongs to a series in [hidden]: the layer itself, or its color or shape level. */
    fun isHidden(i: Int, hidden: Set<String>): Boolean =
        hidden.isNotEmpty() && (spec.name in hidden || colorKeys?.categories?.get(i)?.let { it in hidden } == true ||
            rows.shapeKeys?.categories?.get(i)?.let { it in hidden } == true)

    private var closed: Pair<Set<String>, BuiltLayer>? = null

    /** This layer with its stacks closed up over the series in [hidden]. Other layers stay as they are. */
    fun closedOver(hidden: Set<String>): BuiltLayer {
        val base = unstacked ?: return this
        val stack = position as? PositionSpec.Stack ?: return this
        val levels = colorKeys?.categories ?: return this
        if (hidden.isEmpty() || levels.none { it in hidden }) return this
        closed?.let { (key, layer) -> if (key == hidden) return layer }
        return with(rows = Positions.stack(base, stack) { isHidden(it, hidden) }).also { closed = hidden to it }
    }

    private var dimmed: Triple<Set<MarkKey>, Float, BuiltLayer>? = null
    /** The ids of the data rows behind the marks of this layer with the ids [marks]. A fitted curve and a grid have none. */
    fun dataIds(marks: Set<String>): Set<String> = when {
        spec.raster?.grid != null -> emptySet()
        ids != null || rows.exact -> marks
        else -> rows.holders?.idsIn(marks.mapNotNullTo(HashSet()) { it.toIntOrNull() }).orEmpty()
    }

    private var highlighted: Triple<String, Float, BuiltLayer>? = null

    /** This layer with the rows of every series but [series] at [alpha] of their opacity. */
    fun highlighting(series: String, alpha: Float): BuiltLayer {
        if (n == 0 || spec.shape.isRule || spec.raster?.grid != null) return this
        highlighted?.let { (name, share, layer) -> if (name == series && share == alpha) return layer }
        val one = setOf(series)
        return faded(alpha) { isHidden(it, one) }.also { highlighted = Triple(series, alpha, it) }
    }

    private fun faded(alpha: Float, isLit: (Int) -> Boolean): BuiltLayer {
        val colors = IntArray(n) { i -> colorOf(i).let { if (isLit(i)) it else it.withAlpha(alpha * it.alpha / 255f) }.argb }
        return with(paint = Paint(colors, paint.seriesColor, paint.sizes, paint.pixels, paint.shapes))
    }

    /**
     * This layer with the rows outside of [selection] at [alpha] of their opacity. A line or an area has one color for each group, so
     * it stays when one of its rows is selected. A bar of a histogram stays when it holds a selected data row. Reference lines, functions
     * and grids have no rows to select, and stay. So does a fitted curve when the selection is one that plots share.
     */
    fun dimmedOutside(selection: Set<MarkKey>, alpha: Float): BuiltLayer {
        if (selection.isEmpty() || n == 0 || spec.shape.isRule || spec.mark == MarkKind.Function || spec.raster?.grid != null) return this
        dimmed?.let { (keys, share, layer) -> if (keys == selection && share == alpha) return layer }
        // The row numbers of a stat are its own, so they do not name rows of other layers.
        val sharesRows = ids != null || rows.exact
        if (!sharesRows && rows.holders == null && selection.all { it.series == MarkKey.ANY_SERIES }) return this
        val wanted = selection.filter { it.series == spec.name || (sharesRows && it.series == MarkKey.ANY_SERIES) }.mapTo(HashSet()) { it.id }
        // Row numbers compare as numbers, because a text for each row of a large layer is slow.
        val names = ids
        val numbers = if (names == null) wanted.mapNotNullTo(HashSet()) { it.toIntOrNull() } else null
        val lit = BooleanArray(n) { i -> if (names != null) names.getOrNull(i) in wanted else (if (rows.exact) rows.sourceOf(i) else i) in numbers!! }
        if (!sharesRows) rows.holders?.forEachWith(selection.filter { it.series == MarkKey.ANY_SERIES }.mapTo(HashSet()) { it.id }) { lit[it] = true }
        if (spec.shape.colorsByGroup) for (g in 0 until groupCount) {
            val rows = rows.members(g)
            if (rows.any { lit[it] }) for (i in rows) lit[i] = true
        }
        return faded(alpha) { lit[it] }.also { dimmed = Triple(selection, alpha, it) }
    }

    /**
     * How many groups sit side by side at one x. It is 1 when each x holds one group, as when the color repeats
     * the category, so those marks stay centered.
     */
    val slots: Int by lazy { if (position is PositionSpec.Dodge) Positions.slots(rows) else 1 }

    /** The min and max pyramid over y for long lines. Null when y is not a number. */
    val lodIndex: MinMaxIndex? get() = madeIndex ?: y?.numbers?.let { v -> Steps.now { MinMaxIndex.of(v, it) } }?.also { madeIndex = it }
    private var madeIndex: MinMaxIndex? = null

    /** Makes in small steps what a long line needs for its first scene. */
    suspend fun prepare(steps: Steps) {
        if (n <= M4.THRESHOLD) return
        val v = y?.numbers ?: return
        if (isSorted(steps).also { sorted = it }) madeIndex = MinMaxIndex.of(v, steps)
    }

    /** A spatial index over x and y in data units, for hover on large scatters. Null for category axes. */
    val pointIndex: PointIndex? by lazy {
        val xs = x?.plainNumbers()
        val ys = y?.plainNumbers()
        if (xs == null || ys == null) null else PointIndex(xs, ys)
    }

    /** Whether x never decreases and has no missing value. */
    val sortedX: Boolean get() = sorted ?: Steps.now { isSorted(it) }.also { sorted = it }
    private var sorted: Boolean? = null

    private suspend fun isSorted(steps: Steps): Boolean {
        val v = x?.numbers
        val t = x?.times
        if (v == null && t == null) return false
        // Each step looks at the pairs that end in it.
        var i = 0
        while (i < n) {
            val end = minOf(n, i + Steps.CHUNK)
            if (v != null) for (k in i until end) if (v[k].isNaN() || (k > 0 && v[k] < v[k - 1])) return false
            if (t != null) for (k in i until end) if (t[k] == MISSING_TIME || (k > 0 && t[k] < t[k - 1])) return false
            i = end
            steps.next()
        }
        return true
    }
}
