/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecipesTest {
    private fun marks(spec: PlotSpec) = PlotPipeline().scene(spec, 400f, 300f).layers.first { it.id == "marks" }.items

    @Test
    fun aLollipopHasAStemFromZeroAndNoCaps() {
        val items = marks(plot { lollipop(listOf("a" to 3.0, "b" to 5.0), x = { it.first }, y = { it.second }) })
        assertEquals(2, items.filterIsInstance<PolylineBatch>().single().starts.size, "one stem per category and no caps")
        assertEquals(2, items.filterIsInstance<PointBatch>().single().points.size / 2)
        val built = Builder.build(plot { lollipop(listOf("a" to 3.0), x = { it.first }, y = { it.second }) }, Theme.KiteLight)
        assertTrue(built.y.positionOf(0.0) in 0.0..0.1, "the stems start at zero, near the bottom of the scale")
    }

    @Test
    fun aDumbbellHasTwoNamedDotsAndAStemWithoutADot() {
        val rows = listOf(Triple("x", 1.0, 4.0), Triple("y", 2.0, 3.0))
        val spec = plot { dumbbell(rows, x = { it.first }, from = { it.second }, to = { it.third }, fromLabel = "2020", toLabel = "2025") }
        assertEquals(listOf("2020", "2025"), spec.layers.drop(1).map { it.name })
        val items = marks(spec)
        assertEquals(2, items.filterIsInstance<PointBatch>().size, "the stem layer draws no dots")
    }

    @Test
    fun aBumpChartReversesYOnTopOfTheUserAxisAndAFunnelHidesItsValues() {
        val ranks = listOf(Triple(1, 1, "a"), Triple(2, 2, "a"), Triple(1, 2, "b"), Triple(2, 1, "b"))
        val bump = plot {
            yAxis { title = "Rank" }
            bump(ranks, x = { it.first }, rank = { it.second }, series = { it.third })
        }
        assertTrue(bump.y.reversed && bump.y.title == "Rank")
        val funnel = plot { funnel(listOf("Visit" to 100.0, "Cart" to 40.0, "Buy" to 10.0), stage = { it.first }, value = { it.second }) }
        assertTrue(funnel.x.reversed && !funnel.y.visible)
    }

    @Test
    fun aWaterfallStartsEachBarWhereTheLastOneEndedAndAddsATotal() {
        val built = Builder.build(plot { waterfall(listOf("Start" to 10.0, "Loss" to -4.0, "Gain" to 7.0), x = { it.first }, delta = { it.second }) }, Theme.KiteLight)
        val layer = built.layers.single()
        assertEquals(listOf(0.0, 10.0, 6.0, 0.0), layer.yMin!!.toList())
        assertEquals(listOf(10.0, 6.0, 13.0, 13.0), layer.y!!.numbers!!.toList())
        val bars = marks(plot { waterfall(listOf("Start" to 10.0, "Loss" to -4.0, "Gain" to 7.0), x = { it.first }, delta = { it.second }) })
            .filterIsInstance<RectBatch>().single()
        assertEquals(listOf(0x26A69A, 0xEF5350, 0x26A69A, 0x5C6BC0), bars.fills.map { it and 0xFFFFFF })
    }
}
