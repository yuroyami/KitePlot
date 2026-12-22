/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecondaryAxisTest {
    private val temps = listOf(1.0 to 2.0, 2.0 to 8.0, 3.0 to 5.0)
    private val rain = listOf(1.0 to 400.0, 2.0 to 100.0, 3.0 to 900.0)

    private fun twin() = plot {
        point(temps, x = { it.first }, y = { it.second }) { name = "Temperature" }
        secondaryY({ title = "Rain (mm)" }) { point(rain, x = { it.first }, y = { it.second }) { name = "Rain" } }
    }

    @Test
    fun secondaryLayersUseTheirOwnScaleAndAxisOnTheRight() {
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(twin(), 500f, 300f)
        val panel = pipeline.last!!.panel
        val marks = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PointBatch>()
        assertEquals(2, marks.size)
        // On their own scales, both peaks are near the top of the panel.
        for (m in marks) {
            val top = (0 until m.points.size / 2).minOf { m.points[it * 2 + 1] }
            assertTrue(top < panel.top + panel.height * 0.1f, "each series reaches the top of its own scale: $top")
        }
        assertNotEquals(marks[0].fills[0], marks[1].fills[0], "the two series get different colors")
        val texts = scene.layers.first { it.id == "text" }.items.filterIsInstance<TextRun>()
        val right = texts.filter { it.align == TextAnchor.Horizontal.Start && it.x > panel.right }
        assertTrue(right.any { it.text.contains("00") }, "the right axis labels the rain scale: ${right.map { it.text }}")
        assertTrue(texts.any { it.text == "Rain (mm)" && it.rotation == 90f })
        assertEquals("Rain (mm)", twin().y2?.title.toString())
    }

    @Test
    fun theHitTestFindsASecondaryPointAtItsOwnHeight() {
        val pipeline = PlotPipeline()
        val scene = pipeline.scene(twin(), 500f, 300f)
        val rainDots = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PointBatch>()[1]
        // The point of 100 mm at x = 2 sits at the bottom, under the temperature peak at the top.
        val hit = pipeline.last!!.nearest(rainDots.points[2], rainDots.points[3], radius = 4f)
        assertEquals("Rain", hit?.series)
        assertEquals(1, hit?.row)
    }

    @Test
    fun aPlotWithoutSecondaryLayersHasNoSecondAxis() {
        val spec = plot {
            secondaryY({ title = "unused" }) { }
            point(temps, x = { it.first }, y = { it.second })
        }
        assertNull(spec.y2, "an axis with no layers is dropped")
        val scene = PlotPipeline().scene(spec, 500f, 300f)
        assertTrue(scene.layers.first { it.id == "text" }.items.filterIsInstance<TextRun>().none { it.rotation == 90f })
    }
}
