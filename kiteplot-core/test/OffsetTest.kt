/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.TickLabels
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OffsetTest {
    private val drift = List(6) { 1000.001 + it * 0.0008 }

    private fun words(spec: PlotSpec): List<String> =
        PlotPipeline().frame(spec, 480f, 320f).scene.layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }

    private fun spec(values: List<Double> = drift, axis: AxisScope.() -> Unit): PlotSpec =
        plot { line(values.withIndex().toList(), x = { it.index }, y = { it.value }); yAxis { axis() } }

    @Test
    fun theTitleNamesTheOffsetAndTheLabelsCountFromIt() {
        val w = words(spec { title = "Pressure"; offset() })
        assertTrue("Pressure (+1,000)" in w, "$w")
        assertTrue("0.002" in w && w.none { it.startsWith("1,000") }, "$w")
        assertTrue("+1,000" in words(spec { offset() }), "an axis without a title shows the offset alone")
        assertTrue("Pressure (+1,000\u00a0hPa)" in words(spec { title = "Pressure"; unit("hPa"); offset() }))
    }

    @Test
    fun aTooltipShowsTheFullNumber() {
        assertEquals("1,000.0018", Builder.build(spec { offset() }, Theme.KiteLight).y.text(1000.0018))
        assertEquals("1,000.0018\u00a0hPa", Builder.build(spec { unit("hPa"); offset() }, Theme.KiteLight).y.text(1000.0018))
    }

    @Test
    fun aWideRangeHasNoOffset() {
        val w = words(spec(listOf(0.0, 50.0, 100.0)) { title = "Pressure"; offset() })
        assertTrue("Pressure" in w && "40" in w, "$w")
        assertTrue("Pressure (hPa)" in words(spec(listOf(0.0, 50.0, 100.0)) { title = "Pressure"; unit("hPa"); offset() }))
    }

    @Test
    fun anOffsetWorksBelowZero() {
        val w = words(spec(drift.map { -it }) { title = "Drift"; offset() })
        assertTrue(w.any { it.startsWith("Drift (\u22121,000") }, "$w")
        assertTrue(w.none { "999999" in it || "00000" in it }, "$w")
    }

    // The number is the same on every platform, so a platform that writes one label in another way fails here.
    @Test
    fun tenThousandTickSetsHaveTheSameLabelsOnEveryPlatform() {
        val random = Random(20)
        var hash = -0x340d631b7bdddcdbL
        repeat(10_000) {
            val size = 10.0.pow(random.nextInt(-9, 13))
            val from = random.nextDouble(-1.0, 1.0) * size
            val ticks = Ticks.linear(from, from + random.nextDouble(1e-3, 3.0) * size, random.nextInt(2, 12))
            val labels = TickLabels.of(ticks) + NumberFormat.compact().formatAll(ticks) + NumberFormat.duration().formatAll(ticks)
            for (label in labels) {
                val digits = label.split(' ').maxOf { part -> part.filter { it.isDigit() }.trim('0').length }
                assertTrue(digits <= 9, "float noise in $label")
                for (c in label) hash = (hash xor c.code.toLong()) * 0x100000001b3L
            }
        }
        assertEquals(3069435559655942858L, hash)
    }
}
