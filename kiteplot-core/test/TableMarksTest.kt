/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.StringColumn
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import io.github.yuroyami.kiteplot.stat.TimeStep
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The table form of a mark draws the same picture as its lambda form. */
class TableMarksTest {
    private class Row(val x: Double, val y: Double, val low: Double, val high: Double, val group: String)

    private val rows = List(40) { i -> val y = 5 + 3 * sin(i * 0.7) + i * 0.1; Row(i * 0.5, y, y - 1 - i % 3, y + 1 + i % 2, if (i % 3 == 0) "a" else "b") }
    private val table = DataTable.of(
        "x" to DoubleColumn(DoubleArray(40) { rows[it].x }),
        "y" to DoubleColumn(DoubleArray(40) { rows[it].y }),
        "low" to DoubleColumn(DoubleArray(40) { rows[it].low }),
        "high" to DoubleColumn(DoubleArray(40) { rows[it].high }),
        "group" to StringColumn(rows.map { it.group }),
    )

    private fun describe(items: List<SceneItem>): List<String> = items.flatMap { item ->
        when (item) {
            is RectBatch -> listOf("rects ${item.rects.toList()}")
            is PolylineBatch -> listOf("lines ${item.points.take(item.pointCount * 2)} ${item.stroke.color} ${item.stroke.width}")
            is PointBatch -> listOf("points ${item.points.toList()} ${item.sizes.toList()} ${item.fills.toList()}")
            is TriangleMesh -> listOf("mesh ${item.vertices.toList()} ${item.colors.toList()}")
            is PathItem -> listOf("path ${item.path.size} ${item.path.bounds()?.let { listOf(it.left, it.top, it.right, it.bottom) }} ${item.fill}")
            is TextRun -> listOf("text ${item.text} ${item.x} ${item.y}")
            is Group -> describe(item.items)
            is SemanticAnchor -> listOf("anchor ${item.key} ${item.label} ${item.bounds.left} ${item.bounds.top} ${item.bounds.right} ${item.bounds.bottom}")
            else -> listOf(item::class.simpleName.toString())
        }
    }

    private fun picture(spec: PlotSpec): List<String> = PlotPipeline().scene(spec, 400f, 300f).layers.flatMap { l -> listOf(l.id) + describe(l.items) }

    // The axis titles come from the column names, so both plots set their own.
    private fun same(name: String, byRow: CartesianScope.() -> Unit, byColumn: CartesianScope.() -> Unit) {
        fun spec(block: CartesianScope.() -> Unit) = plot { xAxis { title = "x" }; yAxis { title = "y" }; block() }
        val expected = picture(spec(byRow))
        assertTrue(expected.size > 5, "$name draws something")
        assertSame(expected, picture(spec(byColumn)), name)
    }

    // Names the first item that differs, because a whole picture is too long to read.
    private fun assertSame(expected: List<String>, actual: List<String>, name: String) {
        for (i in 0 until maxOf(expected.size, actual.size)) assertEquals(expected.getOrNull(i), actual.getOrNull(i), "$name, item $i")
    }

    @Test
    fun rowMarksMatch() {
        same("point", { point(rows, { it.x }, { it.y }) { colorBy { it.group }; sizeBy { it.high } } }, { point(table, "x", "y") { colorBy("group"); sizeBy("high") } })
        same("shapes", { point(rows, { it.x }, { it.y }) { shapeBy { it.group } } }, { point(table, "x", "y") { shapeBy("group") } })
        same("line", { line(rows, { it.x }, { it.y }) { group { it.group } } }, { line(table, "x", "y") { group("group") } })
        same("area", { area(rows, { it.x }, { it.y }) { yMin { it.low } } }, { area(table, "x", "y") { yMin("low") } })
        same("bar", { bar(rows, { it.x }, { it.y }) { yMin { it.low } } }, { bar(table, "x", "y") { yMin("low") } })
        same("text", { text(rows, { it.x }, { it.y }) { label { it.group } } }, { text(table, "x", "y") { label("group") } })
        same("errorbar", { errorbar(rows, { it.x }, { it.y }, { it.low }, { it.high }) }, { errorbar(table, "x", "y", "low", "high") })
        same("polygon", { polygon(rows, { it.x }, { it.y }) }, { polygon(table, "x", "y") })
        same("candlestick", { candlestick(rows, { it.x }, { it.y }, { it.high }, { it.low }, { (it.low + it.high) / 2 }) },
            { candlestick(withClose, "x", "y", "high", "low", "close") })
        same("ohlc", { ohlc(rows, { it.x }, { it.y }, { it.high }, { it.low }, { (it.low + it.high) / 2 }) }, { ohlc(withClose, "x", "y", "high", "low", "close") })
        same("segment", { segment(rows, { it.x }, { it.y }, { it.high }, { it.low }) }, { segment(table, "x", "y", "high", "low") })
        same("link", { link(rows, { it.x }, { it.y }, { it.high }, { it.low }) }, { link(table, "x", "y", "high", "low") })
        same("vector", { vector(rows, { it.x }, { it.y }, { it.low }, { it.high }, scale = 0.1) }, { vector(table, "x", "y", "low", "high", scale = 0.1) })
        same("trail", { trail(rows, { it.x }, { it.y }, { it.high }) }, { trail(table, "x", "y", "high") })
        same("tile", { tile(rows, { it.x }, { it.group }, { it.y }) }, { tile(table, "x", "group", "y") })
    }

    private val withClose = DataTable(table.names.associateWith { table[it] } + ("close" to DoubleColumn(DoubleArray(40) { (rows[it].low + rows[it].high) / 2 })))

    @Test
    fun statMarksMatch() {
        same("histogram", { histogram(rows, { it.y }) }, { histogram(table, "y") })
        same("density", { density(rows, { it.y }) }, { density(table, "y") })
        same("boxplot", { boxplot(rows, { it.group }, { it.y }) }, { boxplot(table, "group", "y") })
        same("violin", { violin(rows, { it.group }, { it.y }) }, { violin(table, "group", "y") })
        same("smooth", { smooth(rows, { it.x }, { it.y }) }, { smooth(table, "x", "y") })
        same("ecdf", { ecdf(rows, { it.y }) }, { ecdf(table, "y") })
        same("bin2d", { bin2d(rows, { it.x }, { it.y }, bins = 5) }, { bin2d(table, "x", "y", bins = 5) })
        same("hexbin", { hexbin(rows, { it.x }, { it.y }, bins = 5) }, { hexbin(table, "x", "y", bins = 5) })
        same("qq", { qq(rows, { it.y }) { colorBy { it.group } } }, { qq(table, "y") { colorBy("group") } })
        same("summary", { summary(rows, { it.group }, { it.y }) }, { summary(table, "group", "y") })
        same("rolling", { rolling(rows, { it.x }, { it.y }, window = 4) }, { rolling(table, "x", "y", window = 4) })
        same("density2d", { density2d(rows, { it.x }, { it.y }, gridSize = 20) }, { density2d(table, "x", "y", gridSize = 20) })
        same("cumulative", { cumulative(rows, { it.x }, { it.y }) }, { cumulative(table, "x", "y") })
        same("normalized", { normalized(rows, { it.x }, { it.y }) }, { normalized(table, "x", "y") })
        same("countBar", { countBar(rows, { it.group }) }, { countBar(table, "group") })
    }

    @Test
    fun polarMarksMatch() {
        fun both(name: String, a: PolarScope.() -> Unit, b: PolarScope.() -> Unit) = assertSame(picture(polarPlot(a)), picture(polarPlot(b)), name)
        both("pie", { pie(rows, { it.y }, { it.group }) }, { pie(table, "y", "group") })
        both("bar", { bar(rows, { it.group }, { it.y }) }, { bar(table, "group", "y") })
    }

    @Test
    fun aNumberColumnWorksAsCategories() {
        same("boxplot", { boxplot(rows, { it.x }, { it.y }) }, { boxplot(table, "x", "y") })
    }

    @Test
    fun aColumnOfTheWrongTypeIsAClearError() {
        val text = assertFailsWith<PlotSpecException> { plot { histogram(table, "group") } }
        assertTrue("'group' must hold numbers" in text.message!!)
        val time = assertFailsWith<PlotSpecException> { plot { resample(table, "x", "y", every = TimeStep.months(1)) } }
        assertTrue("'x' must hold times" in time.message!!)
        val missing = assertFailsWith<PlotSpecException> { plot { smooth(table, "x", "nope") } }
        assertTrue("no column 'nope'" in missing.message!!)
    }
}
