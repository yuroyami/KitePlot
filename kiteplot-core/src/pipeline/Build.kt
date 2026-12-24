/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.AxisSpec
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.ColorRange
import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.LayerData
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.MarkerScales
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.color.ColorScale
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.KeyedColors
import io.github.yuroyami.kiteplot.color.Norm
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.data.cellValue
import io.github.yuroyami.kiteplot.data.numberOf
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.UnitFormat
import io.github.yuroyami.kiteplot.format.ValueUnit
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.levelKey
import io.github.yuroyami.kiteplot.mark.BarMark
import io.github.yuroyami.kiteplot.mark.PointMark
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scale.BandScale
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.DomainBuilder
import io.github.yuroyami.kiteplot.scale.DomainPolicy
import io.github.yuroyami.kiteplot.scale.DurationTransform
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.OpenTime
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import io.github.yuroyami.kiteplot.scale.TimeUnit
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** The trained color scales: one for category colors and one for number colors. A plot can use both. */
internal class ColorScales(val keyed: Keyed? = null, val continuous: Continuous? = null) {
    class Keyed(val keys: KeyedColors, val levels: List<String>)
    /** Colors along [domain]. With [whole], every value is a whole number, and so is every label of the colorbar. */
    class Continuous(val scale: ColorScale, val domain: Interval, val whole: Boolean = false, val symbols: NumberSymbols = NumberSymbols.English, unit: ValueUnit? = null, even: Boolean = true,
        /** True when a value lies below or above the domain, so the colorbar gets a tip in the color of such values. */
        val hasUnder: Boolean = false, val hasOver: Boolean = false, inDurations: Boolean = false,
    ) {
        /** True when the labels sit on whole parts of a minute, an hour and a day. */
        val countsTime: Boolean = inDurations && even && unit == null
        /** Writes the values with their unit or as durations, or null when they are plain numbers. */
        val format: NumberFormat? = unit?.let { UnitFormat(it, even = even, symbols = symbols) } ?: if (inDurations) NumberFormat.duration(symbols = symbols) else null
    }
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
    val markers: MarkerScales = MarkerScales(),
    val locale: PlotLocale = PlotLocale.English,
) {
    /** A number for a tooltip or a label inside the plot, with [digits] digits. */
    fun number(value: Double, digits: Int = 4): String = NumberFormat.significant(digits, locale.numbers).format(value)

    /** A value of the color scale, with its unit. */
    fun colorText(value: Double, digits: Int = 4): String =
        (color.continuous?.format as? UnitFormat)?.text(Decimal.significant(value, 12), digits) ?: number(value, digits)

    /** This plot as [layer] sees it: a secondary layer reads y from [y2]. */
    fun forLayer(layer: BuiltLayer): BuiltPlot = if (layer.spec.secondaryY && y2 != null) BuiltPlot(spec, theme, layers, x, y2, color, diagnostics, hidden, selection, y2, markers, locale) else this

    /** Whether row [i] of [layer] belongs to a hidden series. */
    fun isHidden(layer: BuiltLayer, i: Int): Boolean = layer.isHidden(i, hidden)

    /**
     * The ids of the data rows behind [keys]. A bar of a histogram gives every row in it. A key with [MarkKey.ANY_SERIES], or with the
     * series of another plot, gives its own id.
     */
    fun rowIds(keys: Set<MarkKey>): Set<String> {
        val out = LinkedHashSet<String>()
        for ((series, list) in keys.groupBy { it.series }) {
            val ids = list.mapTo(LinkedHashSet()) { it.id }
            val named = layers.filter { it.spec.name == series }
            if (named.isEmpty()) out += ids else named.forEach { out += it.dataIds(ids) }
        }
        return out
    }

    /** This plot with its stacks closed up over the series in [hidden]. */
    fun closedOver(hidden: Set<String>): BuiltPlot = if (hidden.isEmpty()) this else with(layers = layers.map { it.closedOver(hidden) })

    fun with(
        x: PositionScale = this.x, y: PositionScale = this.y, hidden: Set<String> = this.hidden, selection: Set<MarkKey> = this.selection,
        y2: PositionScale? = this.y2, layers: List<BuiltLayer> = this.layers,
    ): BuiltPlot = BuiltPlot(spec, theme, layers, x, y, color, diagnostics, hidden, selection, y2, markers, locale)
}

/** Runs the stages of a build: resolve the data, run the stats, place the groups, train the scales, paint the rows. */
internal object Builder {
    /** [locale] is the one of the host. The one of [spec] wins. */
    fun build(spec: PlotSpec, theme: Theme, live: LiveState? = null, locale: PlotLocale = PlotLocale.English): BuiltPlot {
        val locale = spec.locale ?: locale
        val diag = DiagnosticsCollector()
        val resolved = (live ?: LiveState()).apply(spec.layers.mapIndexed { i, layer -> BuiltLayer(layer, i, Resolver(spec, layer, diag).rows()) })
        checkKinds(resolved)
        val placed = resolved.map { place(it.with(rows = Stats.apply(it, spec.x.zone))) }
        // A stat can change the kind: a count of numbers makes categories.
        checkKinds(placed)

        val polar = spec.coord as? CoordSpec.Polar
        val x = trainPosition(spec.x, placed, diag, isX = true, polarRole(polar, isX = true)).inLocale(locale)
        // Function layers sample over the trained x range, then y trains with their values.
        val layers = placed.map { if (it.spec.stat is StatSpec.Sample) it.with(rows = Stats.sample(it, x)) else it }
        val secondary = if (polar == null) layers.filter { it.spec.secondaryY } else emptyList()
        val primary = layers.filter { it !in secondary }
        val y = trainPosition(spec.y, primary.ifEmpty { layers }, diag, isX = false, polarRole(polar, isX = false)).inLocale(locale)
        val y2 = if (secondary.isEmpty()) null else trainPosition(spec.y2 ?: AxisSpec.Default, secondary, diag, isX = false, null).inLocale(locale)
        val color = trainColor(layers, theme, spec.colormap ?: theme.colormap, spec.colorLevels, spec.colorRange, locale.numbers, spec.colorUnit)
        val markers = spec.markers ?: trainMarkers(layers, color, spec.sizeUnit)
        checkTicks(spec.x, x, "x")
        checkTicks(spec.y, y, "y")
        if (y2 != null) checkTicks(spec.y2 ?: AxisSpec.Default, y2, "second y")
        for (layer in layers) if (layer.spec.mark == MarkKind.SlopeRule) {
            val wrong = if (x !is PositionScale.Continuous) "x" else if ((if (layer.spec.secondaryY) y2 else y) !is PositionScale.Continuous) "y" else continue
            throw PlotSpecException("the line '${layer.spec.name}' has a slope, so the $wrong axis must hold numbers.")
        }
        checkMath(spec, diag)
        return BuiltPlot(spec, theme, paint(layers, theme, color, markers, spec.seriesNames), x, y, color, diag.build(), y2 = y2, markers = markers, locale = locale)
    }

    // The layer with its groups stacked, or with the edges that its shape needs.
    private fun place(layer: BuiltLayer): BuiltLayer {
        val position = Positions.of(layer.spec, layer.rows)
        return when {
            position is PositionSpec.Stack -> layer.with(rows = Positions.stack(layer.rows, position), position = position, unstacked = layer.rows)
            else -> layer.with(rows = layer.spec.shape.withEdges(layer.rows), position = position)
        }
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

    private fun checkKinds(layers: List<BuiltLayer>, aes: Aes, get: (BuiltLayer) -> Values?) {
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

    // Scales.

    /** The job of an axis in a polar plot: it gives the angle or the radius. Null in a cartesian plot. */
    private enum class PolarRole { Angle, Radius }

    private fun polarRole(polar: CoordSpec.Polar?, isX: Boolean): PolarRole? = when {
        polar == null -> null
        isX != polar.thetaFromY -> PolarRole.Angle
        else -> PolarRole.Radius
    }

    // The one unit of the columns that [layers] read for [aes].
    private fun columnUnit(layers: List<BuiltLayer>, aes: Aes, scale: String, wayOut: String = ""): ValueUnit? {
        val units = layers.mapNotNull { l ->
            val column = (l.spec.channels[aes] as? ChannelSpec.Scaled)?.column
            column?.let { (l.spec.data as? LayerData.Table)?.table?.unitOf(it) }
        }.distinct()
        if (units.size > 1) throw PlotSpecException("$scale shows columns in ${units.joinToString(" and ") { it.symbol }}. Convert one of them$wayOut")
        return units.firstOrNull()
    }

    // Shares of durations are plain numbers.
    private fun holdsDurations(layers: List<BuiltLayer>, aes: Aes): Boolean = layers.any {
        Resolver.holdsDurations(it.spec, aes) && !(aes == Aes.Y && (it.spec.position as? PositionSpec.Stack)?.normalize == true)
    }

    // The format of a number axis with the unit of the axis, or else of the columns that it shows.
    private fun formatOf(axis: AxisSpec, layers: List<BuiltLayer>, isX: Boolean, transform: ScaleTransform): NumberFormat? {
        val unit = axis.unit ?: columnUnit(layers, if (isX) Aes.X else Aes.Y, "the ${if (isX) "x" else "y"} axis", ", or use a second axis")
        if (unit == null) return axis.format ?: if (holdsDurations(layers, if (isX) Aes.X else Aes.Y)) NumberFormat.duration() else null
        return UnitFormat(unit, even = transform.isLinear, inner = axis.format)
    }

    private fun trainPosition(axis: AxisSpec, layers: List<BuiltLayer>, diag: DiagnosticsCollector, isX: Boolean, role: PolarRole?): PositionScale {
        val parts = layers.mapNotNull { l -> (if (isX) l.x else l.y)?.let { l to it } }
        val kind = parts.firstOrNull()?.second?.kind ?: ScaleKind.Continuous
        val hasBars = layers.any { it.spec.shape === BarMark }
        return when (kind) {
            ScaleKind.Category -> {
                // Two layers can each hold some of the levels, so their union is sorted again.
                val list = LevelRanks.join(parts.map { it.second }, axis.levels, axis.isNatural)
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
                val unit = unitFor(parts.map { it.second })
                var lo = Long.MAX_VALUE
                var hi = Long.MIN_VALUE
                fun add(t: Long) { if (t != MISSING_TIME) { lo = minOf(lo, t); hi = maxOf(hi, t) } }
                for ((layer, r) in parts) {
                    for (v in r.times!!) add(timeIn(v, r.unit, unit))
                    // Bounds such as the start of a Gantt bar also widen the time domain.
                    val bounds = if (isX) listOf(layer.xStart, layer.xEnd, layer.extentX) else listOf(layer.yMin, layer.yMax, layer.extentY)
                    for (arr in bounds) arr?.forEach { add(timeOf(it, unit)) }
                    if (isX && role == null && axis.calendar == null) layer.spec.shape.roomX(layer, r)?.let { (a, b) -> add(timeOf(a, unit)); add(timeOf(b, unit)) }
                }
                // With a calendar, the room for the first and the last bar or candle is open time.
                val open = axis.calendar?.let { OpenTime(it, unit, axis.zone) }
                if (open != null && isX && role == null) for ((layer, r) in parts) {
                    if (layer.spec.shape.roomX(layer, r) == null && layer.spec.shape.extentX(r) == null) continue
                    val at = r.times!!.filter { it != MISSING_TIME }.map { open.of(timeIn(it, r.unit, unit)) }
                    val half = (smallestStep(DoubleArray(at.size) { at[it].toDouble() }) ?: continue) / 2
                    add(open.timeAt(floor(at.min() - half).toLong()))
                    add(open.timeAt(ceil(at.max() + half).toLong()))
                }
                if (isX) for (layer in layers) (layer.spec.stat as? StatSpec.Sample)?.let { s -> s.from?.let { add(timeOf(it, unit)) }; s.to?.let { add(timeOf(it, unit)) } }
                for (v in ruleValues(layers, isX)) add(timeOf(plainTime(v, axis.zone) ?: throw wrongRule(v, isX, "times"), unit))
                // Room for whole markers at both ends, as on a number axis.
                if (role == null && axis.calendar == null && hi > lo && layers.none { it.spec.shape.fillsPanel } && layers.any { it.spec.shape.padsX }) {
                    val room = ((hi - lo) * 0.05).toLong()
                    lo -= room
                    hi += room
                }
                axis.min?.let { lo = timeOf(it, unit) }
                axis.max?.let { hi = timeOf(it, unit) }
                if (lo > hi) { lo = 0; hi = timeOf(86_400_000.0, unit) }
                val daily = parts.all { (_, r) -> TimeTickGenerator.areWholeDays(r.times!!, r.unit, axis.zone) }
                if (daily && lo == hi) { lo -= TimeUnit.Day.approxNanos / unit.nanos; hi += TimeUnit.Day.approxNanos / unit.nanos }
                PositionScale.Time(TimeScale.around(lo, hi, unit, axis.zone, axis.calendar), axis.reversed, daily)
            }
            ScaleKind.Continuous -> {
                // An axis with a format or a unit of its own counts in plain seconds.
                val inDurations = axis.format == null && axis.unit == null && holdsDurations(layers, if (isX) Aes.X else Aes.Y)
                val transform = axis.transform ?: if (inDurations) DurationTransform else ScaleTransform.Linear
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
                if (isX && role == null && transform.isLinear) {
                    for ((layer, r) in parts) layer.spec.shape.roomX(layer, r)?.let { (a, b) -> builder.add(a); builder.add(b) }
                }
                // A function shows over the whole range that it names.
                if (isX) for (layer in layers) (layer.spec.stat as? StatSpec.Sample)?.let { s -> s.from?.let { builder.add(it) }; s.to?.let { builder.add(it) } }
                // Reference lines widen the domain so they stay in view.
                for (v in ruleValues(layers, isX)) builder.add(numberOf(v) ?: throw wrongRule(v, isX, "numbers"))
                val fills = layers.any { it.fromZero }
                // A log scale cannot hold zero. A symlog or a square root scale can, so its bars also start at zero.
                val zeroFits = transform.accepts(0.0)
                val zero = axis.includeZero ?: when (role) {
                    PolarRole.Radius -> zeroFits
                    PolarRole.Angle -> false
                    null -> !isX && fills && zeroFits
                }
                // An angle must close the circle exactly, and a radius must reach the rim.
                // A heatmap fills the panel to its edges.
                val grids = layers.all { it.spec.shape.fillsPanel }
                val padded = role == null && !grids && (!isX || layers.any { it.spec.shape.padsX })
                val policy = DomainPolicy(includeZero = zero, padding = if (padded) 0.05 else 0.0, nice = false)
                var domain = builder.build(policy).domain
                // Bars start at zero with no gap under them.
                if (zero && (role != null || (!isX && fills))) {
                    val lowest = layers.flatMap { l -> listOfNotNull(l.y?.numbers, l.yMin).flatMap { it.asIterable() } }.filter { it.isFinite() }.minOrNull() ?: 0.0
                    if (lowest >= 0.0) domain = Interval(0.0, domain.end)
                }
                domain = Interval(axis.min ?: domain.start, axis.max ?: domain.end)
                // A stack of shares holds fractions of whole numbers.
                val whole = parts.all { (layer, r) -> r.whole && (isX || layer.yMax == null && r.numbers!!.all { !it.isFinite() || it == floor(it) }) }
                PositionScale.Continuous(ContinuousScale(transform, domain), axis.reversed, formatOf(axis, layers, isX, transform), whole)
            }
        }
    }

    // The finite values of the reference lines and bands on one axis.
    private fun ruleValues(layers: List<BuiltLayer>, isX: Boolean): List<Any> {
        if (layers.none { it.spec.ruleValue != null }) return emptyList()
        return layers.filter { it.spec.shape.ruleAxis == (if (isX) Aes.X else Aes.Y) }
            .flatMap { listOfNotNull(it.spec.ruleValue, it.spec.ruleEnd) }.filter { (it as? Double)?.isInfinite() != true }
    }

    private fun wrongRule(value: Any, isX: Boolean, holds: String) =
        PlotSpecException("a reference line or band sits at $value, but the ${if (isX) "x" else "y"} axis holds $holds.")

    // A tick of the wrong type would never show, so the spec is wrong.
    private fun checkTicks(axis: AxisSpec, scale: PositionScale, name: String) {
        if (scale is PositionScale.Category) return
        val wrong = axis.ticks?.values?.firstOrNull { scale.plainOf(it) == null } ?: return
        throw PlotSpecException("the $name axis has a tick at '$wrong', but it holds ${if (scale is PositionScale.Time) "times" else "numbers"}.")
    }

    // The finest unit of the layers, so no value is rounded. A coarser one when the times do not fit a Long in it.
    private fun unitFor(times: List<Values>): EpochUnit {
        val finest = maxOf(times.maxOf { it.unit }, EpochUnit.Milliseconds)
        return EpochUnit.entries.filter { it in EpochUnit.Milliseconds..finest }.asReversed().firstOrNull { unit ->
            times.all { v -> v.unit.nanos <= unit.nanos || v.times!!.all { it == MISSING_TIME || abs(it) <= Long.MAX_VALUE / 2 / (v.unit.nanos / unit.nanos) } }
        } ?: EpochUnit.Milliseconds
    }

    private val NO_MARKERS = MarkerScales()

    private fun trainMarkers(layers: List<BuiltLayer>, color: ColorScales, sizeUnit: ValueUnit?): MarkerScales {
        if (layers.none { it.rows.shapeKeys != null || it.rows.sizeValues != null }) return NO_MARKERS
        val levels = LevelRanks.join(layers.mapNotNull { it.rows.shapeKeys })
        // Colors and shapes of the same levels go in the same order, so one legend entry shows both.
        val ordered = color.keyed?.levels?.takeIf { it.toSet() == levels.toSet() } ?: levels
        val sized = layers.filter { it.spec.shape === PointMark && it.rows.sizeValues != null }
        val sizes = sized.flatMap { l -> l.rows.sizeValues!!.filter { it.isFinite() } }
        return MarkerScales(ordered, if (sizes.isEmpty()) null else Interval(sizes.min(), sizes.max()), sizeUnit ?: columnUnit(sized, Aes.Size, "the size scale"))
    }

    private fun trainColor(layers: List<BuiltLayer>, theme: Theme, colormap: Colormap, first: List<String>?, range: ColorRange?, symbols: NumberSymbols, unit: ValueUnit?): ColorScales {
        val byKey = layers.filter { it.colorKeys?.kind == ScaleKind.Category }
        val byNumber = layers.filter { it.colorKeys?.kind == ScaleKind.Continuous }
        val keyed = if (byKey.isEmpty()) null else {
            val levels = LevelRanks.join(byKey.map { it.colorKeys!! }, first)
            ColorScales.Keyed(KeyedColors(theme.palette, levels), levels)
        }
        val continuous = if (byNumber.isEmpty()) null else {
            var lo = Double.POSITIVE_INFINITY
            var hi = Double.NEGATIVE_INFINITY
            for (l in byNumber) l.colorKeys!!.numbers!!.forEach { if (it.isFinite()) { lo = minOf(lo, it); hi = maxOf(hi, it) } }
            if (lo > hi) { lo = 0.0; hi = 1.0 }
            val lowest = lo
            val highest = hi
            val center = range?.center
            if (center != null) {
                val reach = maxOf(abs(lo - center), abs(hi - center)).let { if (it > 0) it else 0.5 }
                lo = center - reach
                hi = center + reach
            }
            range?.min?.let { lo = it }
            range?.max?.let { hi = it }
            // The data can lie outside of the one end that is set.
            if (lo >= hi) { if (range?.min != null) hi = lo + 1 else if (range?.max != null) lo = hi - 1 else { lo -= 0.5; hi += 0.5 } }
            val kind = byNumber.firstNotNullOfOrNull { it.spec.raster?.norm } ?: ColorNorm.Linear
            val norm = when {
                kind == ColorNorm.Log && lo > 0.0 -> Norm.log(lo, hi)
                kind == ColorNorm.EqualHistogram -> Norm.equalHistogram(normSample(byNumber))
                center != null -> Norm.twoSlope(lo, center, hi)
                else -> Norm.linear(lo, hi)
            }
            ColorScales.Continuous(ColorScale(norm, colormap), Interval(lo, hi), byNumber.all { it.colorKeys!!.whole }, symbols, unit ?: columnUnit(byNumber, Aes.Color, "the color scale"), even = kind == ColorNorm.Linear,
                hasUnder = lowest < lo, hasOver = highest > hi, inDurations = holdsDurations(byNumber, Aes.Color))
        }
        return ColorScales(keyed, continuous)
    }

    // The layers with their colors and sizes.
    private fun paint(layers: List<BuiltLayer>, theme: Theme, scales: ColorScales, markers: MarkerScales, names: List<String>?): List<BuiltLayer> {
        val keyed = scales.keyed
        val continuous = scales.continuous
        val offset = keyed?.levels?.size ?: 0
        var series = 0
        // A plot with one palette series and no color scale uses the accent of the theme.
        fun takesPalette(l: BuiltLayer) = l.spec.channels[Aes.Color] == null && !l.spec.shape.isRule
        fun follows(l: BuiltLayer) = l.spec.sharesColor && l.spec.channels[Aes.Color] == null
        val single = offset == 0 && layers.count { takesPalette(it) && !follows(it) } == 1
        val out = ArrayList<BuiltLayer>(layers.size)
        // The color of the last layer before its opacity.
        var before = PlotColor.Black
        for (layer in layers) {
            val alpha = (layer.spec.channels[Aes.Alpha] as? ChannelSpec.Constant)?.value as? Float ?: layer.spec.shape.alpha
            fun faded(c: PlotColor) = if (alpha < 1f) c.withAlpha(alpha * c.alpha / 255f) else c
            val sizes = sizes(layer, theme, markers)
            val shapes = layer.rows.shapeKeys?.categories?.map { level -> level?.let { markers.shapeOf(it, theme) } ?: MarkerShape.Circle }
            val lead = out.lastOrNull()
            if (follows(layer) && lead != null) {
                val byKey = HashMap<String?, Int>()
                val leadKey = keyReader(lead)
                val key = keyReader(layer)
                if (leadKey != null && key != null) for (i in 0 until lead.n) byKey.getOrPut(leadKey(i)) { faded(lead.colorOf(i).withAlpha(1f)).argb }
                val colors = if (key == null || byKey.isEmpty()) IntArray(0) else IntArray(layer.n) { i -> byKey[key(i)] ?: faded(before).argb }
                out += layer.with(paint = Paint(colors, faded(before), sizes, shapes = shapes))
                continue
            }
            val ch = layer.spec.channels[Aes.Color]
            val default = if (layer.spec.shape.isRule) theme.typography.axisTitle.color else theme.accent?.takeIf { single } ?: theme.palette[offset + (names?.indexOf(layer.spec.name)?.takeIf { it >= 0 } ?: series)]
            val seriesColor = ((ch as? ChannelSpec.Constant)?.value as? PlotColor) ?: default
            before = seriesColor.withAlpha(1f)
            if (takesPalette(layer)) series++
            val keys = layer.colorKeys
            // A layer in one color keeps no color per row, which would cost 4 bytes for each of its rows.
            val plain = ch is ChannelSpec.Constant || (ch == null && keys?.kind != ScaleKind.Continuous)
            val colors = if (plain) IntArray(0) else IntArray(layer.n) { i ->
                val c = when (ch) {
                    is ChannelSpec.Constant -> default
                    is ChannelSpec.Literal -> literal(ch, layer, i) as? PlotColor ?: default
                    // A stat can set number keys with no color channel, as a contour does for its levels.
                    is ChannelSpec.Scaled, null -> when (keys?.kind) {
                        ScaleKind.Category -> if (ch == null) null else keys.categories!![i]?.let { keyed?.keys?.colorOf(it) }
                        ScaleKind.Continuous -> keys.numbers!!.getOrNull(i)?.let { continuous?.scale?.colorOf(it) }
                        else -> null
                    } ?: default
                }
                faded(c).argb
            }
            val raster = layer.spec.raster
            val pixels = if (raster?.grid != null && continuous != null) colorGrid(raster.grid, continuous.scale, alpha) else raster?.image
            out += layer.with(paint = Paint(colors, faded(seriesColor), sizes, pixels, shapes))
        }
        return out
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

    // The category that a row of [layer] has: its color level, else its group. Null for a layer with neither.
    private fun keyReader(layer: BuiltLayer): ((Int) -> String?)? {
        layer.colorKeys?.categories?.let { levels -> return { i -> levels[i] } }
        val ch = layer.spec.channels[Aes.Group] as? ChannelSpec.Scaled ?: return null
        val data = layer.spec.data
        return { i ->
            val row = layer.rows.sourceOf(i)
            when {
                row !in 0 until data.size -> null
                ch.read != null -> Resolver.read(ch.read, data, row)
                data is LayerData.Table && ch.column != null -> cellValue(data.table[ch.column], row)
                else -> null
            }?.let { levelKey(it) }
        }
    }

    // The value of the data row behind row [i]. A row that a stat made reads the first data row of its group.
    private fun literal(ch: ChannelSpec.Literal, layer: BuiltLayer, i: Int): Any? {
        val row = layer.rows.sourceOf(i)
        return if (row in 0 until layer.spec.data.size) Resolver.read(ch.read, layer.spec.data, row) else null
    }

    private fun sizes(layer: BuiltLayer, theme: Theme, markers: MarkerScales): FloatArray? {
        (layer.spec.channels[Aes.Size] as? ChannelSpec.Constant)?.let { return floatArrayOf((it.value as? Float) ?: theme.pointSize) }
        return layer.rows.sizeValues?.let { layer.spec.shape.sizes(it, layer.spec, theme, markers) }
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
