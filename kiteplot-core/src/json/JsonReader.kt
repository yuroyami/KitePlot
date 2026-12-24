/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.json

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.AxisSpec
import io.github.yuroyami.kiteplot.BinCut
import io.github.yuroyami.kiteplot.BinOutput
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.ColorRange
import io.github.yuroyami.kiteplot.ColorSteps
import io.github.yuroyami.kiteplot.CoordSpec
import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.Formula
import io.github.yuroyami.kiteplot.Label
import io.github.yuroyami.kiteplot.LayerData
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.LinkShape
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.SmoothMethod
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.SummaryInterval
import io.github.yuroyami.kiteplot.TickRule
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.columnChannel
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.ShortForm
import io.github.yuroyami.kiteplot.format.ValueUnit
import io.github.yuroyami.kiteplot.labelOf
import io.github.yuroyami.kiteplot.math
import io.github.yuroyami.kiteplot.scale.AxisBreaks
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.TradingCalendar
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.stat.Aggregate
import io.github.yuroyami.kiteplot.stat.BinRule
import io.github.yuroyami.kiteplot.stat.TimeStep
import io.github.yuroyami.kiteplot.theme.LineElement
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.theme.Typography
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.enums.enumEntries
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

internal object JsonNames {
    val themes: Map<String, Theme> by lazy { listOf(Theme.KiteLight, Theme.KiteDark, Theme.Minimal, Theme.Presentation).associateBy { it.name } }
}

/** One value of the file, with its place in it for messages. */
private class Node(val json: JsonElement, val path: String) {
    fun fail(why: String): Nothing = throw PlotSpecException("the JSON of the plot is wrong at $path: $why.")

    /** Reads this object with [block], then checks that the block asked for each of its members. */
    fun <T> obj(block: Fields.() -> T): T {
        val fields = Fields(json as? JsonObject ?: fail("expected an object"), this)
        val out = block(fields)
        fields.checkAllRead()
        return out
    }

    fun <T> list(f: (Node) -> T): List<T> = (json as? JsonArray ?: fail("expected a list")).mapIndexed { i, e -> f(Node(e, "$path[$i]")) }

    private val primitive: JsonPrimitive get() = json as? JsonPrimitive ?: fail("expected a single value")
    val isText: Boolean get() = json is JsonPrimitive && json.isString
    fun text(): String = primitive.let { if (it.isString) it.content else fail("expected a text") }
    fun double(): Double = primitive.takeIf { !it.isString }?.doubleOrNull ?: fail("expected a number")
    fun float(): Float = primitive.takeIf { !it.isString }?.floatOrNull ?: fail("expected a number")
    fun int(): Int = primitive.takeIf { !it.isString }?.let { it.intOrNull ?: it.doubleOrNull?.takeIf { d -> d == d.toInt().toDouble() }?.toInt() } ?: fail("expected a whole number")
    fun long(): Long = primitive.takeIf { !it.isString }?.longOrNull ?: fail("expected a whole number")
    fun boolean(): Boolean = primitive.takeIf { !it.isString }?.booleanOrNull ?: fail("expected true or false")

    /** Runs [parse] on the text and turns its error into one that says where. */
    fun <T> parsed(what: String, parse: (String) -> T): T {
        val text = text()
        return try { parse(text) } catch (e: IllegalArgumentException) { fail("'$text' is not $what") }
    }

    inline fun <reified E : Enum<E>> enum(): E {
        val name = text()
        return enumEntries<E>().firstOrNull { it.jsonName == name } ?: fail("'$name' is none of ${enumEntries<E>().joinToString { it.jsonName }}")
    }
}

/** The members of one object. */
private class Fields(private val json: JsonObject, private val at: Node) {
    private val read = HashSet<String>()

    val names: Set<String> get() = json.keys
    fun fail(why: String): Nothing = at.fail(why)
    fun optional(name: String): Node? {
        read += name
        return json[name]?.let { Node(it, "${at.path}.$name") }
    }

    operator fun get(name: String): Node = optional(name) ?: at.fail("'$name' is missing")
    fun flag(name: String, default: Boolean): Boolean = optional(name)?.boolean() ?: default
    inline fun <reified E : Enum<E>> enum(name: String, default: E): E = optional(name)?.enum<E>() ?: default

    fun checkAllRead() {
        val unknown = json.keys - read
        if (unknown.isNotEmpty()) at.fail("there is no setting ${unknown.joinToString { "'$it'" }}")
    }
}

internal class JsonReader(private val tables: Map<String, DataTable>, private val locales: (String) -> PlotLocale?) {
    fun plot(text: String): PlotSpec {
        val tree = try { Json.parseToJsonElement(text) } catch (e: SerializationException) { throw PlotSpecException("the plot is not JSON: ${e.message}") }
        val root = Node(tree, "$")
        // The version comes first, because a newer file can have any other error.
        val version = (tree as? JsonObject)?.get("kiteplot")?.let { Node(it, "$.kiteplot").int() } ?: root.fail("'kiteplot' is missing. It holds the version of the format, ${PlotJson.VERSION}")
        if (version !in 1..PlotJson.VERSION) throw PlotSpecException("the file has version $version of the format, and this KitePlot reads up to ${PlotJson.VERSION}")
        return try { root.obj { plot() } } catch (e: PlotSpecException) { throw e } catch (e: IllegalArgumentException) {
            // A check of the plot itself, such as a trading day that closes before it opens.
            throw PlotSpecException("the JSON of the plot has a wrong value: ${e.message}")
        }
    }

    private fun Fields.plot(): PlotSpec {
        get("kiteplot")
        // An editor reads the schema from here.
        optional("\$schema")
        val range = optional("colorRange")?.obj { ColorRange(optional("min")?.double(), optional("max")?.double(), optional("center")?.double()) }
        val steps = optional("colorSteps")?.obj {
            optional("count")?.let { ColorSteps.Equal(it.int()) } ?: optional("quantiles")?.let { ColorSteps.Quantiles(it.int()) }
                ?: ColorSteps.Edges(get("edges").list { it.double() })
        }
        if (steps != null && (steps.count < 1 || (steps is ColorSteps.Edges && steps.values.zipWithNext().any { (a, b) -> a >= b }))) fail("the color steps need a count of 1 or more, or edges that rise")
        val layers = get("layers").list(::layer)
        layers.groupBy { it.name }.values.firstOrNull { it.size > 1 }?.let { fail("two layers are named '${it[0].name}'") }
        return PlotSpec(
            title = optional("title")?.let(::label), subtitle = optional("subtitle")?.let(::label), caption = optional("caption")?.let(::label),
            theme = optional("theme")?.let(::theme), layers = layers, x = axis("x"), y = axis("y"),
            legend = enum("legend", LegendPosition.Auto), coord = coordinates(), colormap = optional("colormap")?.let(::colormap),
            description = optional("description")?.text(), y2 = if ("y2" in names) axis("y2") else null,
            colorRange = if (range == null && steps == null) null else (range ?: ColorRange(null, null, null)).copy(steps = steps),
            locale = optional("locale")?.let { n -> n.text().let { tag -> locales(tag) ?: PlotLocale.English.takeIf { it.tag == tag } ?: n.fail("there is no locale for '$tag'. Give it in the locales parameter") } },
            colorUnit = optional("colorUnit")?.let(::unit), sizeUnit = optional("sizeUnit")?.let(::unit),
            fixedColors = optional("categoryColors")?.obj { names.associateWith { color(get(it)) } } ?: emptyMap(),
        )
    }

    private fun color(n: Node): PlotColor = n.parsed("a color such as #1f77b4 or #801f77b4") { require(it.startsWith("#")); PlotColor.hex(it) }

    private fun label(n: Node): Label = if (n.isText) labelOf(n.text()) else
        labelOf(*n.list { part -> if (part.isText) part.text() else part.obj { math(get("math").text()) } }.toTypedArray<CharSequence>())

    private fun Fields.coordinates(): CoordSpec = optional("coordinates")?.obj {
        when (val type = get("type").text()) {
            "cartesian" -> CoordSpec.Cartesian(flag("flip", false), flag("equalAspect", false))
            "polar" -> CoordSpec.Polar(optional("startAngle")?.double() ?: 0.0, flag("clockwise", true), optional("innerRadius")?.double() ?: 0.0, flag("thetaFromY", false))
            else -> get("type").fail("'$type' is not cartesian or polar")
        }
    } ?: CoordSpec.Cartesian(flip = false, equalAspect = false)

    private fun Fields.axis(name: String): AxisSpec = optional(name)?.obj {
        AxisSpec(
            title = optional("title")?.let(::label), transform = optional("transform")?.let(::transform),
            min = optional("min")?.double(), max = optional("max")?.double(), includeZero = optional("includeZero")?.boolean(),
            reversed = flag("reversed", false), visible = flag("visible", true), levels = optional("order")?.list { it.text() },
            labelsHidden = !flag("labels", true), ownZone = optional("timeZone")?.let(::zone), format = optional("format")?.let(::format),
            ticks = optional("ticks")?.obj {
                val values = optional("values")?.list(::value)
                val labels = optional("labels")?.list { it.text() }
                if (labels != null && labels.size != values?.size) fail("there are ${values?.size ?: 0} values and ${labels.size} labels")
                TickRule(optional("count")?.int(), values, labels, optional("minor")?.int())
            },
            calendar = optional("calendar")?.obj {
                TradingCalendar(
                    optional("days")?.list { d -> d.text().let { t -> DayOfWeek.entries.firstOrNull { it.name.lowercase() == t } ?: d.fail("'$t' is not a day of the week") } }?.toSet() ?: TradingCalendar().days,
                    optional("open")?.parsed("a time") { LocalTime.parse(it) }, optional("close")?.parsed("a time") { LocalTime.parse(it) },
                    optional("holidays")?.list { h -> h.parsed("a date") { LocalDate.parse(it) } }?.toSet() ?: emptySet(),
                )
            },
            hasGrid = flag("grid", true), unit = optional("unit")?.let(::unit), isNatural = flag("naturalOrder", false), hasOffset = flag("offset", false),
        )
    } ?: AxisSpec.Default

    private fun zone(n: Node): TimeZone = n.text().let { id ->
        if (id == TimeZone.UTC.id) TimeZone.UTC else try { TimeZoneContext.System.get(id) } catch (e: IllegalArgumentException) { n.fail("this device does not know the time zone '$id'") }
    }

    private fun transform(n: Node): ScaleTransform = n.obj {
        when (val type = get("type").text()) {
            "linear" -> ScaleTransform.Linear
            "logit" -> ScaleTransform.Logit
            "reciprocal" -> ScaleTransform.Reciprocal
            "log" -> ScaleTransform.log(optional("base")?.double() ?: 10.0)
            "symlog" -> ScaleTransform.symlog(optional("threshold")?.double() ?: 1.0)
            "asinh" -> ScaleTransform.asinh(optional("width")?.double() ?: 1.0)
            "power" -> ScaleTransform.power(get("exponent").double())
            "breaks" -> AxisBreaks(get("gaps").list { g -> g.list { it.double() }.let { if (it.size == 2) Interval(it[0], it[1]) else g.fail("a gap has two ends") } })
            else -> get("type").fail("there is no transform '$type'")
        }
    }

    private fun unit(n: Node): ValueUnit = n.obj { ValueUnit(get("symbol").text(), flag("prefix", false)) }

    private fun format(n: Node): NumberFormat = n.obj {
        val symbols = optional("symbols")?.obj {
            val usual = NumberSymbols.English
            NumberSymbols(
                optional("decimal")?.text() ?: usual.decimal, optional("group")?.text() ?: usual.group, optional("minus")?.text() ?: usual.minus,
                optional("percent")?.text() ?: usual.percent, optional("digits")?.text() ?: usual.digits,
                optional("shortForms")?.list { f -> f.obj { ShortForm(get("power").int(), get("suffix").text()) } } ?: usual.shortForms,
                optional("currency")?.text() ?: usual.currency, flag("groupsByTwo", false),
            )
        }
        when (val type = get("type").text()) {
            "fixed" -> NumberFormat.fixed(optional("digits")?.int(), symbols)
            "significant" -> NumberFormat.significant(get("digits").int(), symbols)
            "compact" -> NumberFormat.compact(symbols)
            "scientific" -> NumberFormat.scientific(symbols)
            "si" -> NumberFormat.si(symbols)
            "percent" -> NumberFormat.percent(optional("digits")?.int(), symbols)
            "currency" -> NumberFormat.currency(get("code").text(), symbols)
            "bytes" -> NumberFormat.bytes(flag("binary", true), symbols)
            "duration" -> NumberFormat.duration(get("unit").let { u -> u.text().let { t -> DurationUnit.entries.firstOrNull { it.name.lowercase() == t } ?: u.fail("'$t' is not a unit of time") } }, symbols)
            "ordinal" -> NumberFormat.ordinal(symbols)
            else -> get("type").fail("there is no number format '$type'")
        }
    }

    private fun colormap(n: Node): Colormap = if (n.isText) n.text().let { Colormap.named[it] ?: n.fail("there is no colormap '$it'. Give an object with a name and colors") } else n.obj {
        val colors = get("colors").list(::color)
        if (colors.isEmpty()) fail("a colormap needs one color or more")
        Colormap.ofTable(
            get("name").text(), IntArray(colors.size) { colors[it].argb }, optional("under")?.let(::color) ?: colors.first(), optional("over")?.let(::color) ?: colors.last(),
            optional("bad")?.let(::color) ?: PlotColor.Transparent,
        )
    }

    private fun palette(n: Node): Palette = if (n.isText) n.text().let { Palette.named[it] ?: n.fail("there is no palette '$it'. Give an object with a name and colors") } else
        n.obj { Palette(get("name").text(), get("colors").list(::color)) }

    private fun theme(n: Node): Theme = if (n.isText) n.text().let { JsonNames.themes[it] ?: n.fail("there is no theme '$it'") } else n.obj {
        val t = get("typography").obj {
            Typography(
                style("title"), style("subtitle"), style("caption"), style("axisTitle"), style("tickLabel"), style("legend"), style("dataLabel"), style("annotation"), style("tooltip"),
            )
        }
        Theme(
            get("name").text(), color(get("background")), color(get("panelBackground")), t, line("axisLine"), line("tick"), get("tickLength").float(),
            line("gridMajor"), line("gridMinor"), palette(get("palette")), colormap(get("colormap")), get("shapes").list { shape(it) },
            get("lineWidth").float(), get("pointSize").float(), get("spacing").float(), get("dark").boolean(), optional("accent")?.let(::color),
            flag("axisLabels", true), optional("unselectedAlpha")?.float() ?: 0.25f,
        )
    }

    private fun shape(n: Node): MarkerShape = MarkerShape(n.text())

    private fun Fields.style(name: String): TextStyle = get(name).obj {
        TextStyle(get("size").float(), color(get("color")), optional("weight")?.let { FontWeight(it.int()) } ?: FontWeight.Normal, optional("family")?.text(), flag("italic", false), flag("tabularFigures", false))
    }

    private fun Fields.line(name: String): LineElement = get(name).obj { LineElement(color(get("color")), get("width").float(), dash()) }
    private fun Fields.dash(): FloatArray? = optional("dash")?.list { it.float() }?.toFloatArray()

    private fun layer(n: Node): LayerSpec = n.obj {
        val mark = get("mark").enum<MarkKind>()
        if (mark in CODE_MARKS) get("mark").fail("the mark '${mark.jsonName}' has no JSON form")
        val table = optional("data")?.let { d -> d.text().let { tables[it] ?: d.fail("there is no table '$it'. The tables are ${tables.keys}") } }
        val texts = optional("texts")?.list(::label)
        LayerSpec(
            name = get("name").text(), mark = mark,
            data = if (table != null) LayerData.Table(table) else if (texts != null) LayerData.Rows(texts) else LayerData.None,
            channels = optional("channels")?.obj { names.associate { name -> aes(name) to channel(get(name), aes(name), table) } } ?: emptyMap(),
            stat = optional("stat")?.let(::stat) ?: StatSpec.Identity, position = optional("position")?.let(::position) ?: PositionSpec.Identity,
            curve = enum("curve", Curve.Linear), lineWidth = optional("lineWidth")?.float(), dash = dash(), barRadius = optional("cornerRadius")?.float() ?: 0f,
            showInLegend = flag("showInLegend", true), ruleValue = optional("at")?.let(::value), arrow = flag("arrow", false),
            pieLabels = enum("pieLabels", PieLabels.None), lineLabels = flag("lineLabels", false), ohlc = flag("ohlc", false), link = optional("link")?.enum<LinkShape>(),
            capWidth = optional("capWidth")?.float() ?: 5f, secondaryY = flag("secondaryY", false), legendLabel = optional("legendLabel")?.let(::label), fade = optional("fade")?.float(),
            ruleEnd = optional("to")?.let(::value), keysInLegend = flag("keysInLegend", true), named = flag("named", true), sharesColor = flag("sharesColor", false),
            densityNorm = enum("densityNorm", ColorNorm.Log),
        )
    }

    private fun Fields.aes(name: String): Aes = Aes.entries.firstOrNull { it.jsonName == name } ?: fail("there is no channel '$name'")

    private fun channel(n: Node, aes: Aes, table: DataTable?): ChannelSpec {
        // The check of the marks: the column is there, and it holds what the scale needs.
        fun column(at: Node, kind: ScaleKind?): ChannelSpec = try { columnChannel(table ?: at.fail("a layer with a column needs 'data'"), at.text(), kind) } catch (e: PlotSpecException) {
            if (table == null) throw e else at.fail(e.message!!.removeSuffix("."))
        }
        if (n.isText) return column(n, null)
        return n.obj {
            when {
                "value" in names -> ChannelSpec.Constant(when (aes) {
                    Aes.Color -> color(get("value"))
                    Aes.Shape -> shape(get("value"))
                    Aes.Size, Aes.Alpha -> get("value").let { (it.json as? JsonObject)?.let { _ -> value(it) } ?: it.float() }
                    else -> value(get("value"))
                })
                "formula" in names -> {
                    fun number(name: String) = get(name).also { column(it, ScaleKind.Continuous) }.text()
                    when (val type = get("formula").text()) {
                        "text" -> ChannelSpec.Literal(Formula.Itself)
                        "plus" -> ChannelSpec.Scaled(Formula.Plus(number("column"), number("plus"), optional("times")?.double() ?: 1.0), enum("scale", ScaleKind.Continuous))
                        "rising" -> ChannelSpec.Literal(Formula.Rising(number("open"), number("close"), color(get("up")), color(get("down"))))
                        else -> get("formula").fail("there is no formula '$type'")
                    }
                }
                else -> column(get("column"), optional("scale")?.enum<ScaleKind>())
            }
        }
    }

    private fun stat(n: Node): StatSpec = n.obj {
        when (val type = get("type").text()) {
            "inOrder" -> StatSpec.InOrder
            "count" -> StatSpec.Count
            "cumulative" -> StatSpec.Cumulative
            "ecdf" -> StatSpec.Ecdf
            "bin" -> StatSpec.Bin(
                optional("bins")?.let { BinCut.Count(it.atLeast(1)) } ?: optional("width")?.let { BinCut.Width(it.double()) } ?: optional("edges")?.let { e -> BinCut.Edges(e.list { it.double() }) }
                    ?: optional("rule")?.let { BinCut.Rule(it.enum<BinRule>()) } ?: BinCut.Auto,
                enum("output", BinOutput.Count), flag("cumulative", false),
            )
            "density" -> StatSpec.Density(optional("bandwidth")?.double(), get("points").atLeast(2))
            "violin" -> StatSpec.Violin(optional("bandwidth")?.double())
            "smooth" -> StatSpec.Smooth(optional("level")?.double(), get("points").atLeast(2), enum("method", SmoothMethod.Linear), optional("span")?.double() ?: 0.75, optional("degree")?.atLeast(1) ?: 2)
            "bin2d" -> StatSpec.Bin2D(get("binsX").atLeast(1), get("binsY").atLeast(1))
            "topN" -> StatSpec.TopN(get("max").atLeast(2), get("other").text())
            "qq" -> StatSpec.Qq(flag("line", false))
            "summary" -> StatSpec.Summary(get("interval").enum<SummaryInterval>())
            "hex" -> StatSpec.Hex(get("bins").atLeast(1))
            "resample" -> StatSpec.Resample(
                optional("months")?.let { TimeStep.months(it.int()) } ?: TimeStep.of(get("every").parsed("a duration such as PT15M") { Duration.parseIsoString(it) }), get("using").enum<Aggregate>(),
            )
            "density2d" -> StatSpec.Density2d(get("levels").atLeast(1), flag("filled", false), get("size").atLeast(8))
            "rebase" -> StatSpec.Rebase(get("base").double())
            "rolling" -> StatSpec.Rolling(get("window").atLeast(1))
            "box" -> StatSpec.Box(get("whisker").double(), flag("notch", false))
            else -> get("type").fail("there is no stat '$type'")
        }
    }

    private fun Node.atLeast(least: Int): Int = int().also { if (it < least) fail("$it is below $least") }

    private fun position(n: Node): PositionSpec = n.obj {
        when (val type = get("type").text()) {
            "stack" -> PositionSpec.Stack(flag("normalize", false), flag("centered", false))
            "dodge" -> PositionSpec.Dodge(get("padding").float())
            "nudge" -> PositionSpec.Nudge(get("right").float(), get("up").float())
            "swarm" -> PositionSpec.Swarm(get("gap").float())
            "jitter" -> PositionSpec.Jitter(get("width").float(), get("height").float(), get("seed").int())
            else -> get("type").fail("there is no position '$type'")
        }
    }

    @OptIn(ExperimentalTime::class)
    private fun value(n: Node): Any {
        if (n.isText) return n.text()
        if (n.json is JsonPrimitive) return n.json.booleanOrNull ?: n.json.intOrNull ?: n.double()
        return n.obj {
            val type = names.singleOrNull() ?: fail("expected one of date, dateTime, instant, duration, long, float, double, short and byte")
            val v = get(type)
            when (type) {
                "date" -> v.parsed("a date") { LocalDate.parse(it) }
                "dateTime" -> v.parsed("a date with a time") { LocalDateTime.parse(it) }
                "instant" -> v.parsed("an instant") { Instant.parse(it) }
                "duration" -> v.parsed("a duration such as PT15M") { Duration.parseIsoString(it) }
                "long" -> v.long()
                "short" -> v.int().toShort()
                "byte" -> v.int().toByte()
                "float" -> if (v.isText) v.parsed("a number") { it.toFloat() } else v.float()
                "double" -> if (v.isText) v.parsed("a number") { it.toDouble() } else v.double()
                else -> fail("there is no type '$type'")
            }
        }
    }

    private companion object {
        val CODE_MARKS = setOf(MarkKind.Function, MarkKind.Raster, MarkKind.Stream, MarkKind.StreamRaster, MarkKind.Signal, MarkKind.Shape, MarkKind.Custom)
    }
}
