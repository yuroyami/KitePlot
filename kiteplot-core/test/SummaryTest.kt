/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalKitePlotApi::class)
class SummaryTest {
    private fun summaryOf(spec: PlotSpec): String = PlotPipeline().run { scene(spec, 500f, 300f); summary() }

    @Test
    fun aLineSummaryNamesTheTrendTheExtremesAndTheLastValue() {
        val days = (1..10).map { LocalDate(2026, 3, it) to 1000.0 + it * 100 }
        val text = summaryOf(plot {
            title = "Steps per day"
            line(days, x = { it.first }, y = { it.second }) { name = "steps" }
        })
        assertEquals(
            "Line plot: Steps per day. 1 series. x from 2026-03-01 to 2026-03-10. y from 1,100 to 2,000. " +
                "Steps: rising, lowest 1,100 at 2026-03-01, highest 2,000 at 2026-03-10, last 2,000.",
            text,
        )
    }

    @Test
    fun aBarSummaryNamesTheCategoriesAndTheExtremes() {
        val text = summaryOf(plot { bar(listOf("a" to 3.0, "b" to 9.0, "c" to 1.0), x = { it.first }, y = { it.second }) { name = "sales" } })
        assertTrue("Bar plot." in text, text)
        assertTrue("x: a, b, c." in text, text)
        assertTrue("lowest 1 at c, highest 9 at b" in text, text)
    }

    @Test
    fun aFlatSeriesIsFlatAndDroppedValuesAreNamed() {
        val values = listOf(5.0, 5.1, null, 4.9, 5.0, 5.05)
        val text = summaryOf(plot { line(values.indices.toList(), x = { it.toDouble() }, y = { values[it] }) { name = "level" } })
        assertTrue("Level: flat" in text, text)
        assertTrue(text.endsWith("1 missing value not shown."), text)
    }

    @Test
    fun aDescriptionReplacesTheSummary() {
        val text = summaryOf(plot {
            description = "Sales grew all year."
            line(listOf(1.0, 2.0), x = { it }, y = { it })
        })
        assertEquals("Sales grew all year.", text)
    }
}
