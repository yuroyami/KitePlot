/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.svg

import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.area
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.histogram
import io.github.yuroyami.kiteplot.hline
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.pie
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.polarPlot
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Writes sample SVGs to build/gallery and parses each with a strict XML parser. */
@OptIn(ExperimentalKitePlotApi::class)
class SvgXmlTest {
    @Test
    fun everyGallerySvgIsWellFormedXml() {
        val rnd = Random(3)
        val regions = listOf("North", "South", "East")
        val sales = listOf("Jan", "Feb", "Mar", "Apr").flatMap { m -> regions.map { r -> Triple(m, r, rnd.nextDouble(-3.0, 12.0)) } }
        val specs: Map<String, PlotSpec> = mapOf(
            "line" to plot { title = "Waves & <tags>"; line((0 until 200).toList(), x = { it.toDouble() }, y = { sin(it / 9.0) }) { curve(Curve.Monotone) } },
            "bars" to plot { bar(sales, x = { it.first }, y = { it.third }) { colorBy { it.second }; stack(); cornerRadius(3f) } },
            "scatter" to plot { point((0 until 100).map { rnd.nextDouble() to rnd.nextDouble() }, x = { it.first }, y = { it.second }); hline(0.5) },
            "histogram" to plot { histogram((0 until 500).map { rnd.nextDouble() }, x = { it }) },
            "area" to plot { area((0 until 50).toList(), x = { it.toDouble() }, y = { it % 7.0 }) },
            "pie" to polarPlot { innerRadius = 0.5; pie(regions.map { it to rnd.nextDouble(1.0, 4.0) }, value = { it.second }, category = { it.first }) },
        )
        val out = File("build/gallery").apply { mkdirs() }
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        for ((name, spec) in specs) {
            val svg = spec.toSvg(640f, 400f)
            File(out, "$name.svg").writeText(svg)
            val doc = factory.newDocumentBuilder().parse(svg.byteInputStream())
            assertEquals("svg", doc.documentElement.localName, name)
        }
    }
}
