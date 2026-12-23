/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.TickLabels
import io.github.yuroyami.kiteplot.guide.AxisTicks
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.pipeline.millisOf
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.scale.AxisBreaks
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.zoneinfo.Bundled

@OptIn(ExperimentalTime::class, ExperimentalKitePlotApi::class)
class AxisLabelTest {
    private val minus = "\u2212"
    private fun axis(lo: Double, hi: Double, transform: ScaleTransform = ScaleTransform.Linear, length: Float = 400f, format: NumberFormat? = null): AxisTicks =
        PositionScale.Continuous(ContinuousScale(transform, Interval(lo, hi)), false, format).ticks(length, horizontal = true)
    private fun x(spec: PlotSpec) = Builder.build(spec, Theme.KiteLight).x
    private fun levels(spec: PlotSpec) = (x(spec) as PositionScale.Category).band.levels

    @Test
    fun noTwoLabelsOfANumberAxisAreEqual() {
        val rnd = Random(5)
        fun size() = 10.0.pow(rnd.nextDouble(-9.0, 12.0))
        repeat(4000) { round ->
            val near = size() * (if (rnd.nextBoolean()) 1 else -1)
            val (transform, lo, hi) = when (round % 9) {
                0 -> Triple(ScaleTransform.Linear, near, near + maxOf(size(), abs(near) * 1e-9))
                // A narrow window far from zero, as after a deep zoom.
                1 -> Triple(ScaleTransform.Linear, near, near + abs(near) * 10.0.pow(rnd.nextDouble(-9.0, -1.0)))
                2 -> size().let { Triple(ScaleTransform.log(), it, it * 10.0.pow(rnd.nextDouble(0.01, 15.0))) }
                3 -> size().let { Triple(ScaleTransform.log(listOf(2.0, 2.718281828459045, 5.0).random(rnd)), it, it * 10.0.pow(rnd.nextDouble(0.5, 9.0))) }
                4 -> Triple(ScaleTransform.symlog(10.0.pow(rnd.nextInt(-3, 4))), -size() * rnd.nextInt(2), size())
                5 -> Triple(ScaleTransform.asinh(10.0.pow(rnd.nextInt(-3, 4))), -size() * rnd.nextInt(2), size())
                6 -> Triple(ScaleTransform.Sqrt, size() * rnd.nextInt(2), 1e12 + size())
                7 -> Triple(ScaleTransform.Logit, 10.0.pow(-rnd.nextDouble(0.31, 8.0)), 1 - 10.0.pow(-rnd.nextDouble(0.31, 8.0)))
                else -> size().let { Triple(ScaleTransform.Reciprocal, it, it * rnd.nextDouble(1.1, 500.0)) }
            }
            val length = rnd.nextDouble(80.0, 1500.0)
            val ticks = axis(lo, hi, transform, length = length.toFloat())
            val where = "$transform $lo..$hi: ${ticks.labels}"
            assertEquals(ticks.labels.size, ticks.labels.toSet().size, where)
            assertTrue(ticks.labels.size in 2..maxOf(12, 2 * Ticks.targetCount(length, horizontal = true)), where)
            assertTrue(ticks.positions.all { it in -1e-6..1 + 1e-6 }, where)
            assertEquals(ticks.positions.size, ticks.positions.toSet().size, where)
        }
    }

    @Test
    fun aRepeatedTimeLabelHasALargerPartInBetween() {
        val rnd = Random(8)
        val zones = listOf(TimeZone.UTC, TimeZoneContext.Bundled.get("America/New_York"), TimeZoneContext.Bundled.get("Asia/Kathmandu"))
        repeat(1500) {
            val unit = listOf(EpochUnit.Seconds, EpochUnit.Milliseconds, EpochUnit.Microseconds).random(rnd)
            val perSecond = 1_000_000_000L / unit.nanos
            val start = rnd.nextLong(0, 4_000_000_000L) * perSecond
            val span = maxOf(4L, (10.0.pow(rnd.nextDouble(-4.0, 9.5)) * perSecond).toLong())
            val scale = TimeScale(start, start + span, unit, zones.random(rnd))
            val ticks = PositionScale.Time(scale, false).ticks(rnd.nextDouble(150.0, 1400.0).toFloat(), horizontal = true)
            for (i in ticks.labels.indices) for (j in i + 1 until ticks.labels.size) if (ticks.labels[i] == ticks.labels[j]) {
                // A month name, a year or a full minute between them tells the two apart.
                assertTrue(ticks.labels.subList(i + 1, j + 1).any { l -> l != ticks.labels[i] && (l.any { it.isLetter() } || l.length == 4 || ':' in l) }, "$scale: ${ticks.labels}")
            }
        }
    }

    @Test
    fun closeLargeTicksKeepTheirDigits() {
        assertEquals(listOf("100K", "100.1K", "100.2K", "100.3K", "100.4K"), axis(100_000.0, 100_400.0, length = 300f).labels)
        assertEquals(listOf("0", "500K", "1M", "1.5M", "2M"), TickLabels.of(listOf(0.0, 5e5, 1e6, 1.5e6, 2e6).map { Decimal.of(it) }))
        assertEquals(listOf("1,001,000", "1,001,250", "1,001,500"), TickLabels.of(listOf(1_001_000.0, 1_001_250.0, 1_001_500.0).map { Decimal.of(it) }))
        assertEquals(listOf("0.0", "0.5", "1.0"), TickLabels.of(listOf(0.0, 0.5, 1.0).map { Decimal.of(it) }))
        assertEquals(listOf("0", "2\u00d710\u207b\u2077", "4\u00d710\u207b\u2077"), TickLabels.of(listOf(0.0, 2e-7, 4e-7).map { Decimal.of(it) }))
    }

    @Test
    fun aCompactFormatAddsDigitsUntilLabelsDiffer() {
        val close = listOf(1_001_000.0, 1_002_000.0).map { Decimal.of(it) }
        assertEquals(listOf("1.001M", "1.002M"), NumberFormat.compact().formatAll(close))
        assertEquals(listOf("1,001,000", "1,002,000"), NumberFormat.significant(2).formatAll(close))
    }

    @Test
    fun aLogAxisLabelsEachPowerOnItsOwn() {
        assertEquals(listOf("0.01", "1", "100", "10K", "1M"), axis(0.01, 1e6, ScaleTransform.log(), length = 280f).labels)
        assertEquals(listOf("10\u207b\u2078", "10\u207b\u2076", "10\u207b\u2074"), axis(1e-8, 1e-4, ScaleTransform.log(), length = 140f).labels)
        assertEquals(listOf("5", "10", "20", "50", "100", "200"), axis(3.0, 300.0, ScaleTransform.log(), length = 300f).labels)
        assertEquals(listOf("1", "2", "4", "8", "16"), axis(1.0, 16.0, ScaleTransform.log(2.0), length = 300f).labels)
        assertEquals(0, axis(1.0, 16.0, ScaleTransform.log(2.0)).minor.size, "2 to 9 times a power of ten means nothing on a base-2 axis")
    }

    @Test
    fun curvedAxesSpreadTheirTicks() {
        assertEquals(listOf("0.001", "0.010", "0.100", "0.500", "0.900", "0.990", "0.999").map { it.trimEnd('0') }, axis(0.001, 0.999, ScaleTransform.Logit, length = 420f).labels)
        assertEquals(listOf("0", "100", "10K", "1M"), axis(0.0, 1e6, ScaleTransform.symlog(), length = 280f).labels)
        assertEquals(listOf("${minus}1K", "${minus}10", "0", "10", "1K").map { it.replace("1K", "1,000") }, axis(-1000.0, 1000.0, ScaleTransform.symlog(), length = 280f).labels)
        assertEquals(listOf("0", "25", "50", "75", "100"), axis(0.0, 100.0, ScaleTransform.Sqrt, length = 280f).labels)
        val inverse = axis(1.0, 100.0, ScaleTransform.Reciprocal)
        assertTrue(inverse.positions.sorted().zipWithNext { a, b -> b - a }.max() < 0.55, "${inverse.labels}")
    }

    @Test
    fun aBrokenAxisHasNoTickInItsGap() {
        val ticks = axis(0.0, 1010.0, AxisBreaks(listOf(Interval(12.0, 1000.0))), length = 420f)
        assertTrue(ticks.values.none { it > 12.0 && it < 1000.0 })
        assertTrue(ticks.values.any { it < 12.0 } && ticks.values.any { it > 1000.0 }, "${ticks.labels}")
    }

    @Test
    fun aTransformCanBringItsOwnTicks() {
        val quarters = object : ScaleTransform() {
            override val name = "quarters"
            override fun forward(value: Double) = value
            override fun inverse(value: Double) = value
            override fun ticks(min: Double, max: Double, count: Int) = listOf(0L, 25L, 50L, 75L, 100L).map { Decimal.of(it, -2) }
        }
        assertEquals(listOf("0.00", "0.25", "0.50", "0.75", "1.00"), axis(0.0, 1.0, quarters).labels)
    }

    @Test
    fun minorTicksOfAnAxisFromZeroToAVeryLargeNumberStayBetweenItsMajors() {
        val t = axis(0.0, 1e18)
        assertTrue(t.minor.size > t.positions.size)
        assertTrue(t.minor.all { it in 0.0..1.0 })
    }

    @Test
    fun numberCategoriesReadAsNumbersInTheirOwnOrder() {
        assertEquals(listOf("1", "2", "10"), levels(plot { countBar(listOf(10, 1, 2, 1), x = { it }) }))
        assertEquals(listOf("0.5", "2"), levels(plot { countBar(listOf(2.0, 0.5), x = { it }) }))
        assertEquals(listOf("1", "3"), levels(plot { boxplot(listOf(3 to 1.0, 1 to 2.0, 3 to 4.0), x = { it.first }, y = { it.second }) }))
        val dates = listOf(LocalDate(2026, 2, 1), LocalDate(2026, 1, 9))
        assertEquals(listOf("2026-01-09", "2026-02-01"), levels(plot { countBar(dates, x = { it }) }))
        assertEquals(listOf("b", "a"), levels(plot { countBar(listOf("b", "a"), x = { it }) }), "text keeps the order of its rows")
        assertEquals(listOf("1", "2", "3"), levels(plot { countBar(listOf(3, 1), x = { it }); countBar(listOf(2), x = { it }) }), "two layers share one order")
    }

    @Test
    fun microsecondTicksSitAtTheirTimes() {
        val start = Instant.fromEpochMilliseconds(1_772_323_200_000L)
        val rows = List(11) { start + (it * 100).microseconds to 1.0 }
        val whole = List(2) { start + it.days to 1.0 }.take(1)
        // The second layer holds whole milliseconds. The scale still counts in microseconds.
        val scale = x(plot { line(whole, x = { it.first }, y = { it.second }); line(rows, x = { it.first }, y = { it.second }) }) as PositionScale.Time
        assertEquals(EpochUnit.Microseconds, scale.scale.unit)
        val ticks = scale.ticks(400f, horizontal = true)
        assertTrue(ticks.positions.size >= 3)
        assertTrue(ticks.positions.all { it in 0.0..1.0 }, ticks.positions.joinToString())
        assertContentEquals(DoubleArray(ticks.values.size) { scale.positionOf(ticks.values[it]) }, ticks.positions)
    }

    @Test
    fun timesThatDoNotFitNanosecondsUseACoarserUnit() {
        val fine = listOf(Instant.fromEpochSeconds(1_772_323_200L, 1) to 1.0)
        val far = listOf(Instant.parse("3000-01-01T00:00:00Z") to 1.0)
        val built = Builder.build(plot { line(fine, x = { it.first }, y = { it.second }); line(far, x = { it.first }, y = { it.second }) }, Theme.KiteLight)
        val scale = built.x as PositionScale.Time
        assertEquals(EpochUnit.Microseconds, scale.scale.unit)
        assertEquals(1.0, scale.position(built.layers[1].x!!, 0), 1e-9)
    }

    @Test
    fun panelsThatShareAMicrosecondAxisShowTheirData() {
        val start = Instant.fromEpochMilliseconds(1_772_323_200_000L)
        fun panel(shift: Int) = plot { point(List(5) { start + (shift + it * 100).microseconds to it }, x = { it.first }, y = { it.second }) }
        val scene = figure(2, 1) { shareX = Share.All; panel(panel(0), 0, 0); panel(panel(50), 1, 0) }.toScene(400f, 400f)
        val points = scene.layers.flatMap { it.items }.filterIsInstance<SemanticAnchor>().filter { it.role == "point" }
        assertEquals(10, points.size)
        assertTrue(points.map { it.bounds.left }.distinct().size >= 9)
    }

    @Test
    fun theFormatOfAnAxisWritesItsTicksAndTooltips() {
        val rows = listOf(0 to 0.0, 1 to 0.5, 2 to 0.25)
        val spec = plot { yAxis { format(NumberFormat.percent()) }; point(rows, x = { it.first }, y = { it.second }) }
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(spec, 400f, 300f)
        val texts = scene.layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().map { it.text }
        assertTrue("50%" in texts, "$texts")
        assertTrue(scene.layers.flatMap { it.items }.filterIsInstance<SemanticAnchor>().any { "50%" in it.label })
        assertTrue("50%" in pipeline.last!!.summary)
        assertEquals(plot { yAxis { format(NumberFormat.percent()) } }, plot { yAxis { format(NumberFormat.percent()) } })
        assertNotEquals(plot { yAxis { format(NumberFormat.percent()) } }, plot { yAxis { format(NumberFormat.compact()) } })
    }

    @Test
    fun longLabelsGetFewerTicksInsteadOfRunningIntoEachOther() {
        val rows = List(9) { 1_234_567_001.0 + it to it.toDouble() }
        val scene = PlotPipeline().scene(plot { line(rows, x = { it.first }, y = { it.second }) }, 320f, 240f)
        val labels = scene.layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().filter { it.text.startsWith("1,234") }
        assertTrue(labels.size in 2..4, "${labels.map { it.text }}")
    }

    @Test
    fun aTickSlidesByItsValueWhenItsLabelRepeats() {
        // Six-hour ticks over two days hold "06:00" twice.
        val start = 1_772_323_200_000L
        val scale = PositionScale.Time(TimeScale(start, start + 2 * 86_400_000L), false)
        val ticks = scale.ticks(600f, horizontal = true)
        assertTrue(ticks.labels.size > ticks.labels.toSet().size, "${ticks.labels}")
        val half = io.github.yuroyami.kiteplot.guide.TickFade.merge(ticks, ticks, scale, 0.5)!!
        assertContentEquals(ticks.positions, half.positions)
        assertEquals(millisOf(start, EpochUnit.Milliseconds), half.values.first())
    }

    private fun dayTicks(days: List<Any>, zone: TimeZone = TimeZone.UTC): Pair<List<String>, String> {
        val pipeline = PlotPipeline()
        val frame = pipeline.frame(plot { line(days, x = { it as LocalDate }, y = { 1.0 }); xAxis { timeZone(zone) } }, 600f, 300f)
        return frame.scene.layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().map { it.text } to frame.summary
    }

    @Test
    fun anAxisOfDatesHasNoHours() {
        val days = List(3) { LocalDate(2026, 1, 5 + it) }
        for (zone in listOf(TimeZone.UTC, TimeZone.of("+05:30"))) {
            val texts = dayTicks(days, zone).first
            assertTrue(texts.none { ":" in it }, "$texts")
            assertTrue(texts.containsAll(listOf("5", "6", "7", "Jan 2026")), "$texts")
        }
        // Times between the days still get hours.
        val instants = List(3) { Instant.parse("2026-01-01T00:00:00Z") + (it * 0.7).days }
        val scene = PlotPipeline().scene(plot { line(instants, x = { it }, y = { 1.0 }) }, 600f, 300f)
        assertTrue(scene.layers.flatMap { it.items }.filterIsInstance<io.github.yuroyami.kiteplot.scene.TextRun>().any { it.text == "12:00" })
    }

    @Test
    fun oneDateStandsBetweenItsNeighbors() {
        val (texts, summary) = dayTicks(listOf(LocalDate(2026, 1, 6)))
        assertTrue(texts.containsAll(listOf("5", "6", "7", "Jan 2026")), "$texts")
        assertTrue("x: Jan 6, 2026." in summary, summary)
    }

    @Test
    fun theSummaryNamesTheColumnsOfATable() {
        val table = io.github.yuroyami.kiteplot.data.DataTable.of("day" to io.github.yuroyami.kiteplot.data.DoubleColumn(doubleArrayOf(1.0, 2.0)), "total" to io.github.yuroyami.kiteplot.data.DoubleColumn(doubleArrayOf(3.0, 4.0)))
        val summary = PlotPipeline().frame(plot { line(table, x = "day", y = "total") }, 300f, 200f).summary
        assertTrue("x (day) from 1 to 2. y (total) from 3 to 4." in summary, summary)
    }

    private fun yLabels(spec: PlotSpec): List<String> = Builder.build(spec, Theme.KiteLight).y.ticks(300f, horizontal = false).labels

    @Test
    fun countsAndWholeNumbersHaveWholeTicks() {
        val ages = listOf(1.0, 1.5, 2.0, 7.0, 7.2, 7.4)
        for (labels in listOf(yLabels(plot { histogram(ages, x = { it }, bins = 3) }), yLabels(plot { line(listOf(1, 2, 3), x = { it }, y = { it }) }))) {
            assertTrue(labels.size >= 2 && labels.none { "." in it }, "$labels")
        }
        // A double is a measured value, so the axis keeps its fractions.
        assertTrue(yLabels(plot { line(listOf(0.0, 1.0), x = { it }, y = { it }) }).any { "." in it })
        // Between two whole numbers there is nothing else to show.
        val zoomed = PositionScale.Continuous(ContinuousScale(ScaleTransform.Linear, Interval(1.1, 1.9)), false, null, whole = true).ticks(300f, horizontal = true)
        assertTrue(zoomed.labels.size >= 2, "${zoomed.labels}")
    }

    @Test
    fun pointsOnATimeAxisHaveRoomAtTheEnds() {
        val days = List(5) { LocalDate(2026, 1, 5 + it) }
        val points = Builder.build(plot { point(days, x = { it }, y = { 1.0 }) }, Theme.KiteLight).x
        assertTrue(points.positionOfAny(days.first())!! > 0.03 && points.positionOfAny(days.last())!! < 0.97)
        // A line reaches both ends, and the summary names the days of the data and not of the axis.
        assertEquals(0.0, Builder.build(plot { line(days, x = { it }, y = { 1.0 }) }, Theme.KiteLight).x.positionOfAny(days.first()))
        val summary = PlotPipeline().frame(plot { point(days, x = { it }, y = { 1.0 }) }, 300f, 200f).summary
        assertTrue("x from Jan 5, 2026 to Jan 9, 2026." in summary, summary)
    }
}
