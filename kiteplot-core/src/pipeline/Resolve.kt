/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.AxisSpec
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.LayerData
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.RasterSpec
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.TableRow
import io.github.yuroyami.kiteplot.data.CategoryColumn
import io.github.yuroyami.kiteplot.data.Column
import io.github.yuroyami.kiteplot.data.DateColumn
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.data.InstantColumn
import io.github.yuroyami.kiteplot.data.IntColumn
import io.github.yuroyami.kiteplot.data.LongColumn
import io.github.yuroyami.kiteplot.data.NumericColumn
import io.github.yuroyami.kiteplot.data.cellValue
import io.github.yuroyami.kiteplot.data.numberOf
import io.github.yuroyami.kiteplot.levelKey
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.markupOf
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.ExperimentalTransitionHandlerApi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant

/** Reads the data of one layer into [Rows]. */
@OptIn(ExperimentalTime::class, ExperimentalTransitionHandlerApi::class)
internal class Resolver(private val plot: PlotSpec, private val spec: LayerSpec, private val diag: DiagnosticsCollector, private val steps: Steps = Steps.None) {
    private val n = spec.data.size
    private val xZone = plot.x.zone
    private val yZone = (if (spec.secondaryY) plot.y2 ?: AxisSpec.Default else plot.y).zone

    suspend fun rows(): Rows {
        // The corners of a shape are its place on the axes.
        val shapes = spec.shapes
        fun corner(read: (PlotShape) -> Double) = shapes?.let { s -> DoubleArray(n) { read(s[it]) } }
        val x = corner { it.left }?.let { Values(it) } ?: channel(Aes.X, "x", xZone)
        val toX = corner { it.right } ?: channel(Aes.XEnd, "xEnd", xZone)?.plainNumbers()
        val toY = corner { it.top } ?: channel(Aes.YEnd, "yEnd", yZone)?.plainNumbers()
        val colorKeys = spec.raster?.grid?.let { Values(rasterRange(spec.raster)) }
            ?: (spec.channels[Aes.Color] as? ChannelSpec.Scaled)?.let { resolve(it, "color", TimeZone.UTC) }
        val shapeKeys = (spec.channels[Aes.Shape] as? ChannelSpec.Scaled)?.let { resolve(it, "shape", TimeZone.UTC) }
        // A line has one dash, so each dash needs lines of its own.
        val (groups, groupCount) = groups(colorKeys, shapeKeys?.takeIf { spec.shape.colorsByGroup })
        return Rows(
            n = n,
            x = x,
            y = corner { it.bottom }?.let { Values(it) } ?: channel(Aes.Y, "y", yZone),
            yMin = channel(Aes.YMin, "yMin", yZone)?.plainNumbers(),
            yMax = channel(Aes.YMax, "yMax", yZone)?.plainNumbers(),
            toX = toX,
            toY = toY,
            opens = channel(Aes.Open, "open", yZone)?.plainNumbers(),
            extentX = spec.shape.extentX(x) ?: toX,
            extentY = toY,
            groups = groups,
            groupCount = groupCount,
            colorKeys = colorKeys,
            shapeKeys = shapeKeys,
            sizeValues = (spec.channels[Aes.Size] as? ChannelSpec.Scaled)?.let { sizes(it) },
            labels = labels(),
            ids = (spec.channels[Aes.Key] as? ChannelSpec.Literal)?.let { ch ->
                val ids = arrayOfNulls<String>(n)
                steps.each(n) { i -> ids[i] = read(ch.read, spec.data, i)?.let { levelKey(it) } ?: i.toString() }
                ids.requireNoNulls()
            },
            path = spec.shape.inRowOrder,
        )
    }

    private suspend fun channel(aes: Aes, name: String, zone: TimeZone): Values? = spec.channels[aes]?.let { resolve(it, name, zone) }

    private suspend fun labels(): Array<String?>? = when (val ch = spec.channels[Aes.Label]) {
        is ChannelSpec.Literal -> arrayOfNulls<String>(n).also { out -> steps.each(n) { i -> out[i] = read(ch.read, spec.data, i)?.let { markupOf(it) } } }
        is ChannelSpec.Scaled -> (spec.data as? LayerData.Table)?.let { d -> arrayOfNulls<String>(n).also { out -> steps.each(n) { i -> out[i] = cellValue(d.table[ch.column!!], i)?.let { markupOf(it) } } } }
        else -> null
    }

    /**
     * One group for each pair of a `group { }` value and a color level. The groups follow the order of the color
     * levels in the legend, and then the order of their first rows.
     */
    private suspend fun groups(colorKeys: Values?, dashKeys: Values?): Pair<IntArray?, Int> {
        val byGroup = (spec.channels[Aes.Group] as? ChannelSpec.Scaled)?.let { resolve(it, "group", TimeZone.UTC).categories }
        val byColor = colorKeys?.categories
        val byDash = dashKeys?.categories
        if (byGroup == null && byColor == null && byDash == null) return null to 1
        val found = LinkedHashMap<Triple<String?, String?, String?>, Int>()
        val raw = IntArray(n)
        steps.each(n) { i -> raw[i] = found.getOrPut(Triple(byGroup?.get(i), byColor?.get(i), byDash?.get(i))) { found.size } }
        val levels = LinkedHashSet<String>()
        if (byColor != null) {
            plot.colorLevels?.let { levels += it }
            colorKeys.order?.let { levels += it }
        }
        val rank = levels.withIndex().associate { it.value to it.index }
        val sorted = found.entries.sortedBy { (key, _) -> rank[key.second] ?: Int.MAX_VALUE }
        val place = IntArray(found.size)
        for ((k, entry) in sorted.withIndex()) place[entry.value] = k
        return IntArray(n) { place[raw[it]] } to maxOf(1, found.size)
    }

    private suspend fun sizes(ch: ChannelSpec.Scaled): DoubleArray {
        val data = spec.data
        if (ch.column != null && data is LayerData.Table) {
            val column = data.table[ch.column] as? NumericColumn
            return DoubleArray(n) { column?.getDouble(it) ?: Double.NaN }
        }
        val fn = ch.read ?: return DoubleArray(n) { Double.NaN }
        return DoubleArray(n).also { out -> steps.each(n) { i -> out[i] = read(fn, data, i)?.let { v -> numberOf(v) } ?: Double.NaN } }
    }

    private suspend fun resolve(ch: ChannelSpec, name: String, zone: TimeZone): Values {
        val data = spec.data
        return when (ch) {
            is ChannelSpec.Constant -> convert(kindOfValue(ch.value), name, zone) { ch.value }
            is ChannelSpec.Literal -> convert(ScaleKind.Category, name, zone) { read(ch.read, data, it) }
            is ChannelSpec.Scaled -> when {
                ch.column != null && data is LayerData.Table -> data.table[ch.column].let { column ->
                    // A mark that needs categories takes a column of any type.
                    if (column is CategoryColumn) fromLevels(column, name)
                    else if (ch.kind == ScaleKind.Category) convert(ScaleKind.Category, name, zone) { cellValue(column, it) }
                    else fromColumn(column, name, zone)
                }
                ch.read != null -> convert(ch.kind ?: ScaleKind.Category, name, zone) { read(ch.read, data, it) }
                else -> throw PlotSpecException("channel $name of layer '${spec.name}' has no data")
            }
        }
    }

    private fun kindOfValue(v: Any): ScaleKind = when (v) {
        is Number, is Duration -> ScaleKind.Continuous
        is Instant, is LocalDate, is LocalDateTime -> ScaleKind.Time
        else -> ScaleKind.Category
    }

    private suspend fun fromColumn(column: Column, name: String, zone: TimeZone): Values = when (column) {
        is InstantColumn -> times { i -> if (column.isMissing(i)) missing(name) else TimeTickGenerator.toInstant(column.getEpoch(i), column.unit) }
        is DateColumn -> times { i -> if (column.isMissing(i)) missing(name) else LocalDate.fromEpochDays(column.getEpochDay(i)).atStartOfDayIn(zone) }
        is NumericColumn -> {
            val whole = (column as? DoubleColumn)?.whole
            val out = whole ?: DoubleArray(n)
            steps.each(n) { i -> val v = checked(column.getDouble(i), name); if (whole == null) out[i] = v }
            Values(out, column is IntColumn || column is LongColumn)
        }
        else -> {
            val first = (0 until n).firstNotNullOfOrNull { cellValue(column, it) }
            convert(if (first is Duration) ScaleKind.Continuous else ScaleKind.Category, name, zone) { cellValue(column, it) }
        }
    }

    // The column says the order of its levels. Only the levels that a row has get a place.
    private suspend fun fromLevels(column: CategoryColumn, name: String): Values {
        val used = BooleanArray(column.levels.size)
        val categories = arrayOfNulls<String>(n)
        steps.each(n) { i -> categories[i] = column.getLevel(i).also { if (it == null) diag.add(spec.name, name, DropReason.Missing) else used[column.getCode(i)] = true } }
        val ranks = column.levels.withIndex().associate { it.value to it.index.toDouble() }
        return Values(categories, column.levels.filterIndexed { i, _ -> used[i] }.distinct(), LevelRanks(column.levels, ranks))
    }

    // Each value goes into its array at once. A list of a million boxed numbers would stop a browser for tens of milliseconds to collect them.
    private suspend fun convert(kind: ScaleKind, name: String, zone: TimeZone, at: (Int) -> Any?): Values = when (kind) {
        ScaleKind.Continuous -> {
            val out = DoubleArray(n)
            var whole = true
            steps.each(n) { i ->
                val v = at(i)
                out[i] = numberIn(v, name)
                if (whole && !(v == null || v is Int || v is Long || v is Short || v is Byte)) whole = false
            }
            Values(out, whole)
        }
        ScaleKind.Time -> times { i ->
            when (val v = at(i)) {
                null -> missing(name)
                is Instant -> v
                // A date or a local date-time shows at its own wall-clock time, in the zone of the axis.
                is LocalDate -> v.atStartOfDayIn(zone)
                is LocalDateTime -> v.toInstant(zone, TransitionHandler.FIND_EARLIEST_VALID_TIME)
                is Number -> Instant.fromEpochMilliseconds(v.toLong())
                else -> null.also { diag.add(spec.name, name, DropReason.WrongType) }
            }
        }
        ScaleKind.Category -> {
            val keys = arrayOfNulls<String>(n)
            val levels = LinkedHashMap<Any, String>()
            steps.each(n) { i ->
                val v = at(i)
                if (v == null) diag.add(spec.name, name, DropReason.Missing) else keys[i] = levels.getOrPut(v) { levelKey(v) }
            }
            val order = orderOf(levels.keys.toList())
            Values(keys, order?.first, order?.second)
        }
    }

    // Enums keep the order of their declaration, and numbers and times are sorted. Null: the order of first appearance.
    private fun orderOf(levels: List<Any>): Pair<List<String>, LevelRanks>? {
        if (levels.isEmpty()) return null
        val family: Any
        val rank: (Any) -> Double
        when {
            levels.all { it is Enum<*> } -> { family = Enum::class; rank = { (it as Enum<*>).ordinal.toDouble() } }
            levels.all { it is Duration } -> { family = Duration::class; rank = { numberOf(it)!! } }
            levels.all { it is Number } -> { family = ScaleKind.Continuous; rank = { (it as Number).toDouble() } }
            levels.all { it is Instant } -> { family = ScaleKind.Time; rank = { (it as Instant).let { t -> t.epochSeconds * 1000.0 + t.nanosecondsOfSecond / 1e6 } } }
            levels.all { it is LocalDate } -> { family = LocalDate::class; rank = { (it as LocalDate).toEpochDays().toDouble() } }
            levels.all { it is LocalDateTime } -> { family = LocalDateTime::class; rank = { (it as LocalDateTime).toInstant(TimeZone.UTC).let { t -> t.epochSeconds * 1000.0 + t.nanosecondsOfSecond / 1e6 } } }
            else -> return null
        }
        val ranks = LinkedHashMap<String, Double>()
        for (level in levels.sortedBy(rank)) ranks.getOrPut(levelKey(level)) { rank(level) }
        return ranks.keys.toList() to LevelRanks(family, ranks)
    }

    private fun numberIn(v: Any?, name: String): Double = when (v) {
        null -> checked(Double.NaN, name)
        // numberOf makes a box for its result, which a long line would pay for each row.
        is Double -> checked(v, name)
        is Number -> checked(v.toDouble(), name)
        is Duration -> checked(numberOf(v)!!, name)
        else -> Double.NaN.also { diag.add(spec.name, name, DropReason.WrongType) }
    }

    // Reports a number that the plot can not draw.
    private fun checked(v: Double, name: String): Double {
        if (v.isNaN()) diag.add(spec.name, name, DropReason.Missing) else if (v.isInfinite()) diag.add(spec.name, name, DropReason.Infinite)
        return v
    }

    private fun missing(name: String): Instant? {
        diag.add(spec.name, name, DropReason.Missing)
        return null
    }

    // The unit is the coarsest one, from milliseconds down, that holds every value without rounding.
    private suspend inline fun times(at: (Int) -> Instant?): Values {
        val instants = arrayOfNulls<Instant>(n)
        steps.each(n) { i -> instants[i] = at(i) }
        var unit = EpochUnit.Milliseconds
        for (t in instants) {
            val nanos = t?.nanosecondsOfSecond ?: continue
            if (nanos % 1_000 != 0) { unit = EpochUnit.Nanoseconds; break }
            if (nanos % 1_000_000 != 0) unit = EpochUnit.Microseconds
        }
        // A Long of nanoseconds reaches 292 years from 1970.
        if (unit == EpochUnit.Nanoseconds && instants.any { it != null && abs(it.epochSeconds) > MAX_NANO_SECONDS }) unit = EpochUnit.Microseconds
        val out = LongArray(n)
        steps.each(n) { i -> out[i] = instants[i]?.let { TimeTickGenerator.fromInstant(it, unit) } ?: MISSING_TIME }
        return Values(out, unit)
    }

    // The finite range of a grid. A log norm skips zero and negative values.
    private fun rasterRange(r: RasterSpec): DoubleArray {
        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        val positive = r.norm == ColorNorm.Log
        for (v in r.grid!!.values) if (v.isFinite() && (!positive || v > 0f)) { if (v < lo) lo = v; if (v > hi) hi = v }
        return if (lo > hi) doubleArrayOf(Double.NaN, Double.NaN) else doubleArrayOf(lo.toDouble(), hi.toDouble())
    }

    companion object {
        /** True when [spec] reads durations for [aes]. The first value that is not missing tells. */
        fun holdsDurations(spec: LayerSpec, aes: Aes): Boolean {
            val ch = spec.channels[aes] as? ChannelSpec.Scaled ?: return false
            if (ch.kind == ScaleKind.Category || ch.kind == ScaleKind.Time) return false
            val data = spec.data
            return (0 until data.size).firstNotNullOfOrNull { i ->
                if (ch.column != null && data is LayerData.Table) cellValue(data.table[ch.column], i) else ch.read?.let { read(it, data, i) }
            } is Duration
        }

        private const val MAX_NANO_SECONDS = 9_200_000_000L

        /** The value that [read] returns for data row [i]. */
        fun read(read: (Any?) -> Any?, data: LayerData, i: Int): Any? = when (data) {
            is LayerData.Rows -> read(data.rows[i])
            is LayerData.Table -> read(TableRow(data.table, i))
            LayerData.None -> null
        }
    }
}
