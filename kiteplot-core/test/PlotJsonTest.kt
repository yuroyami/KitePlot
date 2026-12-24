/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DateColumn
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.StringColumn
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.json.PlotJson
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scale.AxisBreaks
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.TradingCalendar
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.stat.Aggregate
import io.github.yuroyami.kiteplot.stat.BinRule
import io.github.yuroyami.kiteplot.stat.TimeStep
import io.github.yuroyami.kiteplot.format.ShortForm
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.theme.Typography
import io.github.yuroyami.kiteplot.theme.Theme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.Instant

@OptIn(ExperimentalKitePlotApi::class)
class PlotJsonTest {
    private val spec = PlotJsonExamples

    @Test
    fun everyPlotWithColumnNamesSurvivesAWriteAndARead() {
        for ((name, plot) in spec.all) {
            val json = PlotJson.write(plot, spec.tables)
            val back = PlotJson.read(json, spec.tables)
            for (i in plot.layers.indices) assertEquals(plot.layers[i], back.layers[i], "$name, layer $i:\n$json")
            assertEquals(plot, back, "$name:\n$json")
            assertEquals(json, PlotJson.write(back, spec.tables), name)
            assertEquals(PlotPipeline().scene(plot, 400f, 300f).dump(), PlotPipeline().scene(back, 400f, 300f).dump(), name)
        }
    }

    @Test
    fun aSmallPlotIsShortToRead() {
        val plot = plot { title = "Prices"; line(spec.table, x = "x", y = "y") { name = "Price" } }
        assertEquals(
            """{"kiteplot":1,"title":"Prices","layers":[{"mark":"line","name":"Price","data":"data","channels":{"x":"x","y":"y"}}]}""",
            PlotJson.write(plot, indent = false),
        )
        assertEquals(plot, PlotJson.read(PlotJson.write(plot), spec.table))
    }

    private fun refused(part: String, plot: PlotSpec) {
        val message = assertFailsWith<PlotSpecException> { PlotJson.write(plot, spec.tables) }.message!!
        assertTrue(part in message, message)
    }

    @Test
    fun aPlotWithCodeOrDataInsideIsAClearError() {
        val rows = listOf(1.0, 2.0)
        refused("the layer 'a' holds its rows", plot { line(rows, { it }, { it }) { name = "a" } })
        refused("the layer 'b' reads its color with a lambda", plot { point(spec.table, "x", "y") { name = "b"; color { PlotColor.Black } } })
        refused("the layer 'f' draws a function", plot { function(0.0, 1.0, style = { name = "f" }) { it } })
        refused("holds a grid", plot { raster(ValueGrid.of(2, 2) { c, r -> c + r }) })
        refused("the number format of the x axis is code", plot { point(spec.table, "x", "y"); xAxis { format(Own) } })
        val other = DataTable.of("x" to DoubleColumn(doubleArrayOf(1.0)))
        refused("a table that has no name", plot { point(other, "x", "x") })
    }

    @OptIn(KitePlotExtensionApi::class)
    private object Own : NumberFormat() {
        override fun format(value: io.github.yuroyami.kiteplot.format.Decimal): String = "?"
    }

    private fun wrong(part: String, json: String) {
        val message = assertFailsWith<PlotSpecException>(json) { PlotJson.read(json, spec.tables) }.message!!
        assertTrue(part in message, message)
    }

    @Test
    fun aWrongFileSaysWhere() {
        fun layer(text: String) = """{"kiteplot":1,"layers":[{"mark":"point","name":"a","data":"sales",$text}]}"""
        wrong("not JSON", "{")
        wrong("'kiteplot' is missing", "{}")
        wrong("has version 2", """{"kiteplot":2,"news":true}""")
        wrong("$.layers[0].channels.x: the table has no column 'day'", layer(""""channels":{"x":"day"}"""))
        wrong("$.layers[0]: there is no setting 'colour'", layer(""""colour":"red""""))
        wrong("$.layers[0].stat.type: there is no stat 'median'", layer(""""stat":{"type":"median"}"""))
        wrong("$.layers[0].stat.bins: 0 is below 1", layer(""""stat":{"type":"hex","bins":0}"""))
        wrong("$.layers[0].channels.color.value: 'red' is not a color", layer(""""channels":{"color":{"value":"red"}}"""))
        wrong("must hold numbers", layer(""""channels":{"x":{"column":"group","scale":"continuous"}}"""))
        wrong("$.layers[0].curve: 'wavy' is none of linear", layer(""""curve":"wavy""""))
        wrong("$.layers[0].data: there is no table 'x'", """{"kiteplot":1,"layers":[{"mark":"line","name":"a","data":"x"}]}""")
        wrong("two layers are named 'a'", """{"kiteplot":1,"layers":[{"mark":"line","name":"a"},{"mark":"line","name":"a"}]}""")
        wrong("the mark 'signal' has no JSON form", """{"kiteplot":1,"layers":[{"mark":"signal","name":"a"}]}""")
        wrong("a wrong value: a session must open before it closes", """{"kiteplot":1,"x":{"calendar":{"open":"17:00","close":"09:00"}},"layers":[]}""")
        wrong("there is no locale for 'de'", """{"kiteplot":1,"locale":"de","layers":[]}""")
    }

    @Test
    fun aLocaleIsWrittenByItsTag() {
        val german = PlotLocale("de", NumberSymbols(decimal = ",", group = "."))
        val plot = plot { locale = german; point(spec.table, "x", "y") }
        assertEquals(plot, PlotJson.read(PlotJson.write(plot), mapOf("data" to spec.table), locales = { tag -> german.takeIf { tag == "de" } }))
    }
}

/** Plots that use every setting that the JSON format holds. */
@OptIn(ExperimentalKitePlotApi::class)
internal object PlotJsonExamples {
    private val y = DoubleArray(40) { 5 + it % 7 + it * 0.1 }
    val table = DataTable.of(
        "x" to DoubleColumn(DoubleArray(40) { it * 0.5 }), "y" to DoubleColumn(y),
        "low" to DoubleColumn(DoubleArray(40) { y[it] - 1 - it % 3 }), "high" to DoubleColumn(DoubleArray(40) { y[it] + 1 + it % 2 }),
        "close" to DoubleColumn(DoubleArray(40) { y[it] + (it % 3 - 1) * 0.5 }), "group" to StringColumn(List(40) { if (it % 3 == 0) "a" else "b" }),
    ).withUnit("y", "m")
    val days = DataTable.of("day" to DateColumn(IntArray(40) { 20_000 + it * 9 }), "y" to DoubleColumn(y))
    val tables = mapOf("sales" to table, "days" to days)

    private fun one(block: CartesianScope.() -> Unit) = plot(block)

    private val marks: Map<String, PlotSpec> = mapOf(
        "point" to one { point(table, "x", "y") { colorBy("group"); sizeBy("high"); shapeBy("group"); alpha(0.5f) } },
        "point with fixed looks" to one { point(table, "x", "y") { size(9f); shape(MarkerShape.Star); color(PlotColor.hex("#80112233")) } },
        "line" to one { line(table, "x", "y") { group("group"); dash(6f, 3f); lineWidth = 3f; curve(Curve.Monotone); dashBy("group") } },
        "area" to one { area(table, "x", "y") { yMin("low") } },
        "bar" to one { bar(table, "group", "y") { colorBy("group"); stack() } },
        "text" to one { text(table, "x", "y") { label("group"); nudge(4f, 2f) } },
        "histogram" to one { histogram(table, "y", bins = 5, output = BinOutput.Density) },
        "histogram by a rule" to one { histogram(table, "y") { rule(BinRule.entries.first()) } },
        "histogram by width" to one { histogram(table, "y") { binWidth(2.0); cumulative() } },
        "histogram by edges" to one { histogram(table, "y") { edges(listOf(4.0, 8.0, 16.0)) } },
        "density" to one { density(table, "y", bandwidth = 0.7) },
        "boxplot" to one { boxplot(table, "group", "y", whisker = 2.0, notch = true) },
        "smooth" to one { smooth(table, "x", "y", level = null, method = SmoothMethod.Loess, span = 0.5) },
        "ecdf" to one { ecdf(table, "y") },
        "violin" to one { violin(table, "group", "y") },
        "bin2d" to one { bin2d(table, "x", "y", bins = 5, binsY = 4) },
        "hexbin" to one { hexbin(table, "x", "y", bins = 5) },
        "qq" to one { qq(table, "y") { colorBy("group") } },
        "errorbar" to one { errorbar(table, "x", "y", "low", "high") },
        "summary" to one { summary(table, "group", "y", interval = SummaryInterval.Quartiles) },
        "rolling" to one { rolling(table, "x", "y", window = 4) },
        "polygon" to one { polygon(table, "x", "y") },
        "candlestick" to one { candlestick(table, "x", "y", "high", "low", "close") },
        "ohlc" to one { ohlc(table, "x", "y", "high", "low", "close", up = PlotColor.Black) },
        "segment" to one { segment(table, "x", "y", "high", "low", arrow = true) },
        "link" to one { link(table, "x", "y", "high", "low", shape = LinkShape.Arc) { dashBy("group") } },
        "vector" to one { vector(table, "x", "y", "low", "high", scale = 0.1) },
        "trail" to one { trail(table, "x", "y", "high") },
        "resample" to one { resample(days, "day", "y", every = TimeStep.months(1), using = Aggregate.Max); resample(days, "day", "y", every = TimeStep.of(240.hours)) },
        "density2d" to one { density2d(table, "x", "y", gridSize = 20, filled = true) },
        "cumulative" to one { cumulative(table, "x", "y") },
        "normalized" to one { normalized(table, "x", "y", base = 1.0) },
        "countBar" to one { countBar(table, "group") },
        "tile" to one { tile(table, "x", "group", "y") },
        "pie" to polarPlot { innerRadius = 0.5; pie(table, "y", "group", labels = PieLabels.Outside) },
        "wedges" to polarPlot { startAngle = 30.0; clockwise = false; bar(table, "group", "y"); line(table, "group", "y") },
    )

    private val settings: Map<String, PlotSpec> = mapOf(
        "rules" to one {
            point(table, "x", "y")
            hline(6.0) { name = "Goal" }
            abline(0.5, 1.0)
            hband(2.0, Double.POSITIVE_INFINITY)
            callout(3.0, 6, labelOf("rate ", math("x^2")))
        },
        "time rules" to one {
            line(days, "day", "y")
            vline(Instant.parse("2025-01-05T10:00:00.123456789Z"))
            vband(LocalDate(2025, 1, 1), LocalDate(2025, 2, 1))
            xAxis { timeZone(TimeZone.UTC); calendar(TradingCalendar(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), LocalTime(9, 30), LocalTime(16, 0), setOf(LocalDate(2025, 1, 6)))) }
        },
        "axes" to one {
            title = labelOf("Energy ", math("E = mc^2"), " and more"); subtitle = "Second"; caption = "Third"; description = "For a screen reader"
            legend = LegendPosition.Bottom
            point(table, "x", "y")
            secondaryY({ title = "Right"; format(NumberFormat.percent(1)) }) { line(table, "x", "low") }
            xAxis { title = "X"; limits(1.0, null); tickCount(4); minorTicks(1); unit("s", prefix = true); hideGrid(); offset(); reverse() }
            yAxis { includeZero = true; ticks(listOf(5.0, 6, 7L), listOf("five", "six", "seven")); format(NumberFormat.duration(DurationUnit.MINUTES)) }
        },
        "categories" to one {
            flip(); categoryColors(mapOf("a" to PlotColor.Black)); colorUnit("kg"); sizeUnit("m", prefix = true)
            bar(table, "group", "y") { colorBy("group") }
            xAxis { order(listOf("b", "a")); naturalOrder(); hide() }
        },
        "colors" to one { equalAspect(); colormap = Colormap.Magma; colorRange(min = 1.0, center = 6.0); colorSteps(4); point(table, "x", "y") { colorBy("y") } },
        "edges" to one { colormap = Colormap.of("own", listOf(PlotColor.Black, PlotColor.White), 5); colorSteps(listOf(1.0, 5.0, 20.0)); point(table, "x", "y") { colorBy("y") } },
        "quantiles" to one { colorQuantiles(3); point(table, "x", "y") { colorBy("y") } },
        "a theme by name" to one { theme = Theme.Presentation; point(table, "x", "y") },
        "a theme of its own" to one {
            theme = Theme.KiteDark.copy(name = "Mine", palette = Palette("two", listOf(PlotColor.Black, PlotColor.White)), accent = PlotColor.White, unselectedAlpha = 0.1f, axisLabels = false,
                typography = Theme.KiteDark.typography.let { t -> Typography(TextStyle(20f, PlotColor.White, FontWeight.Bold, "Inter", italic = true), t.subtitle, t.caption, t.axisTitle, t.tickLabel, t.legend, t.dataLabel, t.annotation, t.tooltip) })
            point(table, "x", "y")
        },
        "looks of layers" to one {
            area(table, "x", "y") { fade(0.2f); stack(centered = true); colorBy("group") }
            bar(table, "x", "y") { cornerRadius(3f); dodge(0.2f); legendLabel = "Bars"; name = "bars" }
            point(table, "x", "y") { density(ColorNorm.EqualHistogram) }
            point(table, "x", "low") { jitter(0.2f, 0.1f, seed = 4) }
            errorbar(table, "x", "y", "low", "high") { capWidth = 2f }
        },
        "a swarm" to one { point(table, "group", "y") { swarm(2f) } },
        "a fit" to one { smooth(table, "x", "y", level = 0.9, method = SmoothMethod.Polynomial, degree = 3); point(table, "x", "y") { sharesColor() } },
        "values of every type" to one {
            point(table, "x", "y")
            yAxis { ticks(listOf(5L, 6.5f, 7.toShort(), 8.toByte(), 9.0, 10)) }
            callout(2.5.seconds, 6.0, "after 2.5 s")
        },
        "a place in local time" to one { line(days, "day", "y"); callout(LocalDateTime(2025, 1, 5, 12, 30), 6.0, "noon") },
        "nothing" to one { },
    )

    private val transforms = listOf(
        ScaleTransform.Linear, ScaleTransform.Sqrt, ScaleTransform.log(2.0), ScaleTransform.log(), ScaleTransform.symlog(2.0), ScaleTransform.power(3.0), ScaleTransform.asinh(0.5),
        ScaleTransform.Reciprocal, ScaleTransform.Logit, AxisBreaks(listOf(Interval(6.0, 7.0))),
    ).associate { t -> "transform ${t.name}" to one { point(table, "x", "y"); yAxis { transform(t) } } }

    private val formats = listOf(
        NumberFormat.fixed(), NumberFormat.fixed(2, NumberSymbols(decimal = ",", group = " ", groupsByTwo = true)), NumberFormat.significant(3), NumberFormat.compact(),
        NumberFormat.compact(NumberSymbols(minus = "-", percent = " %", digits = "٠١٢٣٤٥٦٧٨٩", shortForms = listOf(ShortForm(3, " Tsd.")), currency = "# ¤")),
        NumberFormat.scientific(), NumberFormat.si(), NumberFormat.currency("EUR"), NumberFormat.bytes(binary = false), NumberFormat.ordinal(),
    ).withIndex().associate { (i, f) -> "format $i" to one { point(table, "x", "y"); yAxis { format(f) } } }

    val all: Map<String, PlotSpec> = marks + settings + transforms + formats
}
