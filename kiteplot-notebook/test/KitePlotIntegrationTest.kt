/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.notebook

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.jetbrains.kotlinx.jupyter.api.MimeTypedResult
import org.jetbrains.kotlinx.jupyter.testkit.JupyterReplTestCase

/** Runs cells in the Kotlin kernel, which finds the integration on the class path as a notebook does. */
class KitePlotIntegrationTest : JupyterReplTestCase() {
    private val cell = """plot { title = "Squares"; line(listOf(1, 2, 3), x = { it }, y = { it * it }) }"""

    private fun svgOf(code: String): String = assertIs<MimeTypedResult>(execRendered(code)).getValue("image/svg+xml")

    @Test
    fun aPlotShowsAsAnSvgWithNoImport() {
        val svg = svgOf(cell)
        assertTrue(svg.startsWith("<svg"), svg.take(80))
        assertTrue("Squares" in svg)
    }

    @Test
    fun thePlotOutputSetsTheSize() {
        val svg = try {
            svgOf("PlotOutput.width = 300f; PlotOutput.height = 200f\n$cell")
        } finally {
            PlotOutput.width = 640f
            PlotOutput.height = 400f
        }
        assertTrue("0 0 300 200" in svg, svg.take(200))
    }

    @Test
    fun aFigureShowsAsOneSvg() {
        val panel = cell.removePrefix("plot { ").removeSuffix(" }")
        val svg = svgOf("figure(1, 2) { panel(0, 0) { $panel }; panel(0, 1) { $panel } }")
        assertEquals(1, Regex("<svg").findAll(svg).count())
    }
}
