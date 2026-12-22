/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LabelAndKeyTest {
    private class Row(val id: String, val x: Double, val y: Double)

    private val rows = listOf(Row("a", 1.0, 1.0), Row("b", 2.0, 2.0), Row("c", 3.0, 3.0))

    private fun runs(items: List<SceneItem>): List<String> = items.flatMap { if (it is Group) runs(it.items) else listOfNotNull((it as? TextRun)?.text) }

    @Test
    fun aLabelReadsAsPlainText() {
        val label = labelOf("Area (", math("m^2"), ")")
        assertEquals("Area (m^2)", label.toString())
        assertEquals("Area (m^2)", "$label")
        assertEquals(10, label.length)
        assertEquals(labelOf("Area (", math("m^2"), ")"), label)
        assertNotEquals(labelOf("Area (m^2)"), label)
    }

    @Test
    fun aPlainStringNeverTurnsIntoMath() {
        assertEquals("x^2", labelOf("\uE000x^2\uE001").toString())
        val scene = PlotPipeline().scene(plot { title = "\uE000x^2\uE001"; point(rows, x = { it.x }, y = { it.y }) }, 300f, 200f)
        assertTrue("x^2" in scene.layers.flatMap { runs(it.items) })
    }

    @Test
    fun aLegendLabelShowsMathAndTheNameStaysTheKey() {
        val p = PlotPipeline()
        val scene = p.scene(plot {
            for (n in 1..2) point(rows, x = { it.x }, y = { it.y * n }) { name = "power $n"; legendLabel = math("x^$n") }
        }, 400f, 300f)
        assertEquals(listOf("power 1", "power 2"), p.last!!.legend.map { it.series })
        assertEquals(listOf("x^1", "x^2"), p.last!!.legend.map { it.label.toString() })
        assertEquals(listOf("x^1", "x^2"), scene.anchors().filter { it.role == "legend" }.map { it.label })
        assertTrue(scene.layers.flatMap { runs(it.items) }.none { "x^" in it }, "the legend draws the math, not its source")
    }

    @Test
    fun aKeyFollowsItsRowWhenTheDataShifts() {
        fun spec(data: List<Row>) = plot { point(data, x = { it.x }, y = { it.y }) { name = "s"; key { it.id } } }
        val p = PlotPipeline()
        fun at(data: List<Row>, id: String): SemanticAnchor = p.scene(spec(data), 300f, 200f).anchors().first { it.key == MarkKey("s", id) }
        assertEquals(1, at(rows, "b").row)
        assertEquals(0, at(rows.drop(1), "b").row)
        assertEquals("s: 2, 2", at(rows.drop(1), "b").label)
    }

    @Test
    fun anAnimationMatchesRowsByKey() {
        // Both x values change, so without a key no row of the new plot matches a row of the old one.
        fun points(keyed: Boolean): Int {
            fun spec(shift: Double) = plot {
                xAxis { limits(0.0, 10.0) }
                yAxis { limits(0.0, 10.0) }
                point(rows, x = { it.x + shift }, y = { it.y }) { name = "s"; if (keyed) key { it.id } }
            }
            return PlotPipeline().tween(spec(0.0), spec(0.5), 0.5, 300f, 200f).scene.layers.first { it.id == "marks" }.items.filterIsInstance<PointBatch>().sumOf { it.count }
        }
        assertEquals(3, points(keyed = true))
        assertEquals(6, points(keyed = false))
    }
}
