/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.interact.FigureView
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class ClusteredHeatmapTest {
    // Rows a and c are alike, and so are b and d. Columns 0 and 2 are alike too.
    private val values = listOf(doubleArrayOf(9.0, 1.0, 8.5), doubleArrayOf(0.0, 5.0, 0.4), doubleArrayOf(9.2, 1.1, 8.8), doubleArrayOf(0.1, 5.2, 0.3))
    private val rows = listOf("a", "b", "c", "d")
    private val columns = listOf("p", "q", "r")

    private fun names(clusterColumns: Boolean = true): Set<String> {
        val texts = clusteredHeatmap(values, rows, columns, clusterColumns = clusterColumns).toScene(600f, 500f).layers.flatMap { it.items }.filterIsInstance<TextRun>().map { it.text }
        return texts.toSet()
    }

    @Test
    fun rowsAndColumnsThatAreAlikeStandTogether() {
        val matrix = clusteredHeatmap(values, rows, columns).panels.last().spec
        val pipeline = PlotPipeline()
        val frame = pipeline.frame(matrix, 500f, 400f)
        fun cell(text: String) = frame.marks.first { it.text.startsWith(text) }
        fun near(a: Float, b: Float, step: Float) = abs(abs(a - b) - step) < 0.5f
        val height = pipeline.last!!.panel.height / 4
        val width = pipeline.last!!.panel.width / 3
        assertTrue(near(cell("a, p").y, cell("c, p").y, height))
        assertTrue(near(cell("b, p").y, cell("d, p").y, height))
        assertTrue(near(cell("a, p").x, cell("a, r").x, width))
        assertEquals("a, q: 1", cell("a, q").text)
        assertEquals(12, frame.marks.size)
    }

    @Test
    fun everyRowAndColumnHasItsName() {
        assertTrue(names().containsAll(rows + columns))
        assertTrue(names(clusterColumns = false).containsAll(rows + columns))
        assertEquals(listOf(3, 2), listOf(true, false).map { clusteredHeatmap(values, rows, columns, clusterColumns = it).panels.size })
    }

    @Test
    fun theTreesZoomWithTheMatrix() {
        val frame = FigurePipeline().frame(clusteredHeatmap(values, rows, columns), 600f, 500f)
        val view = frame.reduce(FigureView.Initial, 2, PlotAction.ZoomAt(2.0))
        assertTrue(view[2].x != null && view[2].y != null)
        assertEquals(view[2].x, view[0].x, "the tree above follows x")
        assertEquals(view[2].y, view[1].y, "the tree on the left follows y")
        assertEquals(null, view[0].y)
        assertEquals(null, view[1].x)
    }

    @Test
    fun wrongInputFails() {
        assertFailsWith<IllegalArgumentException> { clusteredHeatmap(values, rows.take(2), columns) }
        assertFailsWith<IllegalArgumentException> { clusteredHeatmap(values, rows, columns.take(2)) }
        assertFailsWith<IllegalArgumentException> { clusteredHeatmap(values.map { it.copyOf().also { r -> r[0] = Double.NaN } }, rows, columns) }
    }
}
