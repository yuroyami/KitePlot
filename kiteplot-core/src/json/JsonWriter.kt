/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.json

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.AxisSpec
import io.github.yuroyami.kiteplot.BinCut
import io.github.yuroyami.kiteplot.BinOutput
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.ColorSteps
import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.Formula
import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.LayerData
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.SmoothMethod
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.format.BytesFormat
import io.github.yuroyami.kiteplot.format.CompactFormat
import io.github.yuroyami.kiteplot.format.CurrencyFormat
import io.github.yuroyami.kiteplot.format.DurationFormat
import io.github.yuroyami.kiteplot.format.FixedFormat
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.OrdinalFormat
import io.github.yuroyami.kiteplot.format.PercentFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.ScientificFormat
import io.github.yuroyami.kiteplot.format.SiFormat
import io.github.yuroyami.kiteplot.format.SignificantFormat
import io.github.yuroyami.kiteplot.format.ValueUnit
import io.github.yuroyami.kiteplot.levelKey
import io.github.yuroyami.kiteplot.scale.AsinhTransform
import io.github.yuroyami.kiteplot.scale.AxisBreaks
import io.github.yuroyami.kiteplot.scale.LinearTransform
import io.github.yuroyami.kiteplot.scale.LogTransform
import io.github.yuroyami.kiteplot.scale.LogitTransform
import io.github.yuroyami.kiteplot.scale.PowerTransform
import io.github.yuroyami.kiteplot.scale.ReciprocalTransform
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.SymlogTransform
import io.github.yuroyami.kiteplot.scale.TradingCalendar
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.stat.TimeStep
import io.github.yuroyami.kiteplot.text.math.MATH_CLOSE
import io.github.yuroyami.kiteplot.text.math.MATH_OPEN
import io.github.yuroyami.kiteplot.theme.LineElement
import io.github.yuroyami.kiteplot.theme.Theme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** `ConfidenceInterval` as the file says it: `confidenceInterval`. */
internal val Enum<*>.jsonName: String get() = name.replaceFirstChar { it.lowercase() }

/** The members of an object. A null value adds none. */
private class Members {
    val all = LinkedHashMap<String, JsonElement>()

    infix fun String.to(value: JsonElement?) { if (value != null) all[this] = value }
    infix fun String.to(value: String?) { if (value != null) all[this] = JsonPrimitive(value) }
    infix fun String.to(value: Number?) { if (value != null) all[this] = JsonPrimitive(value) }

    /** Adds the value only when it is not the default. */
    fun String.unless(default: Boolean, value: Boolean) { if (value != default) all[this] = JsonPrimitive(value) }
    fun <E : Enum<E>> String.unless(default: E, value: E) { if (value != default) all[this] = JsonPrimitive(value.jsonName) }
}

private inline fun obj(block: Members.() -> Unit): JsonObject = JsonObject(Members().apply(block).all)
private fun text(value: String) = JsonPrimitive(value)
private inline fun <T> Iterable<T>.array(f: (T) -> JsonElement) = JsonArray(map(f))
private fun PlotColor.json() = text(toHex())

internal class JsonWriter(private val tables: Map<String, DataTable>) {
    private val seen = ArrayList<DataTable>()

    fun plot(spec: PlotSpec): JsonObject {
        for (layer in spec.layers) (layer.data as? LayerData.Table)?.let { d -> if (seen.none { it === d.table }) seen += d.table }
        if (spec.hooks.isNotEmpty()) refuse("the plot draws with code, from drawBehindPanel or drawAbovePanel")
        return obj {
            "kiteplot" to PlotJson.VERSION
            "title" to spec.title?.let(::label)
            "subtitle" to spec.subtitle?.let(::label)
            "caption" to spec.caption?.let(::label)
            "description" to spec.description
            "coordinates" to coordinates(spec.coord)
            "x" to axis(spec.x, "x")
            "y" to axis(spec.y, "y")
            "y2" to spec.y2?.let { axis(it, "second y") ?: obj {} }
            "legend".unless(LegendPosition.Auto, spec.legend)
            "theme" to spec.theme?.let(::theme)
            "locale" to spec.locale?.let(::locale)
            "colormap" to spec.colormap?.let(::colormap)
            "colorRange" to spec.colorRange?.let { r -> if (r.min == null && r.max == null && r.center == null) null else obj { "min" to r.min; "max" to r.max; "center" to r.center } }
            "colorSteps" to spec.colorRange?.steps?.let { s ->
                when (s) {
                    is ColorSteps.Equal -> obj { "count" to s.count }
                    is ColorSteps.Quantiles -> obj { "quantiles" to s.count }
                    is ColorSteps.Edges -> obj { "edges" to s.values.array { JsonPrimitive(it) } }
                }
            }
            "categoryColors" to spec.fixedColors.takeIf { it.isNotEmpty() }?.let { c -> JsonObject(c.mapValues { it.value.json() }) }
            "colorUnit" to spec.colorUnit?.let(::unit)
            "sizeUnit" to spec.sizeUnit?.let(::unit)
            "layers" to spec.layers.array(::layer)
        }
    }

    private fun refuse(why: String): Nothing = throw PlotSpecException("this plot can not be written as JSON: $why.")

    private fun label(label: Label): JsonElement {
        val markup = label.markup
        if (MATH_OPEN !in markup) return text(markup)
        val parts = ArrayList<JsonElement>()
        var i = 0
        while (i < markup.length) {
            val open = markup.indexOf(MATH_OPEN, i).let { if (it < 0) markup.length else it }
            if (open > i) parts += text(markup.substring(i, open))
            if (open == markup.length) break
            val close = markup.indexOf(MATH_CLOSE, open).let { if (it < 0) markup.length else it }
            parts += obj { "math" to markup.substring(open + 1, close) }
            i = close + 1
        }
        return JsonArray(parts)
    }

    private fun coordinates(coord: CoordSpec): JsonElement? = when (coord) {
        is CoordSpec.Cartesian -> if (!coord.flip && !coord.equalAspect) null else obj {
            "type" to "cartesian"
            "flip".unless(false, coord.flip)
            "equalAspect".unless(false, coord.equalAspect)
        }
        is CoordSpec.Polar -> obj {
            "type" to "polar"
            "startAngle" to coord.startDegrees.takeIf { it != 0.0 }
            "clockwise".unless(true, coord.clockwise)
            "innerRadius" to coord.innerRadius.takeIf { it != 0.0 }
            "thetaFromY".unless(false, coord.thetaFromY)
        }
        is CoordSpec.Custom -> refuse("its coordinate system is code")
    }

    private fun axis(axis: AxisSpec, name: String): JsonObject? = obj {
        "title" to axis.title?.let(::label)
        "transform" to axis.transform?.let { transform(it, name) }
        "min" to axis.min
        "max" to axis.max
        axis.includeZero?.let { "includeZero" to JsonPrimitive(it) }
        "reversed".unless(false, axis.reversed)
        "visible".unless(true, axis.visible)
        "order" to axis.levels?.array(::text)
        "naturalOrder".unless(false, axis.isNatural)
        "labels".unless(true, !axis.labelsHidden)
        "timeZone" to axis.ownZone?.id
        "calendar" to axis.calendar?.let(::calendar)
        "format" to axis.format?.let { format(it, name) }
        "unit" to axis.unit?.let(::unit)
        "offset".unless(false, axis.hasOffset)
        "grid".unless(true, axis.hasGrid)
        "ticks" to axis.ticks?.let { t ->
            obj {
                "count" to t.count
                "values" to t.values?.array(::value)
                "labels" to t.labels?.array(::text)
                "minor" to t.minors
            }
        }
    }.takeIf { it.isNotEmpty() }

    private fun transform(t: ScaleTransform, axis: String): JsonElement = when (t) {
        LinearTransform -> obj { "type" to "linear" }
        LogitTransform -> obj { "type" to "logit" }
        ReciprocalTransform -> obj { "type" to "reciprocal" }
        is LogTransform -> obj { "type" to "log"; "base" to t.base.takeIf { it != 10.0 } }
        is SymlogTransform -> obj { "type" to "symlog"; "threshold" to t.threshold }
        is AsinhTransform -> obj { "type" to "asinh"; "width" to t.width }
        is PowerTransform -> obj { "type" to "power"; "exponent" to t.exponent }
        is AxisBreaks -> obj { "type" to "breaks"; "gaps" to t.breaks.array { JsonArray(listOf(JsonPrimitive(it.start), JsonPrimitive(it.end))) } }
        else -> refuse("the transform '${t.name}' of the $axis axis is code")
    }

    private fun calendar(c: TradingCalendar) = obj {
        "days" to c.days.sorted().array { text(it.jsonName.lowercase()) }
        "open" to c.open?.toString()
        "close" to c.close?.toString()
        "holidays" to c.holidays.takeIf { it.isNotEmpty() }?.sorted()?.array { text(it.toString()) }
    }

    private fun unit(u: ValueUnit) = obj { "symbol" to u.symbol; "prefix".unless(false, u.prefix) }

    private fun format(f: NumberFormat, axis: String): JsonObject {
        // Symbols that follow the locale of the plot are not in the file.
        fun of(type: String, symbols: NumberSymbols, follows: Boolean, more: Members.() -> Unit = {}) = obj {
            "type" to type
            more()
            if (!follows) "symbols" to symbols(symbols)
        }
        return when (f) {
            is FixedFormat -> of("fixed", f.symbols, f.follows) { "digits" to f.fractionDigits }
            is SignificantFormat -> of("significant", f.symbols, f.follows) { "digits" to f.digits }
            is CompactFormat -> of("compact", f.symbols, f.follows)
            is ScientificFormat -> of("scientific", f.symbols, f.follows)
            is SiFormat -> of("si", f.symbols, f.follows)
            is PercentFormat -> of("percent", f.symbols, f.follows) { "digits" to f.fractionDigits }
            is CurrencyFormat -> of("currency", f.symbols, f.follows) { "code" to f.code }
            is BytesFormat -> of("bytes", f.symbols, f.follows) { "binary".unless(true, f.binary) }
            is DurationFormat -> of("duration", f.symbols, f.follows) { "unit" to f.unit.name.lowercase() }
            is OrdinalFormat -> of("ordinal", f.symbols, f.follows)
            else -> refuse("the number format of the $axis axis is code")
        }
    }

    private fun symbols(s: NumberSymbols): JsonObject {
        val usual = NumberSymbols.English
        return obj {
            "decimal" to s.decimal.takeIf { it != usual.decimal }
            "group" to s.group.takeIf { it != usual.group }
            "minus" to s.minus.takeIf { it != usual.minus }
            "percent" to s.percent.takeIf { it != usual.percent }
            "digits" to s.digits.takeIf { it != usual.digits }
            "currency" to s.currency.takeIf { it != usual.currency }
            "groupsByTwo".unless(false, s.groupsByTwo)
            "shortForms" to s.shortForms.takeIf { it != usual.shortForms }?.array { obj { "power" to it.power; "suffix" to it.suffix } }
        }
    }

    private fun locale(locale: PlotLocale): JsonElement {
        if (locale.tag == PlotLocale.English.tag && locale != PlotLocale.English) refuse("its locale has the tag 'en' and is not the English one, so a reader can not find it")
        return text(locale.tag)
    }

    private fun colormap(c: Colormap): JsonElement = if (Colormap.named[c.name] == c) text(c.name) else obj {
        "name" to c.name
        "colors" to c.table.asList().array { PlotColor(it).json() }
        "under" to c.under.json()
        "over" to c.over.json()
        "bad" to c.bad.json()
    }

    private fun palette(p: Palette): JsonElement = if (Palette.named[p.name] == p) text(p.name) else obj { "name" to p.name; "colors" to p.colors.array { it.json() } }

    private fun theme(t: Theme): JsonElement = if (JsonNames.themes[t.name] == t) text(t.name) else obj {
        "name" to t.name
        "background" to t.background.json()
        "panelBackground" to t.panelBackground.json()
        "typography" to obj { for ((role, style) in t.typography.all()) role to style(style) }
        "axisLine" to line(t.axisLine)
        "tick" to line(t.tick)
        "tickLength" to t.tickLength
        "gridMajor" to line(t.gridMajor)
        "gridMinor" to line(t.gridMinor)
        "palette" to palette(t.palette)
        "colormap" to colormap(t.colormap)
        "shapes" to t.shapes.array { text(it.name) }
        "lineWidth" to t.lineWidth
        "pointSize" to t.pointSize
        "spacing" to t.spacing
        "dark" to JsonPrimitive(t.isDark)
        "accent" to t.accent?.json()
        "axisLabels".unless(true, t.axisLabels)
        "unselectedAlpha" to t.unselectedAlpha
    }

    private fun style(s: TextStyle) = obj {
        "size" to s.size
        "color" to s.color.json()
        "weight" to s.weight.value.takeIf { it != FontWeight.Normal.value }
        "family" to s.family
        "italic".unless(false, s.italic)
        "tabularFigures".unless(false, s.tabularFigures)
    }

    private fun line(l: LineElement) = obj { "color" to l.color.json(); "width" to l.width; "dash" to l.dash?.asList()?.array { JsonPrimitive(it) } }

    private fun layer(layer: LayerSpec): JsonObject {
        val who = "the layer '${layer.name}'"
        if (layer.custom != null) refuse("$who draws with a custom mark")
        if (layer.stream != null || layer.signal != null) refuse("$who reads a live stream or a signal, not a table")
        if (layer.raster != null || layer.shapes != null) refuse("$who holds a grid, an image or shapes, and not the name of a table")
        return obj {
            "mark" to layer.mark.jsonName
            "name" to layer.name
            // Without a name of its own, a layer has the name of its mark, and tooltips leave it out.
            "named".unless(true, layer.named)
            when (val data = layer.data) {
                is LayerData.Table -> "data" to nameOf(data.table)
                is LayerData.Rows -> "texts" to data.rows.array { row ->
                    if (row !is CharSequence) refuse("$who holds its rows and reads them with lambdas. Use a DataTable and column names")
                    if (row is Label) label(row) else label(Label(row.toString()))
                }
                LayerData.None -> {}
            }
            "channels" to layer.channels.takeIf { it.isNotEmpty() }?.let { all ->
                obj { for ((aes, channel) in all) aes.jsonName to channel(channel, aes, who) }
            }
            "stat" to stat(layer.stat, who)
            "position" to position(layer.position)
            "curve".unless(Curve.Linear, layer.curve)
            "lineWidth" to layer.lineWidth
            "dash" to layer.dash?.asList()?.array { JsonPrimitive(it) }
            "cornerRadius" to layer.barRadius.takeIf { it != 0f }
            "showInLegend".unless(true, layer.showInLegend)
            "keysInLegend".unless(true, layer.keysInLegend)
            "legendLabel" to layer.legendLabel?.let(::label)
            "at" to layer.ruleValue?.let(::value)
            "to" to layer.ruleEnd?.let(::value)
            "arrow".unless(false, layer.arrow)
            "pieLabels".unless(PieLabels.None, layer.pieLabels)
            "lineLabels".unless(false, layer.lineLabels)
            "ohlc".unless(false, layer.ohlc)
            "link" to layer.link?.jsonName
            "capWidth" to layer.capWidth.takeIf { it != 5f }
            "secondaryY".unless(false, layer.secondaryY)
            "fade" to layer.fade
            "sharesColor".unless(false, layer.sharesColor)
            "densityNorm".unless(ColorNorm.Log, layer.densityNorm)
        }
    }

    private fun nameOf(table: DataTable): String = tables.entries.firstOrNull { it.value === table }?.key
        ?: if (tables.isEmpty() && seen.size == 1) "data" else refuse("it reads a table that has no name. Give the name of each table in the tables parameter")

    private fun channel(channel: ChannelSpec, aes: Aes, who: String): JsonElement = when (channel) {
        is ChannelSpec.Constant -> obj {
            "value" to when (val v = channel.value) {
                is PlotColor -> v.json()
                is MarkerShape -> text(v.name)
                else -> value(v)
            }
        }
        is ChannelSpec.Literal -> channel.formula?.let(::formula) ?: refuse("$who reads its ${aes.jsonName} with a lambda. Use the name of a column")
        is ChannelSpec.Scaled -> when {
            channel.formula != null -> JsonObject(formula(channel.formula) + ("scale" to text(channel.kind!!.jsonName)))
            channel.column != null && channel.read == null -> if (channel.kind == null) text(channel.column) else obj { "column" to channel.column; "scale" to channel.kind.jsonName }
            else -> refuse("$who reads its ${aes.jsonName} with a lambda. Use a DataTable and the name of a column")
        }
    }

    private fun formula(f: Formula): JsonObject = when (f) {
        Formula.Itself -> obj { "formula" to "text" }
        is Formula.Plus -> obj { "formula" to "plus"; "column" to f.column; "plus" to f.plus; "times" to f.scale }
        is Formula.Rising -> obj { "formula" to "rising"; "open" to f.open; "close" to f.close; "up" to f.up.json(); "down" to f.down.json() }
    }

    private fun stat(s: StatSpec, who: String): JsonElement? = when (s) {
        StatSpec.Identity -> null
        StatSpec.InOrder -> obj { "type" to "inOrder" }
        StatSpec.Count -> obj { "type" to "count" }
        StatSpec.Cumulative -> obj { "type" to "cumulative" }
        StatSpec.Ecdf -> obj { "type" to "ecdf" }
        is StatSpec.Bin -> obj {
            "type" to "bin"
            when (val cut = s.cut) {
                BinCut.Auto -> {}
                is BinCut.Count -> "bins" to cut.bins
                is BinCut.Width -> "width" to cut.width
                is BinCut.Edges -> "edges" to cut.edges.array { JsonPrimitive(it) }
                is BinCut.Rule -> "rule" to cut.rule.jsonName
            }
            "output".unless(BinOutput.Count, s.output)
            "cumulative".unless(false, s.cumulative)
        }
        is StatSpec.Density -> obj { "type" to "density"; "bandwidth" to s.bandwidth; "points" to s.points }
        is StatSpec.Violin -> obj { "type" to "violin"; "bandwidth" to s.bandwidth }
        is StatSpec.Smooth -> obj {
            "type" to "smooth"
            "method".unless(SmoothMethod.Linear, s.method)
            "level" to s.level
            "points" to s.points
            "span" to s.span
            "degree" to s.degree
        }
        is StatSpec.Bin2D -> obj { "type" to "bin2d"; "binsX" to s.binsX; "binsY" to s.binsY }
        is StatSpec.TopN -> obj { "type" to "topN"; "max" to s.max; "other" to s.other }
        is StatSpec.Qq -> obj { "type" to "qq"; "line".unless(false, s.line) }
        is StatSpec.Summary -> obj { "type" to "summary"; "interval" to s.interval.jsonName }
        is StatSpec.Hex -> obj { "type" to "hex"; "bins" to s.bins }
        is StatSpec.Resample -> obj {
            "type" to "resample"
            when (val step = s.step) {
                is TimeStep.Fixed -> "every" to step.duration.toIsoString()
                is TimeStep.Months -> "months" to step.count
            }
            "using" to s.how.jsonName
        }
        is StatSpec.Density2d -> obj { "type" to "density2d"; "levels" to s.count; "filled".unless(false, s.filled); "size" to s.size }
        is StatSpec.Rebase -> obj { "type" to "rebase"; "base" to s.base }
        is StatSpec.Rolling -> obj { "type" to "rolling"; "window" to s.window }
        is StatSpec.Box -> obj { "type" to "box"; "whisker" to s.whisker; "notch".unless(false, s.notch) }
        is StatSpec.Contour -> refuse("$who holds a grid of values, and not the name of a table")
        is StatSpec.Sample -> refuse("$who draws a function, which is code")
        is StatSpec.Custom -> refuse("$who has a stat of its own, which is code")
    }

    private fun position(p: PositionSpec): JsonElement? = when (p) {
        PositionSpec.Identity -> null
        is PositionSpec.Stack -> obj { "type" to "stack"; "normalize".unless(false, p.normalize); "centered".unless(false, p.centered) }
        is PositionSpec.Dodge -> obj { "type" to "dodge"; "padding" to p.padding }
        is PositionSpec.Nudge -> obj { "type" to "nudge"; "right" to p.right; "up" to p.up }
        is PositionSpec.Swarm -> obj { "type" to "swarm"; "gap" to p.gap }
        is PositionSpec.Jitter -> obj { "type" to "jitter"; "width" to p.width; "height" to p.height; "seed" to p.seed }
    }

    /** A value of an axis. A number and a text stand for themselves, and the other types say what they are. */
    @OptIn(ExperimentalTime::class)
    private fun value(v: Any): JsonElement = when (v) {
        is Boolean -> JsonPrimitive(v)
        is Int -> JsonPrimitive(v)
        is Double -> if (v.isFinite()) JsonPrimitive(v) else obj { "double" to v.toString() }
        is Float -> if (v.isFinite()) obj { "float" to v } else obj { "float" to v.toString() }
        is Long -> obj { "long" to v }
        is Short -> obj { "short" to v }
        is Byte -> obj { "byte" to v }
        is Instant -> obj { "instant" to v.toString() }
        is LocalDate -> obj { "date" to v.toString() }
        is LocalDateTime -> obj { "dateTime" to v.toString() }
        is Duration -> obj { "duration" to v.toIsoString() }
        else -> text(levelKey(v))
    }
}
