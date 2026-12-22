/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.SmoothMethod
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.area
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.bin2d
import io.github.yuroyami.kiteplot.boxplot
import io.github.yuroyami.kiteplot.candlestick
import io.github.yuroyami.kiteplot.PieLabels
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.rose
import io.github.yuroyami.kiteplot.gauge
import io.github.yuroyami.kiteplot.bullet
import io.github.yuroyami.kiteplot.raincloud
import io.github.yuroyami.kiteplot.ridgeline
import io.github.yuroyami.kiteplot.calendarHeatmap
import io.github.yuroyami.kiteplot.errorEllipse
import io.github.yuroyami.kiteplot.implicit
import io.github.yuroyami.kiteplot.parametric
import io.github.yuroyami.kiteplot.slopeField
import io.github.yuroyami.kiteplot.gantt
import io.github.yuroyami.kiteplot.funnel
import io.github.yuroyami.kiteplot.waterfall
import io.github.yuroyami.kiteplot.strip
import io.github.yuroyami.kiteplot.bump
import io.github.yuroyami.kiteplot.slope
import io.github.yuroyami.kiteplot.dumbbell
import io.github.yuroyami.kiteplot.lollipop
import io.github.yuroyami.kiteplot.density2d
import io.github.yuroyami.kiteplot.link
import io.github.yuroyami.kiteplot.trail
import io.github.yuroyami.kiteplot.ohlc
import io.github.yuroyami.kiteplot.vector
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.contour
import io.github.yuroyami.kiteplot.density
import io.github.yuroyami.kiteplot.ecdf
import io.github.yuroyami.kiteplot.function
import io.github.yuroyami.kiteplot.hexbin
import io.github.yuroyami.kiteplot.histogram
import io.github.yuroyami.kiteplot.hband
import io.github.yuroyami.kiteplot.hline
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.pie
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.polarPlot
import io.github.yuroyami.kiteplot.qq
import io.github.yuroyami.kiteplot.raster
import io.github.yuroyami.kiteplot.smooth
import io.github.yuroyami.kiteplot.summary
import io.github.yuroyami.kiteplot.tile
import io.github.yuroyami.kiteplot.vband
import io.github.yuroyami.kiteplot.violin
import io.github.yuroyami.kiteplot.vline
import java.io.File
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Sample plots checked against golden images in `goldens`. Each golden image is a PNG of 40 KB or less at 400 by
 * 300. Set KITEPLOT_RECORD_GOLDENS=1 to record them again after a change that is meant to change pixels.
 */
@OptIn(ExperimentalKitePlotApi::class)
class GalleryTest {
    private val goldens = GoldenImages.fromEnvironment("goldens")

    private fun save(name: String, spec: PlotSpec, dark: Boolean = false) {
        goldens.assertMatches(name, spec.toScene(400f, 300f, dark))
        val size = File("goldens/$name.png").length()
        assertTrue(size <= 40_000, "golden image $name is $size bytes")
    }

    private fun saveFigure(name: String, spec: io.github.yuroyami.kiteplot.FigureSpec, width: Float = 600f, height: Float = 400f) {
        goldens.assertMatches(name, io.github.yuroyami.kiteplot.pipeline.FigurePipeline().scene(spec, width, height))
        val size = File("goldens/$name.png").length()
        assertTrue(size <= 40_000, "golden image $name is $size bytes")
    }

    @Test
    fun writeTheTwinAxes() {
        val month = (1..12).map { it.toDouble() }
        val temp = listOf(4.0, 5.0, 9.0, 13.0, 17.0, 21.0, 24.0, 23.0, 19.0, 14.0, 9.0, 5.0)
        val rainMm = listOf(80.0, 60.0, 55.0, 45.0, 50.0, 30.0, 20.0, 25.0, 45.0, 70.0, 90.0, 95.0)
        save("twin-axes", plot {
            bar(month.zip(rainMm), x = { it.first }, y = { it.second }) { name = "Rain" }
            secondaryY({ title = "Temperature" }) { line(month.zip(temp), x = { it.first }, y = { it.second }) { name = "Temperature" } }
        })
    }

    @Test
    fun writeTheFigures() {
        val rnd = Random(71)
        data class Obs(val site: String, val kind: String, val x: Double, val y: Double)
        val sites = listOf("Coast", "Valley", "Ridge", "Plain")
        val kinds = listOf("oak", "pine", "birch")
        val obs = List(240) { val s = it % 4; val k = (it / 4) % 3
            Obs(sites[s], kinds[k], rnd.nextDouble(0.0, 10.0), 2.0 + s * 1.5 + k + rnd.nextDouble(-1.5, 1.5)) }
        saveFigure("facet-wrap", io.github.yuroyami.kiteplot.facetWrap(obs, by = { it.site }) { part ->
            point(part, x = { it.x }, y = { it.y }) { colorBy { it.kind }; size(4f) }
        })
        saveFigure("figure-grid", io.github.yuroyami.kiteplot.figure(2, 3) {
            shareX = io.github.yuroyami.kiteplot.Share.Column
            widths(2f, 1f, 1f)
            panel(0, 0, rowSpan = 2) { line(List(50) { it.toDouble() to sin(it / 6.0) * 40 }, x = { it.first }, y = { it.second }) }
            panel(0, 1, columnSpan = 2) { bar(listOf("a" to 3.0, "b" to 7.0, "c" to 5.0), x = { it.first }, y = { it.second }) }
            panel(1, 1) { histogram(List(200) { rnd.nextDouble() * rnd.nextDouble() * 1000 }, x = { it }) }
            panel(1, 2) { point(List(60) { rnd.nextDouble() to rnd.nextDouble() * 0.01 }, x = { it.first }, y = { it.second }) }
        }, width = 720f)
    }

    @Test
    fun writeTheGallery() {
        val start = LocalDate(2026, 1, 1)
        val rnd = Random(3)
        val days = (0 until 90).map { start.plus(DatePeriod(days = it)) to 6000 + 2500 * sin(it / 9.0) + rnd.nextDouble(-800.0, 800.0) }
        save("line", plot { line(days, x = { it.first }, y = { it.second }) { curve(Curve.Monotone) } })
        val few = listOf(0.0 to 1.0, 1.0 to 5.0, 2.0 to 4.5, 3.0 to 0.5, 5.0 to 3.0, 6.0 to 3.0)
        save("curves", plot {
            for (c in listOf(Curve.Monotone, Curve.CatmullRom, Curve.Natural)) line(few, x = { it.first }, y = { it.second }) { name = c.name; curve(c) }
            point(few, x = { it.first }, y = { it.second }) { name = "Data" }
        })
        save("line-dark", plot { line(days, x = { it.first }, y = { it.second }) }, dark = true)

        val regions = listOf("North", "South", "East")
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun")
        val sales = months.flatMap { m -> regions.map { r -> Triple(m, r, rnd.nextDouble(-3.0, 12.0)) } }
        save("bars-stacked", plot { bar(sales, x = { it.first }, y = { it.third }) { colorBy { it.second }; stack() } })
        save("bars-dodged", plot { bar(sales, x = { it.first }, y = { it.third }) { colorBy { it.second }; dodge(); cornerRadius(3f) } })

        val pts = (0 until 300).map { val x = rnd.nextDouble(0.0, 10.0); Triple(x, x * 0.8 + rnd.nextDouble(-2.0, 2.0), regions[rnd.nextInt(3)]) }
        save("scatter", plot {
            point(pts, x = { it.first }, y = { it.second }) { colorBy { it.third } }
            function { it * 0.8 }
            hline(4.0)
        })
        save("bubbles", plot {
            point(pts.take(60), x = { it.first }, y = { it.second }) { colorBy { it.third }; shapeBy { it.third }; sizeBy { it.first * it.first }; alpha(0.7f) }
        })
        save("reference-bands", plot {
            hband(60.0, 100.0) { name = "Normal" }
            line((0..48).map { it * 0.5 to 80 + 30 * kotlin.math.sin(it * 0.35) }, x = { it.first }, y = { it.second }) { name = "Pulse" }
            vband(18.0, Double.POSITIVE_INFINITY) { name = "Night"; color(PlotColor.rgb(0x6366F1)) }
            vline(6.0) { name = "Dose" }
            xAxis { ticks(listOf(0, 6, 12, 18, 24), listOf("midnight", "6 am", "noon", "6 pm", "midnight")) }
            yAxis { tickCount(3) }
        })
        save("histogram", plot { histogram((0 until 2000).map { (0 until 12).sumOf { rnd.nextDouble() } - 6 }, x = { it }) })
        save("area", plot { area(days, x = { it.first }, y = { it.second }) })
        save("pie", polarPlot {
            innerRadius = 0.55
            pie(regions.map { it to rnd.nextDouble(1.0, 5.0) }, value = { it.second }, category = { it.first })
        })
        val budget = listOf("Rent" to 1200.0, "Food" to 450.0, "Transport" to 180.0, "Fun" to 160.0, "Phone" to 40.0, "Gifts" to 25.0, "Books" to 20.0)
        save("pie-outside", polarPlot { pie(budget, value = { it.second }, category = { it.first }, labels = PieLabels.Outside) })
        save("pie-inside", polarPlot { pie(budget, value = { it.second }, category = { it.first }, labels = PieLabels.Inside) })
        save("radar", polarPlot {
            line(months.mapIndexed { i, m -> m to 3.0 + i % 3 }, x = { it.first }, y = { it.second })
            point(months.mapIndexed { i, m -> m to 3.0 + i % 3 }, x = { it.first }, y = { it.second })
        })

        val weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val hours = listOf("0-4", "4-8", "8-12", "12-16", "16-20", "20-24")
        val visits = weekdays.flatMap { d -> hours.map { h -> Triple(d, h, rnd.nextInt(0, 100)) } }
        val groups = listOf("Control", "Dose A", "Dose B")
        val trial = groups.flatMapIndexed { g, name -> List(60) { name to (5.0 + g * 1.5 + (0 until 6).sumOf { rnd.nextDouble(-1.0, 1.0) } + if (it % 29 == 0) 6.0 else 0.0) } }
        save("boxplot", plot { boxplot(trial, x = { it.first }, y = { it.second }) })
        save("boxplot-notch", plot { boxplot(trial, x = { it.first }, y = { it.second }, notch = true) })
        val dose = groups.flatMapIndexed { g, name -> List(40) { val d = rnd.nextDouble(0.0, 10.0); Triple(name, d, 2.0 + d * (0.4 + g * 0.3) + rnd.nextDouble(-1.5, 1.5)) } }
        save("smooth", plot {
            point(dose, x = { it.second }, y = { it.third }) { colorBy { it.first } }
            smooth(dose, x = { it.second }, y = { it.third }) { colorBy { it.first } }
        })
        save("qq", plot { qq(trial.filter { it.first == "Dose A" }, y = { it.second }) })
        save("summary", plot {
            point(trial, x = { it.first }, y = { it.second }) { jitter(width = 0.25f); alpha(0.35f) }
            summary(trial, x = { it.first }, y = { it.second })
        })
        save("beeswarm", plot { point(trial, x = { it.first }, y = { it.second }) { swarm() } })
        save("violin", plot { violin(trial, x = { it.first }, y = { it.second }) })
        // Two groups in each category: boxes and violins go side by side, and a histogram stacks.
        val arms = trial.mapIndexed { i, (dose, value) -> Triple(dose, value + if (i % 2 == 0) 0.0 else 1.5, if (i % 2 == 0) "placebo" else "drug") }
        save("boxplot-groups", plot { boxplot(arms, x = { it.first }, y = { it.second }) { colorBy { it.third } } })
        save("violin-groups", plot { violin(arms, x = { it.first }, y = { it.second }) { colorBy { it.third } } })
        save("summary-groups", plot { summary(arms, x = { it.first }, y = { it.second }) { colorBy { it.third } } })
        save("histogram-groups", plot { histogram(arms, x = { it.second }, bins = 14) { colorBy { it.third } } })
        save("histogram-dodge", plot { histogram(arms, x = { it.second }, bins = 8) { colorBy { it.third }; dodge() } })
        save("ecdf", plot { ecdf(trial, x = { it.second }) { colorBy { it.first } } })
        val waveRnd = Random(11)
        val wave = List(120) { val x = it / 10.0; x to (sin(x) * 2 + x * 0.3 + waveRnd.nextDouble(-0.8, 0.8)) }
        save("loess", plot {
            point(wave, x = { it.first }, y = { it.second }) { alpha(0.5f) }
            smooth(wave, x = { it.first }, y = { it.second }, method = SmoothMethod.Loess, span = 0.3)
        })
        save("density", plot { density(trial, x = { it.second }) { colorBy { it.first } } })
        save("tile", plot { tile(visits, x = { it.first }, y = { it.second }, value = { it.third }) })
        save("raster", plot {
            raster(
                ValueGrid.of(120, 80) { c, r -> sin(c / 12.0) * cos(r / 10.0) + r / 80.0 },
                x = 0.0..12.0, y = 0.0..8.0,
            )
        })
        val peaks = ValueGrid.of(90, 60) { c, r ->
            val x = c / 15.0 - 3; val y = r / 10.0 - 3
            exp(-(x - 1) * (x - 1) - y * y) - 0.7 * exp(-(x + 1) * (x + 1) - (y - 1) * (y - 1))
        }
        val cloud = List(20_000) { val t = rnd.nextDouble(0.0, 6.28); val r = rnd.nextDouble(0.0, 1.0); (r * kotlin.math.cos(t) + rnd.nextDouble(-0.2, 0.2)) to (r * sin(t) * 0.6 + r * r) }
        save("bin2d", plot { bin2d(cloud, x = { it.first }, y = { it.second }, bins = 40) })
        val hexRnd = Random(13)
        val pairs = List(20_000) { val a = hexRnd.nextDouble(-1.0, 1.0) + hexRnd.nextDouble(-1.0, 1.0); a to (a * a + hexRnd.nextDouble(-0.6, 0.6)) }
        save("hexbin", plot { hexbin(pairs, x = { it.first }, y = { it.second }, bins = 15) })
        val stockRnd = Random(17)
        var price = 100.0
        val ohlc = List(40) { d -> val o = price; val c = o + stockRnd.nextDouble(-3.0, 3.2); price = c
            listOf(d.toDouble(), o, maxOf(o, c) + stockRnd.nextDouble(0.0, 1.5), minOf(o, c) - stockRnd.nextDouble(0.0, 1.5), c) }
        save("candlestick", plot { candlestick(ohlc, x = { it[0] }, open = { it[1] }, high = { it[2] }, low = { it[3] }, close = { it[4] }) })
        save("ohlc", plot { ohlc(ohlc, x = { it[0] }, open = { it[1] }, high = { it[2] }, low = { it[3] }, close = { it[4] }) })
        val field = (-6..6).flatMap { i -> (-4..4).map { j -> i.toDouble() to j.toDouble() } }
        val route = (0..60).map { t -> val a = t / 60.0 * 2 * kotlin.math.PI; Triple(kotlin.math.cos(a) * (1 + t / 80.0), kotlin.math.sin(2 * a) * 0.6, 2 + 8 * kotlin.math.sin(a / 2).let { it * it }) }
        save("trail", plot { trail(route, x = { it.first }, y = { it.second }, width = { it.third }) })
        val tree = listOf(0.0 to 0.0, 1.0 to 1.5, 1.0 to -1.5, 2.0 to 2.2, 2.0 to 0.8, 2.0 to -0.8, 2.0 to -2.2)
        val edges = listOf(0 to 1, 0 to 2, 1 to 3, 1 to 4, 2 to 5, 2 to 6)
        save("link", plot {
            link(edges, x = { tree[it.first].first }, y = { tree[it.first].second }, xEnd = { tree[it.second].first }, yEnd = { tree[it.second].second })
            point(tree, x = { it.first }, y = { it.second })
        })
        val kdeRnd = Random(23)
        val clusters = List(300) { val c = it % 2; (if (c == 0) 1.0 else 3.5) + kdeRnd.nextDouble(-1.0, 1.0) * (1 + c) to (if (c == 0) 2.0 else 0.5) + kdeRnd.nextDouble(-1.0, 1.0) }
        save("density2d", plot {
            density2d(clusters, x = { it.first }, y = { it.second }, filled = true)
            point(clusters, x = { it.first }, y = { it.second }) { size(2f) }
        })
        val recipeRnd = Random(31)
        val scores = listOf("Ada" to 7.5, "Bo" to 4.2, "Cy" to 9.1, "Di" to 6.0, "Ed" to 3.3, "Flo" to 8.4)
        save("lollipop", plot { lollipop(scores, x = { it.first }, y = { it.second }) })
        val life = listOf(Triple("Chile", 77.1, 80.7), Triple("Ghana", 58.9, 64.1), Triple("India", 63.4, 70.8), Triple("Japan", 81.1, 84.5), Triple("Peru", 71.6, 76.7))
        save("dumbbell", plot { dumbbell(life, x = { it.first }, from = { it.second }, to = { it.third }, fromLabel = "2000", toLabel = "2020"); flip() })
        val shares = listOf("North" to (32.0 to 41.0), "South" to (28.0 to 22.0), "East" to (25.0 to 27.0), "West" to (15.0 to 10.0))
            .flatMap { (r, v) -> listOf(Triple("2015", v.first, r), Triple("2025", v.second, r)) }
        save("slope", plot { slope(shares, x = { it.first }, y = { it.second }, series = { it.third }) })
        val teams = listOf("Ash", "Birch", "Cedar", "Elm")
        val order = listOf(listOf(0, 1, 2, 3), listOf(1, 0, 2, 3), listOf(1, 2, 0, 3), listOf(3, 2, 0, 1), listOf(3, 0, 2, 1))
        save("bump", plot { bump(order.flatMapIndexed { week, o -> o.mapIndexed { rank, t -> Triple(week + 1, rank + 1, teams[t]) } }, x = { it.first }, rank = { it.second }, series = { it.third }) })
        save("strip", plot { strip(List(120) { val g = it % 3; listOf("A", "B", "C")[g] to 5 + g * 1.5 + recipeRnd.nextDouble(-2.0, 2.0) }, x = { it.first }, y = { it.second }) })
        save("waterfall", plot { waterfall(listOf("Revenue" to 420.0, "Cost of sales" to -180.0, "Wages" to -95.0, "Grants" to 30.0, "Tax" to -40.0), x = { it.first }, delta = { it.second }, total = "Profit") })
        save("funnel", plot { funnel(listOf("Visit" to 1000.0, "Sign up" to 420.0, "Trial" to 260.0, "Paid" to 90.0), stage = { it.first }, value = { it.second }) })
        val d0 = kotlinx.datetime.LocalDate(2026, 3, 2)
        fun day(n: Int) = d0.plus(n, kotlinx.datetime.DateTimeUnit.DAY)
        val plan = listOf(Triple("Research", 0, 9), Triple("Design", 7, 18), Triple("Build", 14, 40), Triple("Test", 30, 45), Triple("Launch", 44, 48))
        save("gantt", plot { gantt(plan, task = { it.first }, start = { day(it.second) }, end = { day(it.third) }) })
        save("slope-field", plot {
            slopeField(x = -3.0..3.0, y = -3.0..3.0, count = 18) { x, y -> x - y }
            function(-3.0, 3.0) { x -> x - 1 + 2 * kotlin.math.exp(-x - 3) }
        })
        save("parametric", plot {
            parametric(0.0, 2 * kotlin.math.PI, points = 600, x = { kotlin.math.sin(3 * it) }, y = { kotlin.math.sin(4 * it) })
            equalAspect()
        })
        save("implicit", plot {
            implicit(x = -2.0..2.0, y = -2.0..2.0) { x, y -> (x * x + y * y - 1).let { it * it * it } - x * x * y * y * y }
            equalAspect()
        })
        val ellRnd = Random(41)
        val iris = List(150) { val g = it % 3; val t = ellRnd.nextDouble(-1.0, 1.0); val u = ellRnd.nextDouble(-1.0, 1.0)
            Triple(listOf("setosa", "versicolor", "virginica")[g], 5.0 + g * 0.9 + t * 0.6, 3.4 - g * 0.3 + (t * 0.5 + u * 0.4) * (0.5 + g * 0.2)) }
        save("error-ellipse", plot {
            errorEllipse(iris, x = { it.second }, y = { it.third }, group = { it.first })
            point(iris, x = { it.second }, y = { it.third }) { colorBy { it.first }; size(3f) }
        })
        val calRnd = Random(5)
        save("calendar", plot { calendarHeatmap(List(182) { day(it) to (calRnd.nextDouble() * 8 + if (day(it).dayOfWeek.ordinal >= 5) 0.0 else 4.0) }, date = { it.first }, value = { it.second }) })
        val ridgeRnd = Random(53)
        val ridgeMonths = listOf("Jan", "Mar", "May", "Jul", "Sep", "Nov")
        val monthTemps = ridgeMonths.flatMapIndexed { m, name -> List(80) { name to 4 + 18 * kotlin.math.sin(kotlin.math.PI * m / 5.0) + ridgeRnd.nextDouble(-6.0, 6.0) + ridgeRnd.nextDouble(-3.0, 3.0) } }
        save("ridgeline", plot { ridgeline(monthTemps, group = { it.first }, value = { it.second }) })
        save("raincloud", plot { raincloud(monthTemps.filter { it.first in setOf("Jan", "May", "Sep") }, group = { it.first }, value = { it.second }) })
        save("bullet", plot {
            bullet(listOf(Triple("Revenue", 270.0, 250.0), Triple("Profit", 22.0, 26.0).let { Triple(it.first, it.second * 10, it.third * 10) }, Triple("Orders", 160.0, 200.0)),
                measure = { it.first }, value = { it.second }, target = { it.third }, ranges = { listOf(150, 225, 300) })
        })
        save("gauge", plot { gauge(68.0) })
        val winds = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val roseRnd = Random(61)
        save("rose", polarPlot { rose(winds.flatMap { d -> listOf("calm", "breeze", "gale").map { Triple(d, it, roseRnd.nextDouble(1.0, 12.0)) } },
            direction = { it.first }, value = { it.third }, group = { it.second }) })
        save("vector", plot { vector(field, x = { it.first }, y = { it.second }, dx = { -it.second }, dy = { it.first }, scale = 0.12) })
        save("contour", plot { contour(peaks, x = -3.0..3.0, y = -3.0..3.0, count = 10) })
        save("contourf", plot {
            contour(peaks, x = -3.0..3.0, y = -3.0..3.0, count = 10, filled = true)
            contour(peaks, x = -3.0..3.0, y = -3.0..3.0, count = 10) { color(PlotColor.Black.withAlpha(0.4f)); lineWidth(0.8f) }
        })
    }
}
