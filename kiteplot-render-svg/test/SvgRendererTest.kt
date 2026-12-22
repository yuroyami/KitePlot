/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.svg

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.mark
import io.github.yuroyami.kiteplot.markOf
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class SvgRendererTest {
    @Test
    fun userStringsAreEscaped() {
        val svg = plot {
            title = "<script>alert('x')</script> & more"
            point(listOf("a<b" to 1.0, "c\"d" to 2.0), x = { it.first }, y = { it.second })
        }.toSvg(400f, 300f)
        assertFalse("<script>" in svg, "a raw script tag is in the SVG")
        assertTrue("&lt;script&gt;alert(&apos;x&apos;)&lt;/script&gt; &amp; more" in svg)
        assertTrue("a&lt;b" in svg && "c&quot;d" in svg)
    }

    @Test
    fun theSvgCarriesARoleATitleAndTheSummary() {
        val svg = plot {
            title = "Load"
            line((0..9).toList(), x = { it.toDouble() }, y = { it.toDouble() }) { name = "load" }
        }.toSvg(400f, 300f)
        val id = Regex("<title id=\"(kp\\w+)-title\">Load</title>").find(svg)!!.groupValues[1]
        assertTrue("role=\"img\"" in svg && "aria-labelledby=\"$id-title $id-desc\"" in svg)
        assertTrue(Regex("<desc id=\"$id-desc\">Line plot: Load\\..*Load: rising").containsMatchIn(svg), svg.lines().take(4).joinToString("\n"))
    }

    @Test
    fun markersAreOneSymbolPlacedWithUse() {
        val svg = plot { point((1..50).toList(), x = { it.toDouble() }, y = { it.toDouble() }) }.toSvg(400f, 300f)
        val id = Regex("<circle id=\"(kp\\w+-m-circle)\"").findAll(svg).single().groupValues[1]
        assertEquals(50, Regex("<use href=\"#$id\"").findAll(svg).count())
    }

    @Test
    fun twoPlotsOnOnePageShareNoId() {
        fun svg(n: Int) = plot { title = "Plot $n"; point((1..5).toList(), x = { it.toDouble() }, y = { it.toDouble() * n }) }.toSvg(400f, 300f)
        fun ids(svg: String) = Regex(" id=\"([^\"]+)\"").findAll(svg).map { it.groupValues[1] }.toList()
        val a = ids(svg(1))
        val b = ids(svg(2))
        assertEquals(a.size, a.toSet().size, "an id repeats in one plot")
        assertTrue(a.isNotEmpty() && a.none { it in b }, "both plots use ${a.filter { it in b }}")
        // Every reference points at an id of the same plot.
        val refs = Regex("(?:url\\(#|href=\"#)([^)\"]+)").findAll(svg(1)).map { it.groupValues[1] }.toSet()
        assertTrue(refs.isNotEmpty() && refs.all { it in a }, "broken references: ${refs - a.toSet()}")
        assertEquals(svg(1), svg(1), "the same plot gives the same file")
        val scene = plot { point(listOf(1.0, 2.0), x = { it }, y = { it }) }.toScene(200f, 150f)
        assertTrue(ids(SvgRenderer.render(scene, SvgOptions(idPrefix = "first"))).all { it.startsWith("first-") })
        assertFailsWith<IllegalArgumentException> { SvgOptions(idPrefix = "a b") }
    }

    @Test
    fun coordinatesHaveAtMostTwoDecimalsAndNoNegativeZero() {
        val rnd = Random(2)
        val svg = plot { line((0 until 300).toList(), x = { it * 0.731 }, y = { rnd.nextDouble(-1.0, 1.0) }) }.toSvg(640f, 400f)
        // Numbers in path data and in coordinate attributes. Ids are not numbers.
        val values = Regex("(?:\\sd|\\sx|\\sy|width|height)=\"([^\"]*)\"").findAll(svg).map { it.groupValues[1] }.joinToString(" ")
        val numbers = Regex("-?\\d+(\\.\\d+)?").findAll(values).map { it.value }.toList()
        assertTrue(numbers.isNotEmpty())
        numbers.forEach { n ->
            assertTrue(n.substringAfter('.', "").length <= 2, "number $n has more than two decimals")
            assertFalse(n == "-0", "negative zero")
        }
        assertTrue(Regex("<path d=\"M[\\d.]+ [\\d.]+l").containsMatchIn(svg), "lines are not in relative commands")
    }

    @Test
    fun aMillionPointLineStaysUnderTwoMegabytes() {
        val n = 1_000_000
        var acc = 0.0
        val rnd = Random(4)
        val ys = DoubleArray(n) { acc += rnd.nextDouble(-1.0, 1.0); acc }
        val svg = plot { line((0 until n).toList(), x = { it.toDouble() }, y = { ys[it] }) }.toSvg(800f, 400f)
        println("SVG of one million points: ${svg.length} bytes")
        assertTrue(svg.length <= 2_000_000, "${svg.length} bytes")
    }

    @Test
    fun markLabelsWriteOneLabelledElementPerMark() {
        val spec = io.github.yuroyami.kiteplot.plot { point(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) { name = "dots <3" } }
        val scene = spec.toScene(300f, 200f)
        val plain = SvgRenderer.render(scene)
        val labelled = SvgRenderer.render(scene, SvgOptions(markLabels = true))
        assertTrue("aria-label" !in plain)
        assertEquals(3, Regex("role=\"img\" aria-label=").findAll(labelled).count())
        assertTrue("dots &lt;3" in labelled && "dots <3" !in labelled)
    }

    @Test
    fun customMarksAndDrawHooksReachTheSvg() {
        val star = markOf<Pair<Double, Double>>("star") {
            draw { _, x, y -> text("*", x, y) }
        }
        val svg = plot {
            drawAbovePanel { text("note above", panel.left + 4f, panel.top + 12f) }
            mark(star, listOf(1.0 to 2.0, 2.0 to 3.0), x = { it.first }, y = { it.second })
        }.toSvg(300f, 200f)
        assertTrue("note above" in svg)
        assertEquals(2, Regex(">\\*<").findAll(svg).count(), "one star for each row")
    }

    @Test
    fun aStackOnALogAxisWritesASvg() {
        val rows = listOf("a" to 1.0, "b" to 20.0)
        val svg = plot { yAxis { log() }; bar(rows, x = { "x" }, y = { it.second }) { colorBy { it.first }; stack() } }.toSvg(400f, 300f)
        assertTrue("NaN" !in svg)
    }

    @Test
    fun aGradientToAnInvisibleColorKeepsItsOwnColor() {
        val fill = io.github.yuroyami.kiteplot.scene.Fill.LinearGradient(0f, 0f, 0f, 10f, floatArrayOf(0f, 1f), intArrayOf(0xFF16A34A.toInt(), 0x002563EB))
        val box = io.github.yuroyami.kiteplot.scene.ScenePath.build { moveTo(0f, 0f); lineTo(10f, 0f); lineTo(10f, 10f); close() }
        val svg = SvgRenderer.render(
            io.github.yuroyami.kiteplot.scene.Scene(10f, 10f, listOf(io.github.yuroyami.kiteplot.scene.Layer("a", listOf(io.github.yuroyami.kiteplot.scene.PathItem(box, fill))))),
        )
        val stops = Regex("<stop [^>]*>").findAll(svg).map { it.value }.toList()
        assertTrue("#16a34a" in stops[1] && "stop-opacity=\"0\"" in stops[1], "$stops")
    }
}
