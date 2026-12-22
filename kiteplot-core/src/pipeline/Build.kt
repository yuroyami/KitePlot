/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.levelKey
import io.github.yuroyami.kiteplot.markupOf
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.AxisSpec
import io.github.yuroyami.kiteplot.BinOutput
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.LayerData
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.SummaryInterval
import io.github.yuroyami.kiteplot.TableRow
import io.github.yuroyami.kiteplot.color.ColorScale
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.RasterSpec
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.color.KeyedColors
import io.github.yuroyami.kiteplot.color.Norm
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.BooleanColumn
import io.github.yuroyami.kiteplot.data.CategoryColumn
import io.github.yuroyami.kiteplot.data.Column
import io.github.yuroyami.kiteplot.data.DateColumn
import io.github.yuroyami.kiteplot.data.InstantColumn
import io.github.yuroyami.kiteplot.data.NumericColumn
import io.github.yuroyami.kiteplot.data.cellValue
import io.github.yuroyami.kiteplot.scale.BandScale
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.DomainBuilder
import io.github.yuroyami.kiteplot.scale.DomainPolicy
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.stat.Bins
import io.github.yuroyami.kiteplot.stat.FunctionSampler
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.roundToLong
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** The values of one position channel. Exactly one of the arrays is set, by [kind]. */
internal class Resolved(
    val kind: ScaleKind,
    val numbers: DoubleArray? = null,
    val epochMillis: LongArray? = null,
    val categories: Array<String?>? = null,
    /** The order of category levels when it is not the order of first appearance, as for enums. */
    val order: List<String>? = null,
) {
    val size: Int get() = numbers?.size ?: epochMillis?.size ?: categories!!.size

    fun isValid(i: Int): Boolean = when (kind) {
        ScaleKind.Continuous -> numbers!![i].isFinite()
        ScaleKind.Time -> epochMillis!![i] != Long.MIN_VALUE
        ScaleKind.Category -> categories!![i] != null
    }
}

/** One layer after its data is resolved, its stat has run and its position is applied. */
internal class BuiltLayer(val spec: LayerSpec, val index: Int) {
    /** The key of row [i]. */
    fun markKey(i: Int): MarkKey = MarkKey(spec.name, ids?.getOrNull(i) ?: i.toString())

    var n = 0
    var x: Resolved? = null
    var y: Resolved? = null

    /** The lower edge in y units for bars, areas and stacks. Null means zero. */
    var yMin: DoubleArray? = null

    /** For a violin while it is built: the y values of each category. */
    var violinSource: Map<String, DoubleArray>? = null

    /** For a violin: the y values and the densities of each violin, one per row. */
    var violins: Array<Pair<DoubleArray, DoubleArray>>? = null

    /** For a mesh: the triangles of each row, as x, y pairs in data units, three points per triangle. */
    var meshes: List<DoubleArray>? = null

    /** For hexagons: the size of a cell in x and y, in data units. */
    var hexSize: Pair<Double, Double>? = null

    /** For a box plot: the numbers of each box, one per row. */
    var boxes: Array<io.github.yuroyami.kiteplot.stat.BoxStats>? = null

    /** For a stream: the time of the newest sample shown. */
    var streamNow: Long = 0L

    /** The upper edge in y units for tiles. */
    var yMax: DoubleArray? = null

    /** The color of each grid cell of a raster, row 0 at the lowest y. Set when the color scale is trained. */
    var rasterPixels: IntArray? = null

    /** For a segment: the end of each row. */
    var toX: DoubleArray? = null
    var toY: DoubleArray? = null

    /** For a candlestick: the open value of each row. */
    var opens: DoubleArray? = null

    /** True when the rows of each group are a path in their own order, not a series sorted by x. */
    var path: Boolean = false

    /** Extra values that the x and y domains must cover, such as the edges of a contour grid. */
    var extentX: DoubleArray? = null
    var extentY: DoubleArray? = null

    /** Bin edges in x units, for histogram bars. */
    var xStart: DoubleArray? = null
    var xEnd: DoubleArray? = null

    /** The raw values of a scaled color channel. */
    var colorKeys: Resolved? = null

    /** The final color of each row, set when the color scale is trained. */
    var colors: IntArray = IntArray(0)
    var sizes: FloatArray? = null
    var labels: Array<String?>? = null
    /** The id of each row from `key { }`, or null to use the row number. */
    var ids: Array<String>? = null

    /** The group of each row. Lines draw one per group, dodge places groups side by side. */
    var groups: IntArray = IntArray(0)
    var groupCount = 1
    var seriesColor: PlotColor = PlotColor.Black

    /** The min and max pyramid over y for long lines. Built on first use and kept with the build. */
    var lodIndex: io.github.yuroyami.kiteplot.lod.MinMaxIndex? = null

    private var xSorted: Boolean? = null
    private var spatial: io.github.yuroyami.kiteplot.lod.PointIndex? = null

    /** A spatial index over x and y in data units, for hover on large scatters. Null for category axes. */
    fun pointIndex(): io.github.yuroyami.kiteplot.lod.PointIndex? {
        spatial?.let { return it }
        val xs = x?.let { dataValues(it) } ?: return null
        val ys = y?.let { dataValues(it) } ?: return null
        return io.github.yuroyami.kiteplot.lod.PointIndex(xs, ys).also { spatial = it }
    }

    private fun dataValues(r: Resolved): DoubleArray? =
        r.numbers ?: r.epochMillis?.let { m -> DoubleArray(m.size) { if (m[it] == Long.MIN_VALUE) Double.NaN else m[it].toDouble() } }

    /** Whether x never decreases and has no missing value. Found on first use and kept. */
    fun sortedX(): Boolean = xSorted ?: findSorted().also { xSorted = it }

    private fun findSorted(): Boolean {
        val r = x ?: return false
        r.numbers?.let { v -> for (i in 0 until n) if (v[i].isNaN() || (i > 0 && v[i] < v[i - 1])) return false; return true }
        r.epochMillis?.let { v -> for (i in 0 until n) if (v[i] == Long.MIN_VALUE || (i > 0 && v[i] < v[i - 1])) return false; return true }
        return false
    }
}

// Numbers for a bound channel such as yMin. A time becomes epoch milliseconds, which a time scale reads with
// positionOf, and a missing time becomes NaN.
internal fun Resolved.plainNumbers(): DoubleArray? = numbers ?: epochMillis?.let { e ->
    DoubleArray(e.size) { if (e[it] == Long.MIN_VALUE) Double.NaN else e[it].toDouble() }
}

/** A trained position scale. */
internal sealed class PositionScale {
    abstract val kind: ScaleKind
    abstract val reversed: Boolean

    class Continuous(val scale: ContinuousScale, override val reversed: Boolean) : PositionScale() {
        override val kind: ScaleKind get() = ScaleKind.Continuous
    }

    class Time(val scale: TimeScale, override val reversed: Boolean) : PositionScale() {
        override val kind: ScaleKind get() = ScaleKind.Time
    }

    /** A band scale. [window] is the visible part of the band range, for zoom. */
    class Category(val band: BandScale, override val reversed: Boolean, val window: Interval = FULL) : PositionScale() {
        override val kind: ScaleKind get() = ScaleKind.Category
        private val index = band.levels.withIndex().associate { it.value to it.index }
        fun indexOf(level: String?): Int = level?.let { index[it] } ?: -1

        /** A band position seen through [window]. */
        fun toWindow(p: Double): Double = (p - window.start) / window.span

        private companion object {
            val FULL = Interval(0.0, 1.0)
        }
    }

    /** The position from 0 to 1 of row [i] of [r], or NaN when it has none. */
    fun position(r: Resolved, i: Int): Double {
        val p = when (this) {
            is Continuous -> scale.map(r.numbers!![i])
            is Time -> r.epochMillis!![i].let { if (it == Long.MIN_VALUE) Double.NaN else scale.map(it) }
            is Category -> indexOf(r.categories!![i]).let { if (it < 0) Double.NaN else toWindow(band.center(it)) }
        }
        return if (reversed) 1.0 - p else p
    }

    /**
     * [positionOf] for an edge of a shape. A finite value that the scale cannot show, such as zero on a log scale,
     * goes to the end of the axis on its side, so the shape still reaches the edge of the panel.
     */
    fun edgeOf(value: Double): Double {
        val p = positionOf(value)
        if (p.isFinite() || this !is Continuous) return p
        val d = scale.domain
        val atEnd = (value >= d.high) == (d.end >= d.start)
        return if (atEnd != reversed) 1.0 else 0.0
    }

    /** The data value at [position], the inverse of [positionOf]. Null for category scales. */
    fun valueAt(position: Double): Double? {
        val p = if (reversed) 1.0 - position else position
        return when (this) {
            is Continuous -> scale.invert(p)
            is Time -> scale.invert(p).toDouble()
            is Category -> null
        }
    }

    /** The position of a plain number in this scale: a value for continuous scales, an index for bands. */
    fun positionOf(value: Double): Double {
        val p = when (this) {
            is Continuous -> scale.map(value)
            is Time -> scale.map(value.toLong())
            is Category -> toWindow(band.center(value.toInt()))
        }
        return if (reversed) 1.0 - p else p
    }
}

/** The trained color scales: one for category colors and one for number colors. A plot can use both. */
internal class ColorScales(val keyed: Keyed? = null, val continuous: Continuous? = null) {
    class Keyed(val keys: KeyedColors, val levels: List<String>)
    class Continuous(val scale: ColorScale, val domain: Interval)
}

/** The output of the build stage: layers with trained scales. */
internal class BuiltPlot(
    val spec: PlotSpec,
    val theme: Theme,
    val layers: List<BuiltLayer>,
    val x: PositionScale,
    val y: PositionScale,
    val color: ColorScales,
    val diagnostics: PlotDiagnostics,
    /** Legend labels of series that the view hides: layer names or levels of a color key. */
    val hidden: Set<String> = emptySet(),
    val selection: Set<MarkKey> = emptySet(),
    /** The second y scale, for layers with [LayerSpec.secondaryY]. */
    val y2: PositionScale? = null,
) {
    /** This plot as [layer] sees it: a secondary layer reads y from [y2]. */
    fun forLayer(layer: BuiltLayer): BuiltPlot = if (layer.spec.secondaryY && y2 != null) BuiltPlot(spec, theme, layers, x, y2, color, diagnostics, hidden, selection, y2) else this

    /** Whether row [i] of [layer] belongs to a hidden series. */
    fun isHidden(layer: BuiltLayer, i: Int): Boolean {
        if (hidden.isEmpty()) return false
        if (layer.spec.name in hidden) return true
        val level = layer.colorKeys?.categories?.get(i) ?: return false
        return level in hidden
    }

    fun with(
        x: PositionScale = this.x, y: PositionScale = this.y, hidden: Set<String> = this.hidden, selection: Set<MarkKey> = this.selection,
        y2: PositionScale? = this.y2,
    ): BuiltPlot = BuiltPlot(spec, theme, layers, x, y, color, diagnostics, hidden, selection, y2)
}

/** Resolves data, runs stats and positions, and trains the scales. */
@OptIn(ExperimentalTime::class)
internal object Builder {
    fun build(spec: PlotSpec, theme: Theme, live: LiveState? = null): BuiltPlot {
        val diag = DiagnosticsCollector()
        val layers = spec.layers.mapIndexed { i, layer -> resolve(layer, i, diag) }
        (live ?: LiveState()).apply(layers)
        checkKinds(layers)
        layers.forEach { stat(it) }
        // A stat can change the kind: a count of numbers makes categories.
        checkKinds(layers)
        layers.forEach { position(it) }
        layers.filter { it.spec.mark == MarkKind.Tile }.forEach { tileEdges(it) }

        val polar = spec.coord as? CoordSpec.Polar
        val x = trainPosition(spec.x, layers, diag, isX = true, polarRole(polar, isX = true))
        // Function layers sample over the trained x range, then y trains with their values.
        layers.filter { it.spec.mark == MarkKind.Function }.forEach { sample(it, x) }
        val secondary = if (polar == null) layers.filter { it.spec.secondaryY } else emptyList()
        val primary = layers.filter { it !in secondary }
        val y = trainPosition(spec.y, primary.ifEmpty { layers }, diag, isX = false, polarRole(polar, isX = false))
        val y2 = if (secondary.isEmpty()) null else trainPosition(spec.y2 ?: AxisSpec.Default, secondary, diag, isX = false, null)
        val color = trainColor(layers, theme, spec.colormap ?: theme.colormap, spec.colorLevels, spec.seriesNames)
        trainSize(layers, theme)
        checkMath(spec, diag)
        return BuiltPlot(spec, theme, layers, x, y, color, diag.build(), y2 = y2)
    }

    private fun checkKinds(layers: List<BuiltLayer>) {
        checkKinds(layers, Aes.X) { it.x }
        // The two y scales can hold different kinds, so each is checked on its own.
        checkKinds(layers.filter { !it.spec.secondaryY }, Aes.Y) { it.y }
        checkKinds(layers.filter { it.spec.secondaryY }, Aes.Y) { it.y }
    }

    // An unknown command in a math label draws as text, and the diagnostics name it.
    private fun checkMath(spec: PlotSpec, diag: DiagnosticsCollector) {
        val labels = listOf(
            "title" to spec.title, "subtitle" to spec.subtitle, "caption" to spec.caption,
            "x axis title" to spec.x.title, "y axis title" to spec.y.title, "second y axis title" to spec.y2?.title,
        ) + spec.layers.map { "legend label of layer '${it.name}'" to it.legendLabel }
        for ((where, text) in labels) {
            val label = text?.markup
            if (label == null || !io.github.yuroyami.kiteplot.text.math.MathText.has(label)) continue
            for (cmd in io.github.yuroyami.kiteplot.text.math.MathText.unknownCommands(label)) diag.warn("unknown math command $cmd in the $where")
        }
    }

    // Resolve.

    private fun resolve(spec: LayerSpec, index: Int, diag: DiagnosticsCollector): BuiltLayer {
        val layer = BuiltLayer(spec, index)
        val n = spec.data.size
        layer.n = n
        spec.channels[Aes.X]?.let { layer.x = resolveChannel(it, spec, n, "x", diag) }
        spec.channels[Aes.Y]?.let { layer.y = resolveChannel(it, spec, n, "y", diag) }
        spec.channels[Aes.YMin]?.let { ch -> layer.yMin = resolveChannel(ch, spec, n, "yMin", diag).plainNumbers() }
        spec.channels[Aes.YMax]?.let { ch -> layer.yMax = resolveChannel(ch, spec, n, "yMax", diag).plainNumbers() }
        spec.channels[Aes.Open]?.let { ch -> layer.opens = resolveChannel(ch, spec, n, "open", diag).plainNumbers() }
        if (spec.mark == MarkKind.Polygon || spec.mark == MarkKind.Trail) layer.path = true
        spec.channels[Aes.XEnd]?.let { ch -> layer.toX = resolveChannel(ch, spec, n, "xEnd", diag).plainNumbers()?.also { layer.extentX = it } }
        spec.channels[Aes.YEnd]?.let { ch -> layer.toY = resolveChannel(ch, spec, n, "yEnd", diag).plainNumbers()?.also { layer.extentY = it } }
        // Candles at the ends need half a step of room so their bodies stay whole.
        if (spec.mark == MarkKind.Candle) layer.x?.plainNumbers()?.let { v ->
            val sorted = v.filter { it.isFinite() }.distinct().sorted()
            val step = (1 until sorted.size).minOfOrNull { sorted[it] - sorted[it - 1] }
            if (step != null) layer.extentX = doubleArrayOf(sorted.first() - step / 2, sorted.last() + step / 2)
        }
        (spec.channels[Aes.Color] as? ChannelSpec.Scaled)?.let { layer.colorKeys = resolveChannel(it, spec, n, "color", diag) }
        spec.raster?.let { r ->
            if (r.grid != null) layer.colorKeys = Resolved(ScaleKind.Continuous, numbers = rasterRange(r)) else layer.rasterPixels = r.image
        }
        when (val ch = spec.channels[Aes.Label]) {
            is ChannelSpec.Literal -> layer.labels = Array(n) { i -> read(ch.read, spec.data, i)?.let { markupOf(it) } }
            is ChannelSpec.Scaled -> (spec.data as? LayerData.Table)?.let { d ->
                layer.labels = Array(n) { i -> cellValue(d.table[ch.column!!], i)?.let { markupOf(it) } }
            }
            else -> {}
        }
        val rowsStay = spec.stat == StatSpec.Identity || spec.stat == StatSpec.InOrder
        (spec.channels[Aes.Key] as? ChannelSpec.Literal)?.takeIf { rowsStay }?.let { ch ->
            layer.ids = Array(n) { i -> read(ch.read, spec.data, i)?.let { levelKey(it) } ?: i.toString() }
        }
        val groupKeys = (spec.channels[Aes.Group] as? ChannelSpec.Scaled)?.let { resolveChannel(it, spec, n, "group", diag).categories }
        val colorCats = layer.colorKeys?.categories
        if (groupKeys != null || colorCats != null) {
            val ids = LinkedHashMap<String, Int>()
            layer.groups = IntArray(n) { i ->
                val key = "${groupKeys?.get(i)}\u0000${colorCats?.get(i)}"
                ids.getOrPut(key) { ids.size }
            }
            layer.groupCount = maxOf(1, ids.size)
        } else {
            layer.groups = IntArray(n)
        }
        return layer
    }

    private fun read(read: (Any?) -> Any?, data: LayerData, i: Int): Any? = when (data) {
        is LayerData.Rows -> read(data.rows[i])
        is LayerData.Table -> read(TableRow(data.table, i))
        LayerData.None -> null
    }

    private fun resolveChannel(ch: ChannelSpec, layer: LayerSpec, n: Int, name: String, diag: DiagnosticsCollector): Resolved {
        val data = layer.data
        return when (ch) {
            is ChannelSpec.Constant -> convert(List(n) { ch.value }, kindOfValue(ch.value), layer.name, name, diag)
            is ChannelSpec.Literal -> convert(List(n) { read(ch.read, data, it) }, ScaleKind.Category, layer.name, name, diag)
            is ChannelSpec.Scaled -> when {
                ch.column != null && data is LayerData.Table -> data.table[ch.column].let { column ->
                    // A mark that needs categories takes a column of any type.
                    if (ch.kind == ScaleKind.Category) convert(List(n) { cellValue(column, it) }, ScaleKind.Category, layer.name, name, diag)
                    else fromColumn(column, layer.name, name, diag)
                }
                ch.read != null -> convert(List(n) { read(ch.read, data, it) }, ch.kind ?: ScaleKind.Category, layer.name, name, diag)
                else -> throw PlotSpecException("channel $name of layer '${layer.name}' has no data")
            }
        }
    }

    private fun kindOfValue(v: Any): ScaleKind = when (v) {
        is Number -> ScaleKind.Continuous
        is Instant, is LocalDate, is LocalDateTime -> ScaleKind.Time
        else -> ScaleKind.Category
    }

    private fun fromColumn(column: Column, layer: String, name: String, diag: DiagnosticsCollector): Resolved {
        val n = column.size
        return when (column) {
            is InstantColumn -> Resolved(ScaleKind.Time, epochMillis = LongArray(n) { i ->
                if (column.isMissing(i)) Long.MIN_VALUE.also { diag.add(layer, name, DropReason.Missing) }
                else column.getEpoch(i).let { v -> if (column.unit.nanos >= 1_000_000L) v * (column.unit.nanos / 1_000_000L) else v / (1_000_000L / column.unit.nanos) }
            })
            is DateColumn -> Resolved(ScaleKind.Time, epochMillis = LongArray(n) { i ->
                if (column.isMissing(i)) Long.MIN_VALUE.also { diag.add(layer, name, DropReason.Missing) }
                else column.getEpochDay(i) * 86_400_000L
            })
            is NumericColumn -> Resolved(ScaleKind.Continuous, numbers = DoubleArray(n) { i ->
                column.getDouble(i).also { if (it.isNaN()) diag.add(layer, name, DropReason.Missing) else if (it.isInfinite()) diag.add(layer, name, DropReason.Infinite) }
            })
            is CategoryColumn, is BooleanColumn -> convert(List(n) { cellValue(column, it) }, ScaleKind.Category, layer, name, diag)
            else -> convert(List(n) { cellValue(column, it) }, ScaleKind.Category, layer, name, diag)
        }
    }

    private fun convert(values: List<Any?>, kind: ScaleKind, layer: String, name: String, diag: DiagnosticsCollector): Resolved =
        when (kind) {
            ScaleKind.Continuous -> Resolved(kind, numbers = DoubleArray(values.size) { i ->
                when (val v = values[i]) {
                    null -> Double.NaN.also { diag.add(layer, name, DropReason.Missing) }
                    is Number -> v.toDouble().also {
                        if (it.isNaN()) diag.add(layer, name, DropReason.Missing) else if (it.isInfinite()) diag.add(layer, name, DropReason.Infinite)
                    }
                    else -> Double.NaN.also { diag.add(layer, name, DropReason.WrongType) }
                }
            })
            ScaleKind.Time -> Resolved(kind, epochMillis = LongArray(values.size) { i ->
                when (val v = values[i]) {
                    null -> Long.MIN_VALUE.also { diag.add(layer, name, DropReason.Missing) }
                    is Instant -> v.toEpochMilliseconds()
                    is LocalDate -> v.toEpochDays() * 86_400_000L
                    // A civil date-time is kept as wall-clock time and shown in UTC, so it never moves.
                    is LocalDateTime -> v.toInstant(TimeZone.UTC).toEpochMilliseconds()
                    is Number -> v.toLong()
                    else -> Long.MIN_VALUE.also { diag.add(layer, name, DropReason.WrongType) }
                }
            })
            ScaleKind.Category -> {
                // Enums keep their declaration order; other values keep the order they first appear in.
                val firstEnum = values.firstOrNull { it != null } as? Enum<*>
                val cats = Array(values.size) { i ->
                    when (val v = values[i]) {
                        null -> null.also { diag.add(layer, name, DropReason.Missing) }
                        is Enum<*> -> v.name
                        else -> v.toString()
                    }
                }
                Resolved(kind, categories = cats, order = if (firstEnum != null) enumLevels(values) else null)
            }
        }

    private fun enumLevels(values: List<Any?>): List<String> =
        values.filterIsInstance<Enum<*>>().distinct().sortedBy { it.ordinal }.map { it.name }

    private fun checkKinds(layers: List<BuiltLayer>, aes: Aes, get: (BuiltLayer) -> Resolved?) {
        var first: BuiltLayer? = null
        for (layer in layers) {
            val r = get(layer) ?: continue
            val f = first
            if (f == null) {
                first = layer
                continue
            }
            val kind = get(f)!!.kind
            if (r.kind != kind) {
                val axis = aes.name.lowercase()
                throw PlotSpecException(
                    "layer '${f.spec.name}' maps $axis to ${kind.name} values, but layer '${layer.spec.name}' maps $axis " +
                        "to ${r.kind.name} values. All layers of a plot share one $axis scale.",
                )
            }
        }
    }

    // Stats.

    private fun stat(layer: BuiltLayer) {
        when (val stat = layer.spec.stat) {
            is StatSpec.Bin -> {
                val values = layer.x?.numbers ?: return
                val result = when {
                    stat.bins != null -> Bins.compute(values, stat.bins)
                    Bins.allIntegers(values) -> Bins.integers(values)
                    else -> Bins.compute(values)
                }
                val total = result.counts.sum().toDouble()
                val k = result.binCount
                var running = 0.0
                val ys = DoubleArray(k) { i ->
                    val c = result.counts[i].toDouble()
                    val v = when (stat.output) {
                        BinOutput.Count -> c
                        BinOutput.Probability -> if (total > 0) c / total else 0.0
                        BinOutput.Density -> if (total > 0) c / total / (result.edges[i + 1] - result.edges[i]) else 0.0
                    }
                    if (stat.cumulative) { running += v; running } else v
                }
                layer.n = k
                layer.xStart = DoubleArray(k) { result.edges[it] }
                layer.xEnd = DoubleArray(k) { result.edges[it + 1] }
                layer.x = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { (result.edges[it] + result.edges[it + 1]) / 2 })
                layer.y = Resolved(ScaleKind.Continuous, numbers = ys)
                layer.groups = IntArray(k)
                layer.groupCount = 1
                layer.colorKeys = null
            }
            is StatSpec.Density -> if (layer.spec.mark == MarkKind.Violin) violin(layer, stat) else density(layer, stat)
            StatSpec.Ecdf -> ecdf(layer)
            is StatSpec.Contour -> contour(layer, stat)
            is StatSpec.Density2d -> density2d(layer, stat)
            StatSpec.InOrder -> layer.path = true
            is StatSpec.Bin2D -> bin2d(layer, stat)
            is StatSpec.TopN -> topN(layer, stat)
            is StatSpec.Qq -> qq(layer, stat)
            is StatSpec.Summary -> summary(layer, stat)
            is StatSpec.Hex -> hex(layer, stat)
            is StatSpec.Rolling -> rolling(layer, stat)
            is StatSpec.Custom -> custom(layer, stat.stat)
            is StatSpec.Resample -> resample(layer, stat)
            StatSpec.Cumulative -> running(layer) { values -> var sum = 0.0; DoubleArray(values.size) { k -> if (values[k].isFinite()) sum += values[k]; sum } }
            is StatSpec.Rebase -> running(layer) { values ->
                val first = values.firstOrNull { it.isFinite() } ?: Double.NaN
                DoubleArray(values.size) { k -> if (first != 0.0) values[k] / first * stat.base else Double.NaN }
            }
            is StatSpec.Box -> box(layer, stat)
            is StatSpec.Smooth -> smooth(layer, stat)
            StatSpec.Count -> {
                val x = layer.x ?: return
                val keys = ArrayList<String>()
                val counts = LinkedHashMap<String, Int>()
                for (i in 0 until x.size) {
                    val key = when (x.kind) {
                        ScaleKind.Category -> x.categories!![i]
                        ScaleKind.Continuous -> x.numbers!![i].takeIf { it.isFinite() }?.toString()
                        ScaleKind.Time -> x.epochMillis!![i].takeIf { it != Long.MIN_VALUE }?.toString()
                    } ?: continue
                    if (key !in counts) keys += key
                    counts[key] = (counts[key] ?: 0) + 1
                }
                val order = x.order?.filter { it in counts } ?: keys
                layer.n = order.size
                layer.x = Resolved(ScaleKind.Category, categories = Array(order.size) { order[it] })
                layer.y = Resolved(ScaleKind.Continuous, numbers = DoubleArray(order.size) { (counts[order[it]] ?: 0).toDouble() })
                layer.groups = IntArray(order.size)
                layer.groupCount = 1
                layer.colorKeys = null
            }
            else -> Unit
        }
    }

    private fun sample(layer: BuiltLayer, x: PositionScale) {
        val stat = layer.spec.stat as? StatSpec.Sample ?: return
        // On a time axis, f takes epoch milliseconds.
        val (domain, transform) = when (x) {
            is PositionScale.Continuous -> x.scale.domain to x.scale.transform
            is PositionScale.Time -> Interval(x.scale.start.toDouble(), x.scale.end.toDouble()) to ScaleTransform.Linear
            is PositionScale.Category -> throw PlotSpecException("the function '${layer.spec.name}' needs a number or time x axis, and this x axis has categories.")
        }
        val (xs, ys) = FunctionSampler.sample(stat.f, stat.from ?: domain.low, stat.to ?: domain.high, stat.points, transform)
        layer.n = xs.size
        layer.x = if (x is PositionScale.Time) Resolved(ScaleKind.Time, epochMillis = LongArray(xs.size) { xs[it].roundToLong() })
            else Resolved(ScaleKind.Continuous, numbers = xs)
        layer.y = Resolved(ScaleKind.Continuous, numbers = DoubleArray(ys.size) { if (ys[it].isFinite()) ys[it] else Double.NaN })
        layer.groups = IntArray(xs.size)
    }

    // One curve per group, each from 3 bandwidths below its smallest value to 3 above its largest.
    private fun density(layer: BuiltLayer, stat: StatSpec.Density) {
        val values = layer.x?.numbers ?: return
        val cats = layer.colorKeys?.categories
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        val ids = ArrayList<Int>()
        val keys = ArrayList<String?>()
        for (g in 0 until layer.groupCount) {
            val rows = (0 until layer.n).filter { layer.groups[it] == g && values[it].isFinite() }
            if (rows.isEmpty()) continue
            val kde = io.github.yuroyami.kiteplot.stat.Kde(DoubleArray(rows.size) { values[rows[it]] }, stat.bandwidth)
            val (px, py) = kde.sample(kde.min - 3 * kde.bandwidth, kde.max + 3 * kde.bandwidth, stat.points)
            for (k in px.indices) { xs += px[k]; ys += py[k]; ids += g; keys += cats?.get(rows[0]) }
        }
        layer.n = xs.size
        layer.x = Resolved(ScaleKind.Continuous, numbers = xs.toDoubleArray())
        layer.y = Resolved(ScaleKind.Continuous, numbers = ys.toDoubleArray())
        layer.groups = ids.toIntArray()
        if (cats != null) layer.colorKeys = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = layer.colorKeys?.order)
    }

    // One fitted line per group over the x range of that group. A group the fit cannot use is left out.
    private fun smooth(layer: BuiltLayer, stat: StatSpec.Smooth) {
        val xv = layer.x?.numbers ?: return
        val yv = layer.y?.numbers ?: return
        val cats = layer.colorKeys?.categories
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        val lo = ArrayList<Double>(); val hi = ArrayList<Double>()
        val ids = ArrayList<Int>(); val keys = ArrayList<String?>()
        for (g in 0 until layer.groupCount) {
            val rows = (0 until layer.n).filter { layer.groups[it] == g && xv[it].isFinite() && yv[it].isFinite() }
            val gx = DoubleArray(rows.size) { xv[rows[it]] }
            if (rows.size < 3 || gx.min() == gx.max()) continue
            val gy = DoubleArray(rows.size) { yv[rows[it]] }
            val fit = if (stat.method == io.github.yuroyami.kiteplot.SmoothMethod.Linear) io.github.yuroyami.kiteplot.stat.LinearFit(gx, gy) else null
            // A group too small for the degree, with its band, is left out.
            val poly = if (stat.method == io.github.yuroyami.kiteplot.SmoothMethod.Polynomial) {
                if (rows.size < stat.degree + 2 || gx.distinct().size < stat.degree + 1) continue
                io.github.yuroyami.kiteplot.stat.PolyFit(gx, gy, stat.degree)
            } else null
            // A window too small for a quadratic falls back to a local line.
            val loess = if (fit == null && poly == null) {
                val q = kotlin.math.floor(rows.size * stat.span).toInt()
                if (q < 2) continue
                io.github.yuroyami.kiteplot.stat.Loess(gx, gy, stat.span, if (q >= 3) 2 else 1)
            } else null
            val from = gx.min(); val to = gx.max()
            for (k in 0 until stat.points) {
                val x = from + (to - from) * k / (stat.points - 1)
                xs += x; ys += fit?.at(x) ?: poly?.at(x) ?: loess!!.at(x)
                val band = stat.level?.let { fit?.band(x, it) ?: poly?.band(x, it) ?: loess?.band(x, it) }
                lo += band?.first ?: Double.NaN; hi += band?.second ?: Double.NaN
                ids += g; keys += cats?.get(rows[0])
            }
        }
        layer.n = xs.size
        layer.x = Resolved(ScaleKind.Continuous, numbers = xs.toDoubleArray())
        layer.y = Resolved(ScaleKind.Continuous, numbers = ys.toDoubleArray())
        if (stat.level != null) { layer.yMin = lo.toDoubleArray(); layer.yMax = hi.toDoubleArray() }
        layer.groups = ids.toIntArray()
        if (cats != null) layer.colorKeys = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = layer.colorKeys?.order)
    }

    // One row per category: the center as y and the interval as yMin and yMax. One value gives no interval.
    private fun summary(layer: BuiltLayer, stat: StatSpec.Summary) {
        val x = layer.x ?: return
        val y = layer.y?.numbers ?: return
        val byKey = LinkedHashMap<String, MutableList<Double>>()
        for (i in 0 until layer.n) {
            val key = x.categories?.get(i) ?: continue
            if (y[i].isFinite()) byKey.getOrPut(key) { ArrayList() } += y[i]
        }
        val keys = x.order?.filter { it in byKey } ?: byKey.keys.toList()
        val k = keys.size
        val mid = DoubleArray(k); val lo = DoubleArray(k); val hi = DoubleArray(k)
        for ((j, key) in keys.withIndex()) {
            val v = byKey[key]!!.toDoubleArray()
            val n = v.size
            if (stat.interval == SummaryInterval.Quartiles) {
                val b = io.github.yuroyami.kiteplot.stat.Distribution.box(v)
                mid[j] = b.median; lo[j] = b.q1; hi[j] = b.q3
                continue
            }
            val mean = v.average()
            mid[j] = mean
            if (n < 2) { lo[j] = Double.NaN; hi[j] = Double.NaN; continue }
            val sd = kotlin.math.sqrt(v.sumOf { (it - mean) * (it - mean) } / (n - 1))
            val half = when (stat.interval) {
                SummaryInterval.ConfidenceInterval -> io.github.yuroyami.kiteplot.stat.StudentT.quantile(0.975, (n - 1).toDouble()) * sd / kotlin.math.sqrt(n.toDouble())
                SummaryInterval.StandardError -> sd / kotlin.math.sqrt(n.toDouble())
                SummaryInterval.StandardDeviation -> sd
                SummaryInterval.Quartiles -> 0.0
            }
            lo[j] = mean - half; hi[j] = mean + half
        }
        layer.n = k
        layer.x = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = x.order)
        layer.y = Resolved(ScaleKind.Continuous, numbers = mid)
        layer.yMin = lo; layer.yMax = hi
        layer.groups = IntArray(k)
        layer.groupCount = 1
        layer.colorKeys = null
    }

    // The points of each group, or two points of its quartile line at the smallest and largest normal quantile.
    private fun qq(layer: BuiltLayer, stat: StatSpec.Qq) {
        val values = layer.y?.numbers ?: return
        val cats = layer.colorKeys?.categories
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        val ids = ArrayList<Int>(); val keys = ArrayList<String?>()
        for (g in 0 until layer.groupCount) {
            val rows = (0 until layer.n).filter { layer.groups[it] == g && values[it].isFinite() }
            val n = rows.size
            if (n < 2) continue
            val sorted = DoubleArray(n) { values[rows[it]] }.also { it.sort() }
            val a = if (n <= 10) 3.0 / 8 else 0.5
            val theory = DoubleArray(n) { io.github.yuroyami.kiteplot.stat.Normal.quantile((it + 1 - a) / (n + 1 - 2 * a)) }
            if (stat.line) {
                val y1 = io.github.yuroyami.kiteplot.stat.Distribution.quantileOfSorted(sorted, 0.25)
                val y2 = io.github.yuroyami.kiteplot.stat.Distribution.quantileOfSorted(sorted, 0.75)
                val slope = (y2 - y1) / (io.github.yuroyami.kiteplot.stat.Normal.quantile(0.75) - io.github.yuroyami.kiteplot.stat.Normal.quantile(0.25))
                val icept = y1 - slope * io.github.yuroyami.kiteplot.stat.Normal.quantile(0.25)
                for (t in doubleArrayOf(theory.first(), theory.last())) { xs += t; ys += icept + slope * t; ids += g; keys += cats?.get(rows[0]) }
            } else {
                for (k in 0 until n) { xs += theory[k]; ys += sorted[k]; ids += g; keys += cats?.get(rows[0]) }
            }
        }
        layer.n = xs.size
        layer.x = Resolved(ScaleKind.Continuous, numbers = xs.toDoubleArray())
        layer.y = Resolved(ScaleKind.Continuous, numbers = ys.toDoubleArray())
        layer.groups = ids.toIntArray()
        if (cats != null) layer.colorKeys = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = layer.colorKeys?.order)
    }

    // One row per group and time bucket that has rows, at the bucket start, in time order.
    private fun resample(layer: BuiltLayer, stat: StatSpec.Resample) {
        val t = layer.x?.epochMillis ?: return
        val y = layer.y?.numbers ?: return
        val cats = layer.colorKeys?.categories
        val xs = ArrayList<Long>(); val ys = ArrayList<Double>(); val ids = ArrayList<Int>(); val keys = ArrayList<String?>()
        for (g in 0 until layer.groupCount) {
            val buckets = HashMap<Long, MutableList<Double>>()
            var key: String? = null
            for (i in 0 until layer.n) {
                if (layer.groups[i] != g || t[i] == Long.MIN_VALUE) continue
                key = cats?.get(i)
                buckets.getOrPut(io.github.yuroyami.kiteplot.stat.Resample.bucketStart(t[i], stat.step)) { ArrayList() } += y[i]
            }
            for (start in buckets.keys.sorted()) {
                val values = buckets.getValue(start)
                xs += start; ys += io.github.yuroyami.kiteplot.stat.Resample.aggregate(values.toDoubleArray(), stat.how); ids += g; keys += key
            }
        }
        layer.n = xs.size
        layer.x = Resolved(ScaleKind.Time, epochMillis = xs.toLongArray())
        layer.y = Resolved(ScaleKind.Continuous, numbers = ys.toDoubleArray())
        layer.groups = ids.toIntArray()
        if (cats != null) layer.colorKeys = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = layer.colorKeys?.order)
    }

    // Keeps the rows and their x. Each group's y, in x order, goes through [map].
    private fun running(layer: BuiltLayer, map: (DoubleArray) -> DoubleArray) {
        val y = layer.y?.numbers ?: return
        val x = layer.x ?: return
        val out = DoubleArray(layer.n) { Double.NaN }
        for (g in 0 until layer.groupCount) {
            val rows = (0 until layer.n).filter { layer.groups[it] == g }.sortedBy { x.numbers?.get(it) ?: x.epochMillis?.get(it)?.toDouble() ?: it.toDouble() }
            val mapped = map(DoubleArray(rows.size) { y[rows[it]] })
            for ((k, i) in rows.withIndex()) out[i] = mapped[k]
        }
        layer.y = Resolved(ScaleKind.Continuous, numbers = out)
    }

    // Keeps the rows and their x. Each y becomes the mean of the window that ends at its row, in x order.
    // A user stat sees each group's finite rows in x order, as numbers. Time stays time: x is in epoch milliseconds.
    private fun custom(layer: BuiltLayer, stat: io.github.yuroyami.kiteplot.Stat) {
        val x = layer.x ?: return
        val yv = layer.y?.numbers ?: return
        val time = x.kind == ScaleKind.Time
        val xv = x.numbers ?: x.epochMillis?.let { ms -> DoubleArray(ms.size) { if (ms[it] == Long.MIN_VALUE) Double.NaN else ms[it].toDouble() } }
            ?: throw io.github.yuroyami.kiteplot.PlotSpecException("the stat '${stat.name}' needs numbers or times on x, and the layer '${layer.spec.name}' has categories.")
        val cats = layer.colorKeys?.categories
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        val ids = ArrayList<Int>(); val keys = ArrayList<String?>()
        for (g in 0 until layer.groupCount) {
            val rows = (0 until layer.n).filter { layer.groups[it] == g && xv[it].isFinite() && yv[it].isFinite() }.sortedBy { xv[it] }
            if (rows.isEmpty()) continue
            val out = stat.compute(DoubleArray(rows.size) { xv[rows[it]] }, DoubleArray(rows.size) { yv[rows[it]] })
            if (out.x.size != out.y.size) throw io.github.yuroyami.kiteplot.PlotSpecException("the stat '${stat.name}' returned ${out.x.size} x values and ${out.y.size} y values.")
            for (k in out.x.indices) { xs += out.x[k]; ys += out.y[k]; ids += g; keys += cats?.get(rows[0]) }
        }
        layer.n = xs.size
        layer.x = if (time) Resolved(ScaleKind.Time, epochMillis = LongArray(xs.size) { if (xs[it].isFinite()) kotlin.math.round(xs[it]).toLong() else Long.MIN_VALUE })
        else Resolved(ScaleKind.Continuous, numbers = xs.toDoubleArray())
        layer.y = Resolved(ScaleKind.Continuous, numbers = ys.toDoubleArray())
        layer.groups = ids.toIntArray()
        if (cats != null) layer.colorKeys = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = layer.colorKeys?.order)
    }

    private fun rolling(layer: BuiltLayer, stat: StatSpec.Rolling) {
        val y = layer.y?.numbers ?: return
        val x = layer.x ?: return
        val out = DoubleArray(layer.n) { Double.NaN }
        for (g in 0 until layer.groupCount) {
            val rows = (0 until layer.n).filter { layer.groups[it] == g }.sortedBy { x.numbers?.get(it) ?: x.epochMillis?.get(it)?.toDouble() ?: it.toDouble() }
            var sum = 0.0
            var finite = 0
            for ((k, i) in rows.withIndex()) {
                if (y[i].isFinite()) { sum += y[i]; finite++ }
                if (k >= stat.window) {
                    val gone = y[rows[k - stat.window]]
                    if (gone.isFinite()) { sum -= gone; finite-- }
                }
                if (k >= stat.window - 1 && finite > 0) out[i] = sum / finite
            }
        }
        layer.y = Resolved(ScaleKind.Continuous, numbers = out)
    }

    // One row per category, in the first order of the categories, with the merged rest last.
    private fun topN(layer: BuiltLayer, stat: StatSpec.TopN) {
        val cats = layer.colorKeys?.categories ?: return
        val ys = layer.y?.numbers ?: return
        val sums = LinkedHashMap<String, Double>()
        for (i in 0 until layer.n) {
            val key = cats[i] ?: continue
            val v = ys[i]
            if (!v.isFinite()) continue
            sums[key] = (sums[key] ?: 0.0) + v
        }
        val first = layer.colorKeys?.order?.filter { it in sums } ?: sums.keys.toList()
        val keys: List<String>
        val values: List<Double>
        if (first.size <= stat.max) {
            keys = first; values = first.map { sums[it]!! }
        } else {
            val keep = first.sortedByDescending { sums[it]!! }.take(stat.max - 1).toSet()
            val kept = first.filter { it in keep }
            keys = kept + stat.other
            values = kept.map { sums[it]!! } + first.filterNot { it in keep }.sumOf { sums[it]!! }
        }
        val k = keys.size
        layer.n = k
        layer.x = Resolved(ScaleKind.Category, categories = Array(k) { "" })
        layer.y = Resolved(ScaleKind.Continuous, numbers = values.toDoubleArray())
        layer.colorKeys = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = keys)
        layer.groups = IntArray(k) { it }
        layer.groupCount = k
    }

    // Two offset lattices of centers. A row goes to the nearer center, with the metric dx² + 3dy² in cell units.
    private fun hex(layer: BuiltLayer, stat: StatSpec.Hex) {
        val xv = layer.x?.numbers ?: return
        val yv = layer.y?.numbers ?: return
        val rows = (0 until layer.n).filter { xv[it].isFinite() && yv[it].isFinite() }
        if (rows.isEmpty()) { layer.n = 0; return }
        var x0 = rows.minOf { xv[it] }; var x1 = rows.maxOf { xv[it] }
        var y0 = rows.minOf { yv[it] }; var y1 = rows.maxOf { yv[it] }
        if (x0 == x1) { x0 -= 0.5; x1 += 0.5 }
        if (y0 == y1) { y0 -= 0.5; y1 += 0.5 }
        val nx = stat.bins
        val ny = maxOf(1, kotlin.math.round(nx / kotlin.math.sqrt(3.0)).toInt())
        val sx = (x1 - x0) / nx
        val sy = (y1 - y0) / ny
        val counts = HashMap<Long, Int>()
        for (i in rows) {
            val u = (xv[i] - x0) / sx
            val v = (yv[i] - y0) / sy
            val i1 = kotlin.math.round(u); val j1 = kotlin.math.round(v)
            val i2 = kotlin.math.floor(u) + 0.5; val j2 = kotlin.math.floor(v) + 0.5
            val d1 = (u - i1) * (u - i1) + 3 * (v - j1) * (v - j1)
            val d2 = (u - i2) * (u - i2) + 3 * (v - j2) * (v - j2)
            // Centers stored doubled, so half steps stay whole numbers.
            val (ci, cj) = if (d1 <= d2) (2 * i1).toLong() to (2 * j1).toLong() else (2 * i2).toLong() to (2 * j2).toLong()
            val key = (ci shl 32) or (cj and 0xffffffffL)
            counts[key] = (counts[key] ?: 0) + 1
        }
        val keys = counts.keys.toList()
        val k = keys.size
        layer.n = k
        layer.x = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { x0 + (keys[it] shr 32).toDouble() / 2 * sx })
        layer.y = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { y0 + (keys[it] and 0xffffffffL).toInt().toDouble() / 2 * sy })
        layer.hexSize = sx to sy
        // The hexagons reach past the outer centers.
        layer.extentX = doubleArrayOf(x0 - sx / 2, x1 + sx / 2)
        layer.extentY = doubleArrayOf(y0 - sy / 3, y1 + sy / 3)
        layer.groups = IntArray(k)
        layer.groupCount = 1
        layer.colorKeys = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { counts[keys[it]]!!.toDouble() })
    }

    // One row per cell with at least one row in it. Empty cells stay blank.
    private fun bin2d(layer: BuiltLayer, stat: StatSpec.Bin2D) {
        val xv = layer.x?.numbers ?: return
        val yv = layer.y?.numbers ?: return
        val rows = (0 until layer.n).filter { xv[it].isFinite() && yv[it].isFinite() }
        if (rows.isEmpty()) { layer.n = 0; return }
        var x0 = rows.minOf { xv[it] }; var x1 = rows.maxOf { xv[it] }
        var y0 = rows.minOf { yv[it] }; var y1 = rows.maxOf { yv[it] }
        if (x0 == x1) { x0 -= 0.5; x1 += 0.5 }
        if (y0 == y1) { y0 -= 0.5; y1 += 0.5 }
        val nx = stat.binsX; val ny = stat.binsY
        val counts = IntArray(nx * ny)
        for (i in rows) {
            // The top edge belongs to the last cell.
            val cx = ((xv[i] - x0) / (x1 - x0) * nx).toInt().coerceAtMost(nx - 1)
            val cy = ((yv[i] - y0) / (y1 - y0) * ny).toInt().coerceAtMost(ny - 1)
            counts[cy * nx + cx]++
        }
        val cells = counts.indices.filter { counts[it] > 0 }
        val k = cells.size
        val wx = (x1 - x0) / nx; val wy = (y1 - y0) / ny
        layer.n = k
        layer.xStart = DoubleArray(k) { x0 + (cells[it] % nx) * wx }
        layer.xEnd = DoubleArray(k) { x0 + (cells[it] % nx + 1) * wx }
        layer.yMin = DoubleArray(k) { y0 + (cells[it] / nx) * wy }
        layer.yMax = DoubleArray(k) { y0 + (cells[it] / nx + 1) * wy }
        layer.x = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { layer.xStart!![it] + wx / 2 })
        layer.y = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { layer.yMin!![it] + wy / 2 })
        layer.groups = IntArray(k)
        layer.groupCount = 1
        layer.colorKeys = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { counts[cells[it]].toDouble() })
    }

    // One group per level. NaN rows break a level into its separate lines. The level drives the color.
    // The density on a grid that reaches three bandwidths past the data, then the contours of that grid.
    private fun density2d(layer: BuiltLayer, stat: StatSpec.Density2d) {
        val xs = layer.x?.numbers ?: return
        val ys = layer.y?.numbers ?: return
        val kde = try { io.github.yuroyami.kiteplot.stat.Kde2d(xs, ys) } catch (_: IllegalArgumentException) { layer.n = 0; return }
        val fx = xs.filter { it.isFinite() }; val fy = ys.filter { it.isFinite() }
        val x0 = fx.min() - 3 * kde.bandwidthX; val x1 = fx.max() + 3 * kde.bandwidthX
        val y0 = fy.min() - 3 * kde.bandwidthY; val y1 = fy.max() + 3 * kde.bandwidthY
        val k = stat.size
        val sx = (x1 - x0) / k; val sy = (y1 - y0) / k
        val values = FloatArray(k * k) { kde.at(x0 + (it % k + 0.5) * sx, y0 + (it / k + 0.5) * sy).toFloat() }
        contour(layer, StatSpec.Contour(io.github.yuroyami.kiteplot.ValueGrid(k, k, values), x0, x1, y0, y1, null, stat.count, stat.filled), fillLowest = false)
    }

    // [fillLowest] false leaves the band under the first level empty, as seaborn does for a density.
    private fun contour(layer: BuiltLayer, stat: StatSpec.Contour, fillLowest: Boolean = true) {
        val g = stat.grid
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (v in g.values) if (v.isFinite()) { if (v < lo) lo = v.toDouble(); if (v > hi) hi = v.toDouble() }
        val levels = stat.levels ?: if (lo < hi) {
            io.github.yuroyami.kiteplot.scale.Ticks.linear(lo, hi, stat.count).map { it.toDouble() }.filter { it > lo && it < hi }.toDoubleArray()
        } else DoubleArray(0)
        // A value at column c sits at the center of its cell, as in a raster over the same range.
        val sx = (stat.x1 - stat.x0) / g.columns
        val sy = (stat.y1 - stat.y0) / g.rows
        if (stat.filled) {
            // The bands run from the smallest value through each level to the largest value.
            val edges = (listOf(lo) + levels.toList() + listOf(hi)).distinct().toDoubleArray()
            val tris = io.github.yuroyami.kiteplot.stat.Contours.bands(g, edges)
            val keep = tris.indices.filter { tris[it].isNotEmpty() && (fillLowest || it > 0) }
            layer.meshes = keep.map { b -> DoubleArray(tris[b].size) { k -> if (k % 2 == 0) stat.x0 + (tris[b][k] + 0.5) * sx else stat.y0 + (tris[b][k] + 0.5) * sy } }
            layer.n = keep.size
            layer.x = Resolved(ScaleKind.Continuous, numbers = DoubleArray(keep.size) { stat.x0 })
            layer.y = Resolved(ScaleKind.Continuous, numbers = DoubleArray(keep.size) { stat.y0 })
            layer.extentX = doubleArrayOf(stat.x0, stat.x1)
            layer.extentY = doubleArrayOf(stat.y0, stat.y1)
            layer.groups = IntArray(keep.size) { it }
            layer.groupCount = keep.size
            layer.colorKeys = Resolved(ScaleKind.Continuous, numbers = DoubleArray(keep.size) { (edges[keep[it]] + edges[keep[it] + 1]) / 2 })
            return
        }
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        val keys = ArrayList<Double>(); val ids = ArrayList<Int>()
        for ((k, level) in levels.withIndex()) {
            for (line in io.github.yuroyami.kiteplot.stat.Contours.lines(g, level)) {
                for (p in line.indices step 2) {
                    xs += stat.x0 + (line[p] + 0.5) * sx; ys += stat.y0 + (line[p + 1] + 0.5) * sy
                    keys += level; ids += k
                }
                xs += Double.NaN; ys += Double.NaN; keys += level; ids += k
            }
        }
        layer.n = xs.size
        layer.x = Resolved(ScaleKind.Continuous, numbers = xs.toDoubleArray())
        layer.y = Resolved(ScaleKind.Continuous, numbers = ys.toDoubleArray())
        // The grid edges stay in the domain, so a contour lines up with a raster of the same grid.
        layer.path = true
        layer.extentX = doubleArrayOf(stat.x0, stat.x1)
        layer.extentY = doubleArrayOf(stat.y0, stat.y1)
        layer.yMin = null
        layer.groups = ids.toIntArray()
        layer.groupCount = levels.size
        // One level is a plain line in the series color: a colorbar for one value says nothing.
        layer.colorKeys = if (levels.size > 1) Resolved(ScaleKind.Continuous, numbers = keys.toDoubleArray()) else null
    }

    // Each group starts at (smallest value, 0) and steps up by 1/n at each value.
    private fun ecdf(layer: BuiltLayer) {
        val values = layer.x?.numbers ?: return
        val cats = layer.colorKeys?.categories
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        val ids = ArrayList<Int>(); val keys = ArrayList<String?>()
        for (g in 0 until layer.groupCount) {
            val rows = (0 until layer.n).filter { layer.groups[it] == g && values[it].isFinite() }
            if (rows.isEmpty()) continue
            val sorted = DoubleArray(rows.size) { values[rows[it]] }.also { it.sort() }
            xs += sorted[0]; ys += 0.0; ids += g; keys += cats?.get(rows[0])
            for ((k, v) in sorted.withIndex()) { xs += v; ys += (k + 1).toDouble() / sorted.size; ids += g; keys += cats?.get(rows[0]) }
        }
        layer.n = xs.size
        layer.x = Resolved(ScaleKind.Continuous, numbers = xs.toDoubleArray())
        layer.y = Resolved(ScaleKind.Continuous, numbers = ys.toDoubleArray())
        layer.groups = ids.toIntArray()
        if (cats != null) layer.colorKeys = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = layer.colorKeys?.order)
    }

    // A box per category, plus a density cut to the range of the values of that category.
    private fun violin(layer: BuiltLayer, stat: StatSpec.Density) {
        if (layer.y?.numbers == null) return
        box(layer, StatSpec.Box(1.5))
        val x = layer.x ?: return
        val raw = layer.violinSource ?: return
        layer.violins = Array(layer.n) { k ->
            val values = raw[x.categories!![k]]!!
            val finite = values.filter { it.isFinite() }
            if (finite.size < 2 || finite.min() == finite.max()) return@Array DoubleArray(0) to DoubleArray(0)
            val kde = io.github.yuroyami.kiteplot.stat.Kde(finite.toDoubleArray(), stat.bandwidth)
            kde.sample(kde.min, kde.max, 64)
        }
        layer.violinSource = null
    }

    // One box per x category, in the order of the categories.
    private fun box(layer: BuiltLayer, stat: StatSpec.Box) {
        val x = layer.x ?: return
        val y = layer.y?.numbers ?: return
        val byKey = LinkedHashMap<String, MutableList<Double>>()
        for (i in 0 until layer.n) {
            val key = x.categories?.get(i) ?: continue
            byKey.getOrPut(key) { ArrayList() } += y[i]
        }
        val keys = x.order?.filter { it in byKey } ?: byKey.keys.toList()
        val boxes = Array(keys.size) { io.github.yuroyami.kiteplot.stat.Distribution.box(byKey[keys[it]]!!.toDoubleArray(), stat.whisker) }
        if (layer.spec.mark == MarkKind.Violin) layer.violinSource = byKey.mapValues { it.value.toDoubleArray() }
        val k = keys.size
        layer.n = k
        layer.boxes = boxes
        layer.x = Resolved(ScaleKind.Category, categories = keys.toTypedArray(), order = x.order)
        // The y range covers the whiskers and the outliers.
        layer.y = Resolved(ScaleKind.Continuous, numbers = DoubleArray(k) { maxOf(boxes[it].high, boxes[it].outliers.maxOrNull() ?: Double.NEGATIVE_INFINITY) })
        layer.yMin = DoubleArray(k) { minOf(boxes[it].low, boxes[it].outliers.minOrNull() ?: Double.POSITIVE_INFINITY) }
        layer.groups = IntArray(k)
        layer.groupCount = 1
        layer.colorKeys = null
    }

    // Positions.

    private fun position(layer: BuiltLayer) {
        val pos = layer.spec.position as? PositionSpec.Stack ?: return
        val x = layer.x ?: return
        val y = layer.y?.numbers ?: return
        val keyOf: (Int) -> String? = { i ->
            when (x.kind) {
                ScaleKind.Category -> x.categories!![i]
                ScaleKind.Continuous -> x.numbers!![i].takeIf { it.isFinite() }?.toString()
                ScaleKind.Time -> x.epochMillis!![i].takeIf { it != Long.MIN_VALUE }?.toString()
            }
        }
        // Positive and negative values stack apart, on opposite sides of zero.
        val up = HashMap<String, Double>()
        val down = HashMap<String, Double>()
        val total = HashMap<String, Double>()
        if (pos.normalize) for (i in 0 until layer.n) {
            val k = keyOf(i) ?: continue
            if (y[i].isFinite()) total[k] = (total[k] ?: 0.0) + kotlin.math.abs(y[i])
        }
        val lower = DoubleArray(layer.n)
        val upper = DoubleArray(layer.n)
        for (i in 0 until layer.n) {
            val k = keyOf(i)
            val v0 = y[i]
            if (k == null || !v0.isFinite()) {
                lower[i] = Double.NaN; upper[i] = Double.NaN
                continue
            }
            val v = if (pos.normalize) total[k]!!.let { t -> if (t > 0) v0 / t else 0.0 } else v0
            val side = if (v >= 0) up else down
            val base = side[k] ?: 0.0
            lower[i] = base
            upper[i] = base + v
            side[k] = base + v
        }
        layer.yMin = lower
        layer.y = Resolved(ScaleKind.Continuous, numbers = upper)
    }

    // Scales.

    /** The job of an axis in a polar plot: it gives the angle or the radius. Null in a cartesian plot. */
    private enum class PolarRole { Angle, Radius }

    private fun polarRole(polar: CoordSpec.Polar?, isX: Boolean): PolarRole? = when {
        polar == null -> null
        isX != polar.thetaFromY -> PolarRole.Angle
        else -> PolarRole.Radius
    }

    // The x range that bars centered on their x need: half a gap more at both ends.
    private fun barRoom(layer: BuiltLayer, x: Resolved): Pair<Double, Double>? {
        if (layer.spec.mark != MarkKind.Bar || layer.xStart != null) return null
        val v = x.plainNumbers() ?: return null
        val gap = smallestStep(v) ?: return null
        return (v.filter { it.isFinite() }.min() - gap / 2) to (v.filter { it.isFinite() }.max() + gap / 2)
    }

    private fun trainPosition(axis: AxisSpec, layers: List<BuiltLayer>, diag: DiagnosticsCollector, isX: Boolean, role: PolarRole?): PositionScale {
        val parts = layers.mapNotNull { l -> (if (isX) l.x else l.y)?.let { l to it } }
        val kind = parts.firstOrNull()?.second?.kind ?: ScaleKind.Continuous
        val hasBars = layers.any { it.spec.mark == MarkKind.Bar }
        return when (kind) {
            ScaleKind.Category -> {
                val levels = LinkedHashSet<String>()
                axis.levels?.let { levels += it }
                for ((_, r) in parts) {
                    val ordered = r.order
                    if (ordered != null) levels += ordered else r.categories!!.forEach { c -> if (c != null) levels += c }
                }
                val list = levels.toList()
                val band = when {
                    // Around a circle the first and the last level are neighbors: equal slices, no padding at the ends.
                    role == PolarRole.Angle -> BandScale(list, paddingInner = if (hasBars) 0.1 else 0.0, paddingOuter = if (hasBars) 0.05 else 0.0)
                    // One level across the whole radius, as in a pie.
                    role == PolarRole.Radius && list.size <= 1 -> BandScale(list, paddingInner = 0.0, paddingOuter = 0.0)
                    hasBars || isX -> BandScale(list, paddingInner = 0.2, paddingOuter = 0.1)
                    else -> BandScale.points(list)
                }
                PositionScale.Category(band, axis.reversed)
            }
            ScaleKind.Time -> {
                var lo = Long.MAX_VALUE
                var hi = Long.MIN_VALUE
                for ((layer, r) in parts) {
                    for (v in r.epochMillis!!) if (v != Long.MIN_VALUE) { lo = minOf(lo, v); hi = maxOf(hi, v) }
                    // Bounds such as the start of a Gantt bar also widen the time domain.
                    val bounds = if (isX) listOf(layer.xStart, layer.xEnd, layer.extentX) else listOf(layer.yMin, layer.yMax, layer.extentY)
                    for (arr in bounds) arr?.forEach { if (it.isFinite()) { lo = minOf(lo, it.toLong()); hi = maxOf(hi, it.toLong()) } }
                }
                if (isX && role == null) {
                    for ((layer, r) in parts) barRoom(layer, r)?.let { (a, b) -> lo = minOf(lo, a.toLong()); hi = maxOf(hi, b.toLong()) }
                }
                axis.min?.let { lo = it.toLong() }
                axis.max?.let { hi = it.toLong() }
                if (lo > hi) { lo = 0; hi = 86_400_000L }
                PositionScale.Time(if (lo == hi) TimeScale.around(lo, hi) else TimeScale(lo, hi), axis.reversed)
            }
            ScaleKind.Continuous -> {
                val transform = axis.transform ?: ScaleTransform.Linear
                val builder = DomainBuilder(transform)
                for ((layer, r) in parts) {
                    val before = builder.build().rejectedCount
                    r.numbers!!.forEach { builder.add(it) }
                    if (isX) {
                        layer.xStart?.forEach { builder.add(it) }
                        layer.xEnd?.forEach { builder.add(it) }
                        layer.extentX?.forEach { builder.add(it) }
                    } else {
                        layer.yMin?.forEach { builder.add(it) }
                        layer.yMax?.forEach { builder.add(it) }
                        layer.extentY?.forEach { builder.add(it) }
                    }
                    val after = builder.build().rejectedCount
                    if (after > before) diag.add(layer.spec.name, if (isX) "x" else "y", DropReason.OutOfScale, after - before)
                }
                // A bar is centered on its x and spans most of the smallest gap, so the domain grows by half a gap
                // at both ends. Otherwise the first and the last bar stick out of the panel.
                if (isX && role == null && transform == ScaleTransform.Linear) {
                    for ((layer, r) in parts) barRoom(layer, r)?.let { (a, b) -> builder.add(a); builder.add(b) }
                }
                // Reference lines widen the domain so they stay in view.
                for (layer in layers) {
                    val v = layer.spec.ruleValue ?: continue
                    if ((isX && layer.spec.mark == MarkKind.VRule) || (!isX && layer.spec.mark == MarkKind.HRule)) builder.add(v)
                }
                val fills = layers.any { it.spec.mark == MarkKind.Bar || it.spec.mark == MarkKind.Area || it.spec.stat is StatSpec.Density }
                // A log scale cannot hold zero. A symlog or a square root scale can, so its bars also start at zero.
                val zeroFits = transform.accepts(0.0)
                val zero = axis.includeZero ?: when (role) {
                    PolarRole.Radius -> zeroFits
                    PolarRole.Angle -> false
                    null -> !isX && fills && zeroFits
                }
                // An angle must close the circle exactly, and a radius must reach the rim.
                // A heatmap fills the panel to its edges.
                val grids = layers.all { it.spec.mark == MarkKind.Raster || it.spec.mark == MarkKind.Tile }
                val padded = role == null && !grids && (!isX || layers.any { it.spec.mark == MarkKind.Point || it.spec.mark == MarkKind.Text || it.spec.mark == MarkKind.Custom })
                val policy = DomainPolicy(includeZero = zero, padding = if (padded) 0.05 else 0.0, nice = false)
                var domain = builder.build(policy).domain
                // Bars start at zero with no gap under them.
                if (zero && (role != null || (!isX && fills))) {
                    val lowest = layers.flatMap { l -> listOfNotNull(l.y?.numbers, l.yMin).flatMap { it.asIterable() } }.filter { it.isFinite() }.minOrNull() ?: 0.0
                    if (lowest >= 0.0) domain = Interval(0.0, domain.end)
                }
                domain = Interval(axis.min ?: domain.start, axis.max ?: domain.end)
                PositionScale.Continuous(ContinuousScale(transform, domain), axis.reversed)
            }
        }
    }

    private fun trainColor(layers: List<BuiltLayer>, theme: Theme, colormap: Colormap, first: List<String>?, names: List<String>?): ColorScales {
        val byKey = layers.filter { it.colorKeys?.kind == ScaleKind.Category }
        val byNumber = layers.filter { it.colorKeys?.kind == ScaleKind.Continuous }
        val keyed = if (byKey.isEmpty()) null else {
            val levels = LinkedHashSet<String>()
            first?.let { levels += it }
            for (l in byKey) {
                val ordered = l.colorKeys!!.order
                if (ordered != null) levels += ordered else l.colorKeys!!.categories!!.forEach { c -> if (c != null) levels += c }
            }
            ColorScales.Keyed(KeyedColors(theme.palette, levels.toList()), levels.toList())
        }
        val continuous = if (byNumber.isEmpty()) null else {
            var lo = Double.POSITIVE_INFINITY
            var hi = Double.NEGATIVE_INFINITY
            for (l in byNumber) l.colorKeys!!.numbers!!.forEach { if (it.isFinite()) { lo = minOf(lo, it); hi = maxOf(hi, it) } }
            if (lo > hi) { lo = 0.0; hi = 1.0 }
            if (lo == hi) { lo -= 0.5; hi += 0.5 }
            val kind = byNumber.firstNotNullOfOrNull { it.spec.raster?.norm } ?: ColorNorm.Linear
            val norm = when {
                kind == ColorNorm.Log && lo > 0.0 -> Norm.log(lo, hi)
                kind == ColorNorm.EqualHistogram -> Norm.equalHistogram(normSample(byNumber))
                else -> Norm.linear(lo, hi)
            }
            ColorScales.Continuous(ColorScale(norm, colormap), Interval(lo, hi))
        }
        val offset = keyed?.levels?.size ?: 0
        var series = 0
        // A plot with one palette series and no color scale uses the accent of the theme.
        // A Q-Q line with no color of its own takes the colors of the points before it.
        fun follows(l: BuiltLayer) = (l.spec.stat as? StatSpec.Qq)?.line == true && l.spec.channels[Aes.Color] == null
        val single = offset == 0 && layers.count { it.spec.channels[Aes.Color] == null && !follows(it) } == 1
        for ((li, layer) in layers.withIndex()) {
            if (follows(layer) && li > 0) {
                val lead = layers[li - 1]
                layer.seriesColor = lead.seriesColor
                val byKey = HashMap<String?, Int>()
                lead.colorKeys?.categories?.let { c -> for (i in 0 until lead.n) if (c[i] !in byKey) byKey[c[i]] = lead.colors[i] }
                layer.colors = IntArray(layer.n) { i -> byKey[layer.colorKeys?.categories?.get(i)] ?: lead.seriesColor.argb }
                continue
            }
            val ch = layer.spec.channels[Aes.Color]
            val alpha = (layer.spec.channels[Aes.Alpha] as? ChannelSpec.Constant)?.value as? Float ?: 1f
            val default = theme.accent?.takeIf { single } ?: theme.palette[offset + (names?.indexOf(layer.spec.name)?.takeIf { it >= 0 } ?: series)]
            layer.seriesColor = ((ch as? ChannelSpec.Constant)?.value as? PlotColor) ?: default
            if (ch == null) series++
            layer.colors = IntArray(layer.n) { i ->
                val c = when (ch) {
                    is ChannelSpec.Constant -> ch.value as? PlotColor ?: default
                    is ChannelSpec.Literal -> (literal(ch, layer, i) as? PlotColor) ?: default
                    // A stat can set number keys with no color channel, as a contour does for its levels.
                    is ChannelSpec.Scaled, null -> layer.colorKeys?.let { k ->
                        if (k.kind == ScaleKind.Category) k.categories!!.getOrNull(i)?.let { keyed?.keys?.colorOf(it) }.takeIf { ch != null }
                        else k.numbers?.getOrNull(i)?.let { continuous?.scale?.colorOf(it) }
                    } ?: default
                }
                if (alpha < 1f) c.withAlpha(alpha * c.alpha / 255f).argb else c.argb
            }
            if (alpha < 1f) layer.seriesColor = layer.seriesColor.withAlpha(alpha)
            val raster = layer.spec.raster
            if (raster?.grid != null && continuous != null) layer.rasterPixels = colorGrid(raster.grid, continuous.scale, alpha)
        }
        return ColorScales(keyed, continuous)
    }

    // The finite range of a grid. A log norm skips zero and negative values.
    private fun rasterRange(r: RasterSpec): DoubleArray {
        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        val positive = r.norm == ColorNorm.Log
        for (v in r.grid!!.values) if (v.isFinite() && (!positive || v > 0f)) { if (v < lo) lo = v; if (v > hi) hi = v }
        return if (lo > hi) doubleArrayOf(Double.NaN, Double.NaN) else doubleArrayOf(lo.toDouble(), hi.toDouble())
    }

    // Up to 65,536 values of the scaled layers, for a histogram norm.
    private fun normSample(layers: List<BuiltLayer>): DoubleArray {
        val out = ArrayList<Double>()
        for (l in layers) {
            val grid = l.spec.raster?.grid
            if (grid != null) {
                val step = maxOf(1, grid.values.size / 65_536)
                var i = 0
                while (i < grid.values.size) { val v = grid.values[i]; if (v.isFinite()) out += v.toDouble(); i += step }
            } else {
                l.colorKeys?.numbers?.forEach { if (it.isFinite()) out += it }
            }
        }
        return out.toDoubleArray()
    }

    private fun colorGrid(grid: ValueGrid, scale: ColorScale, alpha: Float): IntArray {
        val out = IntArray(grid.values.size)
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        for (i in out.indices) {
            val c = scale.colorOf(grid.values[i].toDouble()).argb
            out[i] = if (a >= 255) c else ((((c ushr 24) * a) / 255) shl 24) or (c and 0xFFFFFF)
        }
        return out
    }

    // A tile on a continuous or time axis spans half the smallest gap between its values on each side.
    private fun tileEdges(layer: BuiltLayer) {
        layer.x?.plainNumbers()?.let { v ->
            val half = smallestGap(v) / 2
            layer.xStart = DoubleArray(layer.n) { v[it] - half }
            layer.xEnd = DoubleArray(layer.n) { v[it] + half }
        }
        layer.y?.plainNumbers()?.let { v ->
            val half = smallestGap(v) / 2
            layer.yMin = DoubleArray(layer.n) { v[it] - half }
            layer.yMax = DoubleArray(layer.n) { v[it] + half }
        }
    }

    private fun smallestGap(v: DoubleArray): Double = smallestStep(v) ?: 1.0

    private fun literal(ch: ChannelSpec.Literal, layer: BuiltLayer, i: Int): Any? =
        if (i < layer.spec.data.size) read(ch.read, layer.spec.data, i) else null

    private fun trainSize(layers: List<BuiltLayer>, theme: Theme) {
        for (layer in layers) {
            when (val ch = layer.spec.channels[Aes.Size]) {
                is ChannelSpec.Constant -> layer.sizes = FloatArray(1) { (ch.value as? Float) ?: theme.pointSize }
                is ChannelSpec.Scaled if layer.spec.mark == MarkKind.Trail -> {
                    // A trail width is in proportion to the value, so zero is no width.
                    val r = resolveSizes(ch, layer)
                    val top = r.filter { it.isFinite() }.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0.0 } ?: 1.0
                    val max = layer.spec.lineWidth ?: 12f
                    layer.sizes = FloatArray(layer.n) { i -> if (r[i].isFinite()) (kotlin.math.abs(r[i]) / top * max).toFloat() else Float.NaN }
                }
                is ChannelSpec.Scaled -> {
                    val r = resolveSizes(ch, layer)
                    val finite = r.filter { it.isFinite() }
                    val lo = finite.minOrNull() ?: 0.0
                    val hi = finite.maxOrNull() ?: 1.0
                    // Area grows with the value, so a value twice as large looks twice as large.
                    val minArea = (theme.pointSize * 0.6).let { it * it }
                    val maxArea = (theme.pointSize * 3.0).let { it * it }
                    layer.sizes = FloatArray(layer.n) { i ->
                        val t = if (hi > lo && r[i].isFinite()) (r[i] - lo) / (hi - lo) else 0.5
                        kotlin.math.sqrt(minArea + (maxArea - minArea) * t).toFloat()
                    }
                }
                else -> Unit
            }
        }
    }

    private fun resolveSizes(ch: ChannelSpec.Scaled, layer: BuiltLayer): DoubleArray {
        val data = layer.spec.data
        if (layer.n != data.size) {
            throw PlotSpecException("the layer '${layer.spec.name}' has a stat that makes its own rows, so sizeBy has no data row to read. Remove sizeBy or the stat.")
        }
        if (ch.column != null && data is LayerData.Table) {
            val col = data.table[ch.column] as? NumericColumn ?: return DoubleArray(layer.n) { Double.NaN }
            return DoubleArray(layer.n) { col.getDouble(it) }
        }
        val fn = ch.read ?: return DoubleArray(layer.n) { Double.NaN }
        return DoubleArray(layer.n) { (read(fn, data, it) as? Number)?.toDouble() ?: Double.NaN }
    }
}

/**
 * The smallest step between neighboring values, or null with fewer than two different values. Values that differ
 * only by rounding, such as 0.3 and 0.1 + 0.2, count as one.
 */
internal fun smallestStep(values: DoubleArray): Double? {
    val s = values.filter { it.isFinite() }.sorted()
    if (s.size < 2) return null
    val least = (s.last() - s.first()) * 1e-9
    var best = Double.POSITIVE_INFINITY
    var last = s[0]
    for (k in 1 until s.size) {
        val gap = s[k] - last
        if (gap > least) { best = minOf(best, gap); last = s[k] }
    }
    return best.takeIf { it.isFinite() }
}
