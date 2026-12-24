/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.BinCut
import io.github.yuroyami.kiteplot.BinOutput
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.SmoothMethod
import io.github.yuroyami.kiteplot.Stat
import io.github.yuroyami.kiteplot.StatResult
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.SummaryInterval
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.stat.Bins
import io.github.yuroyami.kiteplot.stat.BoxStats
import io.github.yuroyami.kiteplot.stat.Contours
import io.github.yuroyami.kiteplot.stat.Distribution
import io.github.yuroyami.kiteplot.stat.FunctionSampler
import io.github.yuroyami.kiteplot.stat.Kde
import io.github.yuroyami.kiteplot.stat.Kde2d
import io.github.yuroyami.kiteplot.stat.LinearFit
import io.github.yuroyami.kiteplot.stat.Loess
import io.github.yuroyami.kiteplot.stat.Normal
import io.github.yuroyami.kiteplot.stat.PolyFit
import io.github.yuroyami.kiteplot.stat.Resample
import io.github.yuroyami.kiteplot.stat.StudentT
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sqrt
import kotlinx.datetime.TimeZone

/**
 * Runs the stat of a layer: rows in, new rows out.
 *
 * A stat that works on one group at a time is a [Stat], the same contract that users write against. The others
 * need all rows at once, such as a histogram, whose groups share their bins.
 */
internal object Stats {
    /** The rows of [layer] after its stat. [zone] is the time zone of the x axis. */
    fun apply(layer: BuiltLayer, zone: TimeZone): Rows {
        val spec = layer.spec
        val byCategory = spec.stat is StatSpec.Count || spec.stat is StatSpec.Summary || spec.stat is StatSpec.Box || spec.stat is StatSpec.Violin
        val rows = if (byCategory) layer.rows.copy(x = layer.rows.x?.asCategories(zone)) else layer.rows
        val out = when (val stat = spec.stat) {
            StatSpec.Identity, is StatSpec.Sample -> rows
            StatSpec.InOrder -> rows.copy(path = true)
            is StatSpec.Bin -> bin(rows, stat)
            StatSpec.Count -> count(rows)
            is StatSpec.TopN -> topN(rows, stat)
            is StatSpec.Summary -> summary(rows, stat)
            is StatSpec.Box -> box(rows, stat.whisker)
            is StatSpec.Hex -> hex(rows, stat)
            is StatSpec.Bin2D -> bin2d(rows, stat)
            is StatSpec.Contour -> contour(rows, stat)
            is StatSpec.Density2d -> density2d(rows, stat)
            is StatSpec.Density -> perGroup(spec, rows, density(stat))
            is StatSpec.Violin -> violin(rows, stat)
            StatSpec.Ecdf -> perGroup(spec, rows, Ecdf)
            is StatSpec.Smooth -> perGroup(spec, rows, smooth(stat))
            is StatSpec.Qq -> perGroup(spec, rows, qq(stat))
            is StatSpec.Resample -> perGroup(spec, rows, resample(stat, zone), gaps = true)
            is StatSpec.Rolling -> perGroup(spec, rows, rolling(stat.window), gaps = true)
            StatSpec.Cumulative -> perGroup(spec, rows, Cumulative, gaps = true)
            is StatSpec.Rebase -> perGroup(spec, rows, rebase(stat.base), gaps = true)
            is StatSpec.Custom -> perGroup(spec, rows, stat.stat)
        }
        if (!out.exact) {
            val call = if (spec.channels[Aes.Size] is ChannelSpec.Scaled) "sizeBy" else if (spec.channels[Aes.Shape] is ChannelSpec.Scaled && !spec.shape.colorsByGroup) "shapeBy" else null
            if (call != null) throw PlotSpecException("the layer '${spec.name}' has a stat that makes its own rows, so $call has no data row to read. Remove $call or the stat.")
        }
        return out
    }

    // The group contract.

    /**
     * Runs [stat] on each group, on rows sorted by x. Rows with a missing x or y are left out, unless [gaps] is
     * true: then only a missing x is left out, and the stat sees a missing y as NaN. A channel that the layer does
     * not have arrives as an empty array.
     */
    private fun perGroup(spec: LayerSpec, rows: Rows, stat: Stat, gaps: Boolean = false): Rows {
        val x = rows.x
        val y = rows.y?.let { it.numbers ?: throw PlotSpecException("the stat '${stat.name}' needs numbers on y, and the layer '${spec.name}' has none.") }
        // Categories have no number, so a stat that keeps its rows counts them in row order.
        val inOrder = x?.kind == ScaleKind.Category
        if (inOrder && !gaps) throw PlotSpecException("the stat '${stat.name}' needs numbers or times on x, and the layer '${spec.name}' has categories.")
        val parts = ArrayList<Part>()
        for (g in 0 until rows.groupCount) {
            val members = rows.members(g).filter { i -> (x == null || x.isValid(i)) && (gaps || y == null || y[i].isFinite()) }.toIntArray()
            if (members.isEmpty()) continue
            val xs = if (x == null) NONE else if (inOrder) DoubleArray(members.size) { it.toDouble() } else DoubleArray(members.size) { x.plain(members[it]) }
            val ys = if (y == null) NONE else DoubleArray(members.size) { y[members[it]] }
            val result = stat.compute(xs, ys)
            result.source?.forEach {
                if (it !in members.indices) throw PlotSpecException("the stat '${stat.name}' named row $it as a source, and its group has ${members.size} rows.")
            }
            if (result.x.isNotEmpty()) parts += Part(g, members, xs, result)
        }
        val n = parts.sumOf { it.result.x.size }
        val exact = parts.all { it.result.source != null }
        val from = IntArray(n)
        val groups = IntArray(n)
        val outY = DoubleArray(n)
        val outX = if (x?.numbers != null || x == null) DoubleArray(n) else null
        val outT = if (x?.times != null) LongArray(n) else null
        val lower = if (parts.any { it.result.yMin != null }) DoubleArray(n) { Double.NaN } else null
        val upper = if (parts.any { it.result.yMax != null }) DoubleArray(n) { Double.NaN } else null
        var at = 0
        for (p in parts) {
            val r = p.result
            for (k in r.x.indices) {
                val source = r.source?.get(k) ?: 0
                val row = p.members[source]
                from[at] = row
                groups[at] = p.group
                outY[at] = r.y[k]
                outX?.set(at, r.x[k])
                // A time that the stat did not move keeps its exact value.
                outT?.set(at, if (r.source != null && r.x[k] == p.xs[source]) x!!.times!![row] else timeOf(r.x[k], x!!.unit))
                r.yMin?.let { lower!![at] = it[k] }
                r.yMax?.let { upper!![at] = it[k] }
                at++
            }
        }
        return Rows(
            n = n,
            x = outX?.let { Values(it) } ?: outT?.let { Values(it, x!!.unit) } ?: x!!.pick(from),
            y = Values(outY),
            yMin = lower ?: rows.yMin?.takeIf { exact }?.let { v -> DoubleArray(n) { v[from[it]] } },
            yMax = upper ?: rows.yMax?.takeIf { exact }?.let { v -> DoubleArray(n) { v[from[it]] } },
            groups = groups,
            groupCount = rows.groupCount,
            colorKeys = rows.colorKeys?.takeIf { exact || it.kind == ScaleKind.Category }?.pick(from),
            sizeValues = rows.sizeValues?.takeIf { exact }?.let { v -> DoubleArray(n) { v[from[it]] } },
            shapeKeys = rows.shapeKeys?.takeIf { exact || spec.shape.colorsByGroup }?.pick(from),
            labels = rows.labels?.takeIf { exact }?.let { v -> Array(n) { v[from[it]] } },
            ids = rows.ids?.takeIf { exact }?.let { v -> Array(n) { v[from[it]] } },
            source = from,
            exact = exact,
            path = rows.path,
        )
    }

    private class Part(val group: Int, val members: IntArray, val xs: DoubleArray, val result: StatResult)

    private val NONE = DoubleArray(0)
    private val NOTHING = StatResult(NONE, NONE)

    // Group stats.

    // From 3 bandwidths below the smallest value to 3 above the largest.
    private fun density(spec: StatSpec.Density) = Stat("density") { x, _ ->
        val kde = Kde(x, spec.bandwidth)
        val (px, py) = kde.sample(kde.min - 3 * kde.bandwidth, kde.max + 3 * kde.bandwidth, spec.points)
        StatResult(px, py)
    }

    // Starts at (smallest value, 0) and steps up by 1/n at each value.
    private val Ecdf = Stat("ecdf") { x, _ ->
        val n = x.size
        StatResult(DoubleArray(n + 1) { x[maxOf(0, it - 1)] }, DoubleArray(n + 1) { it.toDouble() / n })
    }

    // A fitted line over the x range of the group. A group that the fit cannot use is left out.
    private fun smooth(spec: StatSpec.Smooth) = Stat("smooth") { x, y ->
        val n = x.size
        if (n < 3 || x.first() == x.last()) return@Stat NOTHING
        val at: (Double) -> Double
        val band: (Double, Double) -> Pair<Double, Double>?
        when (spec.method) {
            SmoothMethod.Linear -> LinearFit(x, y).let { fit -> at = fit::at; band = fit::band }
            SmoothMethod.Polynomial -> {
                // A group too small for the degree, with its band, is left out.
                if (n < spec.degree + 2 || x.distinct().size < spec.degree + 1) return@Stat NOTHING
                PolyFit(x, y, spec.degree).let { fit -> at = fit::at; band = fit::band }
            }
            SmoothMethod.Loess -> {
                val window = floor(n * spec.span).toInt()
                if (window < 2) return@Stat NOTHING
                // A window too small for a quadratic falls back to a local line.
                Loess(x, y, spec.span, if (window >= 3) 2 else 1).let { fit -> at = fit::at; band = fit::band }
            }
        }
        val xs = DoubleArray(spec.points) { x.first() + (x.last() - x.first()) * it / (spec.points - 1) }
        val bands = spec.level?.let { level -> xs.map { band(it, level) } }
        StatResult(
            xs, DoubleArray(xs.size) { at(xs[it]) },
            yMin = bands?.let { b -> DoubleArray(xs.size) { b[it]?.first ?: Double.NaN } },
            yMax = bands?.let { b -> DoubleArray(xs.size) { b[it]?.second ?: Double.NaN } },
        )
    }

    // The points of a group, or two points of its quartile line at the smallest and largest normal quantile.
    private fun qq(spec: StatSpec.Qq) = Stat("qq") { _, y ->
        val n = y.size
        if (n < 2) return@Stat NOTHING
        val order = y.indices.sortedBy { y[it] }.toIntArray()
        val sorted = DoubleArray(n) { y[order[it]] }
        val a = if (n <= 10) 3.0 / 8 else 0.5
        val theory = DoubleArray(n) { Normal.quantile((it + 1 - a) / (n + 1 - 2 * a)) }
        if (!spec.line) return@Stat StatResult(theory, sorted, source = order)
        val y1 = Distribution.quantileOfSorted(sorted, 0.25)
        val y2 = Distribution.quantileOfSorted(sorted, 0.75)
        val slope = (y2 - y1) / (Normal.quantile(0.75) - Normal.quantile(0.25))
        val start = y1 - slope * Normal.quantile(0.25)
        val ends = doubleArrayOf(theory.first(), theory.last())
        StatResult(ends, DoubleArray(2) { start + slope * ends[it] })
    }

    // One row for each time bucket that has rows, at the start of the bucket.
    private fun resample(spec: StatSpec.Resample, zone: TimeZone) = Stat("resample") { x, y ->
        val starts = LongArray(x.size) { Resample.bucketStart(floor(x[it]).toLong(), spec.step, zone) }
        val heads = starts.indices.filter { it == 0 || starts[it] != starts[it - 1] }
        StatResult(
            DoubleArray(heads.size) { starts[heads[it]].toDouble() },
            DoubleArray(heads.size) { Resample.aggregate(y.copyOfRange(heads[it], if (it + 1 < heads.size) heads[it + 1] else y.size), spec.how) },
        )
    }

    // Each y becomes the mean of the window that ends at its row.
    private fun rolling(window: Int) = Stat("rolling mean") { x, y ->
        var sum = 0.0
        var finite = 0
        val out = DoubleArray(y.size) { k ->
            if (y[k].isFinite()) { sum += y[k]; finite++ }
            if (k >= window && y[k - window].isFinite()) { sum -= y[k - window]; finite-- }
            if (k >= window - 1 && finite > 0) sum / finite else Double.NaN
        }
        StatResult(x, out, source = IntArray(x.size) { it })
    }

    private val Cumulative = Stat("cumulative") { x, y ->
        var sum = 0.0
        StatResult(x, DoubleArray(y.size) { if (y[it].isFinite()) sum += y[it]; sum }, source = IntArray(x.size) { it })
    }

    private fun rebase(base: Double) = Stat("normalized") { x, y ->
        val first = y.firstOrNull { it.isFinite() } ?: Double.NaN
        StatResult(x, DoubleArray(y.size) { if (first != 0.0) y[it] / first * base else Double.NaN }, source = IntArray(x.size) { it })
    }

    // Stats over categories.

    /** The rows of one group at one place on the x axis. */
    private class Cell(val place: String, val group: Int, val members: IntArray)

    // The cells that have rows: the places in the order of the axis, and the groups of each in group order.
    private fun cells(rows: Rows): List<Cell> {
        val x = rows.x ?: return emptyList()
        val byPlace = LinkedHashMap<String, Array<ArrayList<Int>?>>()
        for (i in 0 until rows.n) {
            val place = x.categories!![i] ?: continue
            val groups = byPlace.getOrPut(place) { arrayOfNulls(rows.groupCount) }
            (groups[rows.groupOf(i)] ?: ArrayList<Int>().also { groups[rows.groupOf(i)] = it }) += i
        }
        val places = x.order?.filter { it in byPlace } ?: byPlace.keys
        return places.flatMap { place ->
            byPlace.getValue(place).withIndex().mapNotNull { (g, list) -> list?.let { Cell(place, g, it.toIntArray()) } }
        }
    }

    // One row for each cell, with its category, its group and the color level of the group.
    private fun Rows.perCell(cells: List<Cell>, y: DoubleArray, yMin: DoubleArray? = null, yMax: DoubleArray? = null, shapes: Shapes? = null): Rows {
        val first = IntArray(cells.size) { cells[it].members[0] }
        return Rows(
            n = cells.size, x = Values(Array(cells.size) { cells[it].place }, x?.order, x?.ranks), y = Values(y), yMin = yMin, yMax = yMax,
            groups = IntArray(cells.size) { cells[it].group }, groupCount = groupCount,
            colorKeys = colorKeys?.takeIf { it.kind == ScaleKind.Category }?.pick(first), source = first, exact = false, shapes = shapes,
            holders = Holders(this) { holderOf(n) { hold -> cells.forEachIndexed { k, cell -> cell.members.forEach { hold[it] = k } } } },
        )
    }

    // For each of [n] data rows the row that holds it, as [fill] sets it, or -1.
    private inline fun holderOf(n: Int, fill: (IntArray) -> Unit): IntArray = IntArray(n) { -1 }.also(fill)

    private fun count(rows: Rows): Rows {
        val cells = cells(rows)
        return rows.perCell(cells, DoubleArray(cells.size) { cells[it].members.size.toDouble() })
    }

    // The center as y and the interval as yMin and yMax. One value gives no interval.
    private fun summary(rows: Rows, spec: StatSpec.Summary): Rows {
        val y = rows.y?.numbers ?: return rows
        val cells = cells(rows).filter { cell -> cell.members.any { y[it].isFinite() } }
        val mid = DoubleArray(cells.size)
        val lo = DoubleArray(cells.size) { Double.NaN }
        val hi = DoubleArray(cells.size) { Double.NaN }
        for ((k, cell) in cells.withIndex()) {
            val v = cell.members.map { y[it] }.filter { it.isFinite() }.toDoubleArray()
            if (spec.interval == SummaryInterval.Quartiles) {
                val b = Distribution.box(v)
                mid[k] = b.median; lo[k] = b.q1; hi[k] = b.q3
                continue
            }
            val mean = v.average()
            mid[k] = mean
            if (v.size < 2) continue
            val sd = sqrt(v.sumOf { (it - mean) * (it - mean) } / (v.size - 1))
            val half = when (spec.interval) {
                SummaryInterval.ConfidenceInterval -> StudentT.quantile(0.975, (v.size - 1).toDouble()) * sd / sqrt(v.size.toDouble())
                SummaryInterval.StandardError -> sd / sqrt(v.size.toDouble())
                SummaryInterval.StandardDeviation -> sd
                SummaryInterval.Quartiles -> 0.0
            }
            lo[k] = mean - half; hi[k] = mean + half
        }
        return rows.perCell(cells, mid, lo, hi)
    }

    private fun box(rows: Rows, whisker: Double, shapes: (List<Cell>, List<BoxStats>) -> Shapes = { _, b -> Shapes.Boxes(b) }): Rows {
        val y = rows.y?.numbers ?: return rows
        val cells = cells(rows)
        val boxes = cells.map { cell -> Distribution.box(DoubleArray(cell.members.size) { y[cell.members[it]] }, whisker) }
        // The y range covers the whiskers and the outliers.
        return rows.perCell(
            cells,
            y = DoubleArray(cells.size) { maxOf(boxes[it].high, boxes[it].outliers.maxOrNull() ?: Double.NEGATIVE_INFINITY) },
            yMin = DoubleArray(cells.size) { minOf(boxes[it].low, boxes[it].outliers.minOrNull() ?: Double.POSITIVE_INFINITY) },
            shapes = shapes(cells, boxes),
        )
    }

    // A box for each violin, plus a density cut to the range of its values.
    private fun violin(rows: Rows, spec: StatSpec.Violin): Rows {
        val y = rows.y?.numbers ?: return rows
        return box(rows, 1.5) { cells, boxes ->
            Shapes.Violins(boxes, cells.map { cell ->
                val v = cell.members.map { y[it] }.filter { it.isFinite() }.toDoubleArray()
                if (v.size < 2 || v.min() == v.max()) NONE to NONE else Kde(v, spec.bandwidth).let { it.sample(it.min, it.max, 64) }
            })
        }
    }

    // One row per color level, in the order of the levels, with the merged rest last.
    private fun topN(rows: Rows, spec: StatSpec.TopN): Rows {
        val levels = rows.colorKeys?.categories ?: return rows
        val y = rows.y?.numbers ?: return rows
        val sums = LinkedHashMap<String, Double>()
        val firstRow = HashMap<String, Int>()
        for (i in 0 until rows.n) {
            val key = levels[i] ?: continue
            if (!y[i].isFinite()) continue
            sums[key] = (sums[key] ?: 0.0) + y[i]
            if (key !in firstRow) firstRow[key] = i
        }
        val all = rows.colorKeys.order?.filter { it in sums } ?: sums.keys.toList()
        val kept = if (all.size <= spec.max) all else all.sortedByDescending { sums.getValue(it) }.take(spec.max - 1).toSet().let { keep -> all.filter { it in keep } }
        val rest = all.filterNot { it in kept }
        val keys = if (rest.isEmpty()) kept else kept + spec.other
        val values = if (rest.isEmpty()) kept.map { sums.getValue(it) } else kept.map { sums.getValue(it) } + rest.sumOf { sums.getValue(it) }
        val k = keys.size
        return Rows(
            n = k, x = Values(Array(k) { "" }), y = Values(values.toDoubleArray()), groups = IntArray(k) { it }, groupCount = maxOf(1, k),
            colorKeys = Values(keys.toTypedArray(), order = keys), source = IntArray(k) { firstRow[keys[it]] ?: firstRow.getValue(rest.first()) }, exact = false,
            holders = Holders(rows) {
                val places = keys.withIndex().associate { (k, key) -> key to k }
                IntArray(rows.n) { i -> levels[i]?.takeIf { y[i].isFinite() }?.let { if (it in kept) places[it] else k - 1 } ?: -1 }
            },
        )
    }

    // Bins and grids.

    /** The groups of a histogram share their bins, so they can stack. A share or a density is of all rows together. */
    private fun bin(rows: Rows, spec: StatSpec.Bin): Rows {
        val values = rows.x?.numbers ?: return rows
        val all = when (val cut = spec.cut) {
            is BinCut.Count -> Bins.compute(values, cut.bins)
            is BinCut.Width -> Bins.ofWidth(values, cut.width)
            is BinCut.Edges -> Bins.compute(values, cut.edges.toDoubleArray())
            is BinCut.Rule -> Bins.compute(values, cut.rule)
            BinCut.Auto -> if (Bins.allIntegers(values)) Bins.integers(values) else Bins.compute(values)
        }
        val edges = all.edges
        val bins = all.binCount
        val total = all.counts.sum().toDouble()
        val byGroup = (0 until rows.groupCount).map { g ->
            if (rows.groupCount == 1) all.counts else Bins.count(DoubleArray(rows.members(g).size).also { v -> rows.members(g).forEachIndexed { k, i -> v[k] = values[i] } }, edges)
        }
        val n = bins * rows.groupCount
        val ys = DoubleArray(n)
        for (g in 0 until rows.groupCount) {
            var running = 0.0
            for (b in 0 until bins) {
                val c = byGroup[g][b].toDouble()
                running += c
                val seen = if (spec.cumulative) running else c
                ys[g * bins + b] = when {
                    spec.output == BinOutput.Count -> seen
                    total == 0.0 -> 0.0
                    // The area up to a bin is the share of the values up to it, so a running density is a share.
                    spec.output == BinOutput.Probability || spec.cumulative -> seen / total
                    else -> seen / total / (edges[b + 1] - edges[b])
                }
            }
        }
        val first = IntArray(n) { rows.members(it / bins).firstOrNull() ?: 0 }
        return Rows(
            n = n,
            x = Values(DoubleArray(n) { (edges[it % bins] + edges[it % bins + 1]) / 2 }), y = Values(ys, whole = spec.output == BinOutput.Count),
            xStart = DoubleArray(n) { edges[it % bins] }, xEnd = DoubleArray(n) { edges[it % bins + 1] },
            groups = IntArray(n) { it / bins }, groupCount = rows.groupCount,
            colorKeys = rows.colorKeys?.takeIf { it.kind == ScaleKind.Category && rows.n > 0 }?.pick(first), source = first, exact = false,
            // A bar of a running total also stands for every bar before it, so it names no rows.
            holders = if (spec.cumulative) null else Holders(rows) {
                IntArray(rows.n) { i -> Bins.binOf(values[i], edges).let { if (it < 0) -1 else rows.groupOf(i) * bins + it } }
            },
        )
    }

    /** The finite range of both channels, never empty in either direction. Null with no finite row. */
    private class Plane(val rows: List<Int>, x: DoubleArray, y: DoubleArray) {
        val x0: Double
        val x1: Double
        val y0: Double
        val y1: Double

        init {
            val a = rows.minOf { x[it] }; val b = rows.maxOf { x[it] }
            val c = rows.minOf { y[it] }; val d = rows.maxOf { y[it] }
            x0 = if (a == b) a - 0.5 else a
            x1 = if (a == b) b + 0.5 else b
            y0 = if (c == d) c - 0.5 else c
            y1 = if (c == d) d + 0.5 else d
        }
    }

    private fun plane(x: DoubleArray, y: DoubleArray): Plane? = x.indices.filter { x[it].isFinite() && y[it].isFinite() }.takeIf { it.isNotEmpty() }?.let { Plane(it, x, y) }

    private val EMPTY = Rows(0, exact = false)

    // Two offset lattices of centers. A row goes to the nearer center, with the metric dx² + 3dy² in cell units.
    private fun hex(rows: Rows, spec: StatSpec.Hex): Rows {
        val xv = rows.x?.numbers ?: return rows
        val yv = rows.y?.numbers ?: return rows
        val p = plane(xv, yv) ?: return EMPTY
        val nx = spec.bins
        val ny = maxOf(1, round(nx / sqrt(3.0)).toInt())
        val sx = (p.x1 - p.x0) / nx
        val sy = (p.y1 - p.y0) / ny
        val counts = LinkedHashMap<Long, Int>()
        val cellOf = LongArray(p.rows.size)
        for ((at, i) in p.rows.withIndex()) {
            val u = (xv[i] - p.x0) / sx
            val v = (yv[i] - p.y0) / sy
            val i1 = round(u); val j1 = round(v)
            val i2 = floor(u) + 0.5; val j2 = floor(v) + 0.5
            val d1 = (u - i1) * (u - i1) + 3 * (v - j1) * (v - j1)
            val d2 = (u - i2) * (u - i2) + 3 * (v - j2) * (v - j2)
            // Centers stored doubled, so half steps stay whole numbers.
            val (ci, cj) = if (d1 <= d2) (2 * i1).toLong() to (2 * j1).toLong() else (2 * i2).toLong() to (2 * j2).toLong()
            val key = (ci shl 32) or (cj and 0xffffffffL)
            counts[key] = (counts[key] ?: 0) + 1
            cellOf[at] = key
        }
        val keys = counts.keys.toList()
        val k = keys.size
        return Rows(
            n = k,
            x = Values(DoubleArray(k) { p.x0 + (keys[it] shr 32).toDouble() / 2 * sx }),
            y = Values(DoubleArray(k) { p.y0 + (keys[it] and 0xffffffffL).toInt().toDouble() / 2 * sy }),
            // The hexagons reach past the outer centers.
            extentX = doubleArrayOf(p.x0 - sx / 2, p.x1 + sx / 2), extentY = doubleArrayOf(p.y0 - sy / 3, p.y1 + sy / 3),
            colorKeys = Values(DoubleArray(k) { counts.getValue(keys[it]).toDouble() }, whole = true), exact = false, shapes = Shapes.Hexagons(sx, sy),
            holders = Holders(rows) {
                val places = keys.withIndex().associate { (at, key) -> key to at }
                holderOf(rows.n) { hold -> p.rows.forEachIndexed { at, i -> hold[i] = places.getValue(cellOf[at]) } }
            },
        )
    }

    // One row per cell with at least one row in it. Empty cells stay blank.
    private fun bin2d(rows: Rows, spec: StatSpec.Bin2D): Rows {
        val xv = rows.x?.numbers ?: return rows
        val yv = rows.y?.numbers ?: return rows
        val p = plane(xv, yv) ?: return EMPTY
        val nx = spec.binsX; val ny = spec.binsY
        val counts = IntArray(nx * ny)
        // The top edge belongs to the last cell.
        fun cellOf(i: Int): Int {
            val cx = ((xv[i] - p.x0) / (p.x1 - p.x0) * nx).toInt().coerceAtMost(nx - 1)
            val cy = ((yv[i] - p.y0) / (p.y1 - p.y0) * ny).toInt().coerceAtMost(ny - 1)
            return cy * nx + cx
        }
        for (i in p.rows) counts[cellOf(i)]++
        val cells = counts.indices.filter { counts[it] > 0 }
        val k = cells.size
        val wx = (p.x1 - p.x0) / nx; val wy = (p.y1 - p.y0) / ny
        return Rows(
            n = k,
            x = Values(DoubleArray(k) { p.x0 + (cells[it] % nx + 0.5) * wx }), y = Values(DoubleArray(k) { p.y0 + (cells[it] / nx + 0.5) * wy }),
            xStart = DoubleArray(k) { p.x0 + (cells[it] % nx) * wx }, xEnd = DoubleArray(k) { p.x0 + (cells[it] % nx + 1) * wx },
            yMin = DoubleArray(k) { p.y0 + (cells[it] / nx) * wy }, yMax = DoubleArray(k) { p.y0 + (cells[it] / nx + 1) * wy },
            colorKeys = Values(DoubleArray(k) { counts[cells[it]].toDouble() }, whole = true), exact = false,
            holders = Holders(rows) {
                val places = holderOf(nx * ny) { place -> cells.forEachIndexed { at, cell -> place[cell] = at } }
                holderOf(rows.n) { hold -> p.rows.forEach { hold[it] = places[cellOf(it)] } }
            },
        )
    }

    // The density on a grid that reaches three bandwidths past the data, then the contours of that grid.
    private fun density2d(rows: Rows, spec: StatSpec.Density2d): Rows {
        val xs = rows.x?.numbers ?: return rows
        val ys = rows.y?.numbers ?: return rows
        val kde = try { Kde2d(xs, ys) } catch (_: IllegalArgumentException) { return EMPTY }
        val fx = xs.filter { it.isFinite() }; val fy = ys.filter { it.isFinite() }
        val x0 = fx.min() - 3 * kde.bandwidthX; val x1 = fx.max() + 3 * kde.bandwidthX
        val y0 = fy.min() - 3 * kde.bandwidthY; val y1 = fy.max() + 3 * kde.bandwidthY
        val k = spec.size
        val sx = (x1 - x0) / k; val sy = (y1 - y0) / k
        val values = FloatArray(k * k) { kde.at(x0 + (it % k + 0.5) * sx, y0 + (it / k + 0.5) * sy).toFloat() }
        return contour(rows, StatSpec.Contour(ValueGrid(k, k, values), x0, x1, y0, y1, null, spec.count, spec.filled), fillLowest = false)
    }

    // One group per level, and the level drives the color. A row with no value ends each line of a level.
    // [fillLowest] false leaves the band under the first level empty, as seaborn does for a density.
    private fun contour(rows: Rows, spec: StatSpec.Contour, fillLowest: Boolean = true): Rows {
        val g = spec.grid
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (v in g.values) if (v.isFinite()) { if (v < lo) lo = v.toDouble(); if (v > hi) hi = v.toDouble() }
        val levels = spec.levels ?: if (lo < hi) {
            Ticks.linear(lo, hi, spec.count).map { it.toDouble() }.filter { it > lo && it < hi }.toDoubleArray()
        } else NONE
        // A value at column c sits at the center of its cell, as in a raster over the same range.
        val sx = (spec.x1 - spec.x0) / g.columns
        val sy = (spec.y1 - spec.y0) / g.rows
        // The grid edges stay in the domain, so a contour lines up with a raster of the same grid.
        val base = rows.copy(
            extentX = doubleArrayOf(spec.x0, spec.x1), extentY = doubleArrayOf(spec.y0, spec.y1), yMin = null, yMax = null,
            labels = null, ids = null, sizeValues = null, source = null, exact = false, path = true,
        )
        if (spec.filled) {
            // The bands run from the smallest value through each level to the largest value.
            val edges = (listOf(lo) + levels.toList() + listOf(hi)).distinct().toDoubleArray()
            val tris = Contours.bands(g, edges)
            val keep = tris.indices.filter { tris[it].isNotEmpty() && (fillLowest || it > 0) }
            return base.copy(
                n = keep.size, x = Values(DoubleArray(keep.size) { spec.x0 }), y = Values(DoubleArray(keep.size) { spec.y0 }),
                groups = IntArray(keep.size) { it }, groupCount = maxOf(1, keep.size),
                colorKeys = Values(DoubleArray(keep.size) { (edges[keep[it]] + edges[keep[it] + 1]) / 2 }),
                shapes = Shapes.Meshes(keep.map { b ->
                    DoubleArray(tris[b].size) { k -> if (k % 2 == 0) spec.x0 + (tris[b][k] + 0.5) * sx else spec.y0 + (tris[b][k] + 0.5) * sy }
                }),
            )
        }
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        val keys = ArrayList<Double>(); val ids = ArrayList<Int>()
        for ((k, level) in levels.withIndex()) for (line in Contours.lines(g, level)) {
            for (p in line.indices step 2) {
                xs += spec.x0 + (line[p] + 0.5) * sx; ys += spec.y0 + (line[p + 1] + 0.5) * sy
                keys += level; ids += k
            }
            xs += Double.NaN; ys += Double.NaN; keys += level; ids += k
        }
        return base.copy(
            n = xs.size, x = Values(xs.toDoubleArray()), y = Values(ys.toDoubleArray()), groups = ids.toIntArray(), groupCount = maxOf(1, levels.size),
            // One level is a plain line in the series color: a colorbar for one value says nothing.
            colorKeys = if (levels.size > 1) Values(keys.toDoubleArray()) else null,
        )
    }

    // Functions.

    /** The rows of a function layer, sampled over the trained [x] scale. */
    fun sample(layer: BuiltLayer, x: PositionScale): Rows {
        val stat = layer.spec.stat as? StatSpec.Sample ?: return layer.rows
        // On a time axis, f takes epoch milliseconds.
        val (domain, transform) = when (x) {
            is PositionScale.Continuous -> x.scale.domain to x.scale.transform
            is PositionScale.Time -> Interval(millisOf(x.scale.start, x.scale.unit), millisOf(x.scale.end, x.scale.unit)) to ScaleTransform.Linear
            is PositionScale.Category -> throw PlotSpecException("the function '${layer.spec.name}' needs a number or time x axis, and this x axis has categories.")
        }
        val (xs, ys) = FunctionSampler.sample(stat.f, stat.from ?: domain.low, stat.to ?: domain.high, stat.points, transform)
        return Rows(
            n = xs.size,
            x = if (x is PositionScale.Time) Values(LongArray(xs.size) { timeOf(xs[it], x.scale.unit) }, x.scale.unit) else Values(xs),
            y = Values(DoubleArray(ys.size) { if (ys[it].isFinite()) ys[it] else Double.NaN }), exact = false,
        )
    }
}
