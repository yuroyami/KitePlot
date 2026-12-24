/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRange
import io.github.yuroyami.kiteplot.pipeline.Builder
import io.github.yuroyami.kiteplot.pipeline.HeldMargins
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RowLooksTest {
    private class Row(val x: Int, val y: Double, val kind: String)

    private val rows = List(12) { Row(it / 3, it * 1.5 + it % 3 * 10, listOf("Plan", "Forecast", "Actual")[it % 3]) }
    private fun lines(style: LineScope<Row>.() -> Unit) = plot { line(rows, x = { it.x }, y = { it.y }, style = style) }
    private fun frame(spec: PlotSpec) = PlotPipeline().frame(spec, 480f, 320f)

    @Test
    fun eachRowHasItsOpacity() {
        val red = PlotColor(0xFFFF0000.toInt())
        fun alphas(style: PointScope<Row>.() -> Unit) =
            Builder.build(plot { point(rows.take(4), x = { it.x }, y = { it.y }, style = style) }, Theme.KiteLight).layers.single().let { l -> List(4) { l.colorOf(it).alpha } }
        assertEquals(listOf(255, 128, 0, 255), alphas { color(red); alpha { listOf(1f, 0.5f, -3f, 7f)[rows.indexOf(it)] } })
        // A row without a usable number keeps the opacity of the mark.
        assertEquals(alphas { }, alphas { alpha { Float.NaN } })
        // It works together with a color scale.
        assertEquals(listOf(128, 128, 128, 128), alphas { colorBy { it.kind }; alpha { 0.5f } })
        val built = Builder.build(plot { point(rows, x = { it.x }, y = { it.y }) { color(red); alpha { 0.5f } } }, Theme.KiteLight).layers.single()
        assertEquals(red.argb and 0xFFFFFF, built.colorOf(0).argb and 0xFFFFFF)
    }

    @Test
    fun aLineForEachCategoryHasItsOwnDash() {
        val f = frame(lines { dashBy { it.kind } })
        val drawn = f.scene.layers.filter { it.id.startsWith("mark") || it.id == "legend" }
        val legend = drawn.single { it.id == "legend" }.items.filterIsInstance<PolylineBatch>()
        assertEquals(3, legend.size)
        assertNull(legend[0].stroke.dash)
        assertEquals(3, legend.map { it.stroke.dash?.toList() }.distinct().size)
        val all = f.scene.layers.filter { it.id != "legend" }.flatMap { it.items }.filterIsInstance<PolylineBatch>().filter { it.lineLength(0) == 4 }
        assertEquals(legend.map { it.stroke.dash?.toList() }, all.map { it.stroke.dash?.toList() })
        assertTrue(f.marks.first().text.startsWith("Plan, "), f.marks.first().text)
    }

    @Test
    fun oneLegendShowsColorAndDash() {
        val legend = frame(lines { colorBy { it.kind }; dashBy { it.kind } }).scene.layers.single { it.id == "legend" }.items.filterIsInstance<PolylineBatch>()
        assertEquals(3, legend.size)
        assertEquals(3, legend.map { it.stroke.color }.distinct().size)
        assertEquals(3, legend.map { it.stroke.dash?.toList() }.distinct().size)
    }

    @Test
    fun eachSegmentHasTheDashOfItsCategory() {
        fun drawn(style: LinkScope<Row>.() -> Unit) = frame(plot { segment(rows, x = { it.x }, y = { it.y }, xEnd = { it.x + 1 }, yEnd = { it.y + 2 }, style = style) }).scene.layers
        val layers = drawn { dashBy { it.kind } }
        val legend = layers.single { it.id == "legend" }.items.filterIsInstance<PolylineBatch>()
        val marks = layers.filter { it.id.startsWith("mark") }.flatMap { it.items }.filterIsInstance<PolylineBatch>()
        assertEquals(3, legend.map { it.stroke.dash?.toList() }.distinct().size)
        assertEquals(legend.map { it.stroke.dash?.toList() }, marks.map { it.stroke.dash?.toList() })
        assertEquals(listOf(4, 4, 4), marks.map { it.lineCount })
        // Two scales give one batch for each pair of a dash and a color.
        val both = drawn { dashBy { it.kind }; colorBy { it.x } }.filter { it.id.startsWith("mark") }.flatMap { it.items }.filterIsInstance<PolylineBatch>()
        assertEquals(12, both.size)
        // Without categories nothing changes.
        assertEquals(1, drawn { dash(6f) }.filter { it.id.startsWith("mark") }.flatMap { it.items }.filterIsInstance<PolylineBatch>().size)
    }

    @Test
    fun aStatKeepsTheDashOfItsGroup() {
        val spec = plot { cumulative(rows, x = { it.x }, y = { it.y }) { dashBy { it.kind } } }
        assertEquals(3, frame(spec).scene.layers.single { it.id == "legend" }.items.filterIsInstance<PolylineBatch>().size)
        // A curve makes its own rows, and still knows its category.
        val curve = plot { density(rows, x = { it.y }) { dashBy { it.kind } } }
        assertEquals(3, Builder.build(curve, Theme.KiteLight).layers.single().groupCount)
        frame(curve)
    }

    @Test
    fun heldMarginsOnlyGrowAndThenFitAgain() {
        val held = HeldMargins()
        val key = "size"
        assertContentEquals(floatArrayOf(40f, 10f), held.of(floatArrayOf(20f, 10f), 1f, key, floatArrayOf(40f, 5f)))
        assertContentEquals(floatArrayOf(60f, 10f), held.of(floatArrayOf(60f, 2f), 1f, key, floatArrayOf(40f, 10f)))
        assertContentEquals(floatArrayOf(40f, 6f), held.of(floatArrayOf(20f, 2f), 0.5f, key, floatArrayOf(60f, 10f)))
        assertContentEquals(floatArrayOf(30f, 4f), held.of(floatArrayOf(20f, 2f), 0.25f, key, floatArrayOf(40f, 6f)))
        assertContentEquals(floatArrayOf(20f, 2f), held.of(floatArrayOf(20f, 2f), 0f, key, floatArrayOf(30f, 4f)))
    }

    @Test
    fun thePlotAreaStaysCalmWhileTheViewMoves() {
        val wide = plot { line(List(200) { it }, x = { it }, y = { it * 1_000.0 }) }
        fun view(k: Int) = PlotView(null, ViewRange(k * 100.0, k * 100.0 + 300.0))
        fun left(hold: Float): List<Float> = PlotPipeline().let { p ->
            p.frame(wide, 480f, 320f)
            p.marginHold = hold
            (0..12).map { p.frame(wide, 480f, 320f, view = view(it)).panel.left }
        }
        val free = left(0f)
        val calm = left(1f)
        assertTrue(free.distinct().size > 1, "the labels change their width: $free")
        assertTrue(calm.zipWithNext().all { (a, b) -> b >= a - 0.01f }, "the margin never shrinks: $calm")
        // After the hold, the plot is where it would have been.
        val p = PlotPipeline()
        p.marginHold = 1f
        p.frame(wide, 480f, 320f)
        p.frame(wide, 480f, 320f, view = view(0))
        p.marginHold = 0f
        assertEquals(PlotPipeline().frame(wide, 480f, 320f, view = view(0)).panel, p.frame(wide, 480f, 320f, view = view(0)).panel)
    }

    private fun same(a: SceneRect, b: SceneRect) = abs(a.left - b.left) < 0.01f && abs(a.bottom - b.bottom) < 0.01f

    @Test
    fun aFigureHoldsItsMarginsToo() {
        val wide = plot { line(List(200) { it }, x = { it }, y = { it * 1_000.0 }) }
        val spec = figure(1, 2) { panel(wide, 0, 0); panel(wide, 0, 1) }
        val p = io.github.yuroyami.kiteplot.pipeline.FigurePipeline()
        val full = p.frame(spec, 700f, 300f).panels
        var view = io.github.yuroyami.kiteplot.interact.FigureView.Initial
        for (i in 0..1) view = view.with(i, PlotView(null, ViewRange(0.0, 5.0)))
        p.marginHold = 1f
        val held = p.frame(spec, 700f, 300f, view = view).panels
        assertTrue(full.indices.all { same(full[it], held[it]) }, "$full and $held")
        p.marginHold = 0f
        assertTrue(p.frame(spec, 700f, 300f, view = view).panels[0].left < held[0].left)
    }
}
