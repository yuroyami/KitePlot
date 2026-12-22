/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.svg

import io.github.yuroyami.kiteplot.math
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.text
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Fifty formulas that cover the TeX subset, as one SVG golden. Set KITEPLOT_RECORD_GOLDENS=1 to record it. */
class MathGalleryTest {
    private val formulas = listOf(
        "x^2", "x_i", "x_i^2", "e^{i\\pi} + 1 = 0", "E = mc^2",
        "\\frac{a}{b}", "\\dfrac{1}{1 + x^2}", "\\sqrt{2}", "\\sqrt[3]{x + y}", "\\sqrt{\\frac{a}{b}}",
        "\\alpha + \\beta = \\gamma", "\\Delta t \\approx 0.1\\,\\mathrm{s}", "\\sum_{i=1}^{n} i = \\frac{n(n+1)}{2}",
        "\\prod_{k=1}^{N} p_k", "\\int_0^1 x^2\\,dx = \\frac{1}{3}", "\\oint_C \\vec{E} \\cdot d\\vec{l}",
        "\\lim_{n \\to \\infty} \\left(1 + \\frac{1}{n}\\right)^n = e", "\\left[ \\frac{\\partial f}{\\partial x} \\right]",
        "\\left\\{ x \\in \\mathbb{R} : x > 0 \\right\\}", "\\left| \\vec{v} \\right|", "\\langle \\psi | \\phi \\rangle",
        "\\hat{x} + \\bar{y} + \\tilde{z}", "\\dot{x} = -k x", "\\ddot{\\theta} + \\omega^2 \\theta = 0", "\\overline{AB}",
        "\\widehat{xyz}", "\\mathcal{L}\\{f\\}(s)", "\\mathbb{E}[X] = \\mu", "\\mathbf{F} = m\\mathbf{a}", "\\mathfrak{g}",
        "\\nabla \\times \\mathbf{B} = \\mu_0 \\mathbf{J}", "\\sin^2\\theta + \\cos^2\\theta = 1", "\\log_{10} x",
        "\\max_{x \\in S} f(x)", "a \\leq b \\neq c \\geq d", "A \\subseteq B \\cup C", "p \\Rightarrow q", "f: X \\to Y",
        "\\forall \\epsilon > 0\\; \\exists \\delta", "n!", "\\binom{n}{k}", "x \\pm \\sigma",
        "10^{-3}\\,\\mathrm{mol}\\,\\mathrm{L}^{-1}", "T = 300\\,\\mathrm{K}", "\\text{rate} = k[A]^2", "\\sigma_{xy}^{2}",
        "f''(x)", "a_{n+1} = a_n + d", "\\frac{\\frac{1}{x} + 1}{x - 1}", "\\left\\lfloor \\frac{n}{2} \\right\\rfloor",
    )

    @Test
    fun fiftyFormulasMatchTheirGolden() {
        assertEquals(50, formulas.size)
        val rows = formulas.mapIndexed { i, f -> Triple(i % 2, -(i / 2).toDouble(), f) }
        val spec = plot {
            title = "Math text"
            text(rows, x = { 0.25 + 0.5 * it.first }, y = { it.second }) { label { math(it.third) } }
            xAxis { limits(0.0, 1.0); hide() }
        }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 900f, 1500f)
        assertTrue(pipeline.last!!.diagnostics.warnings.isEmpty(), "warnings: ${pipeline.last!!.diagnostics.warnings}")
        val svg = spec.toSvg(900f, 1500f)
        assertTrue('\uE000' !in svg && '\uE001' !in svg, "no math marker reaches the SVG")
        val file = File("goldens/math-formulas.svg")
        if (System.getenv("KITEPLOT_RECORD_GOLDENS") == "1" || !file.exists()) {
            file.parentFile.mkdirs()
            file.writeText(svg)
            println("recorded ${file.path}")
            return
        }
        assertEquals(file.readText(), svg, "the math golden changed. Check it, then record it again.")
    }
}
