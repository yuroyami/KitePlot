/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WrappedLabelTest {
    private fun labels(names: List<String>, width: Float): List<TextRun> =
        PlotPipeline().frame(plot { bar(names, x = { it }, y = { 1 }); yAxis { hide() } }, width, 300f).scene.layers.flatMap { it.items }.filterIsInstance<TextRun>()

    @Test
    fun aLongLabelTakesTwoLinesBeforeItTurns() {
        val names = listOf("North America", "Europe", "Middle East")
        val wide = labels(names, 600f)
        assertTrue("North America" in wide.map { it.text })
        val narrow = labels(names, 240f)
        assertEquals(setOf("North", "America", "Europe", "Middle", "East"), narrow.map { it.text }.toSet())
        assertTrue(narrow.all { it.rotation == 0f })
        val (first, second) = listOf("North", "America").map { t -> narrow.first { it.text == t } }
        assertEquals(first.x, second.x, 0.01f)
        assertTrue(second.y - first.y >= first.metrics.height - 0.01f, "the lines do not overlap")
        assertTrue(narrow.all { it.bounds().bottom <= 300f }, "both lines stay inside the plot")
    }

    @Test
    fun aLabelWithoutASpaceStillTurns() {
        val runs = labels(listOf("Internationalization", "Europe", "Asia", "Africa"), 240f)
        assertTrue(runs.any { it.rotation != 0f })
    }
}
