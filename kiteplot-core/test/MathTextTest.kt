/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.text.math.MathText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MathTextTest {
    private val style = TextStyle(size = 20f)

    private fun items(tex: String): List<SceneItem> {
        val out = ArrayList<SceneItem>()
        MathText.layout(markupOf(math(tex)), style, TextShaper.Monospace).emit(0f, 0f, out)
        return out
    }

    private fun runs(tex: String) = items(tex).filterIsInstance<TextRun>()
    private fun run(tex: String, text: String) = runs(tex).single { it.text == text }

    @Test
    fun aSuperscriptIsSmallerAndAboveTheBaseline() {
        val x = run("x^2", "x")
        val two = run("x^2", "2")
        assertEquals(0f, x.y)
        assertTrue(two.y < -5f, "the exponent sits above the baseline: ${two.y}")
        assertEquals(14f, two.style.size, "a script is 0.7 of the size")
        assertTrue(two.x >= 12f, "the exponent follows the base")
        assertTrue(x.style.italic, "a letter is italic")
        assertTrue(!two.style.italic, "a digit is upright")
    }

    @Test
    fun aSubscriptSitsBelowAndBothScriptsDoNotTouch() {
        assertTrue(run("x_i", "i").y > 2f)
        val sup = run("x_i^2", "2")
        val sub = run("x_i^2", "i")
        assertEquals(12f, sub.x, 0.01f, "the subscript starts right after the base")
        assertTrue(sup.x > sub.x && sup.x - sub.x < 2f, "the superscript moves right by the slant of an italic base")
        assertTrue(sub.y - sup.y >= 0.7f * 14f, "the scripts keep a gap: ${sup.y} and ${sub.y}")
    }

    @Test
    fun aFractionStacksTheNumeratorOverABarOverTheDenominator() {
        val all = items("\\frac{a}{b}")
        val a = all.filterIsInstance<TextRun>().single { it.text == "a" }
        val b = all.filterIsInstance<TextRun>().single { it.text == "b" }
        val bar = all.filterIsInstance<PathItem>().single()
        assertTrue(a.y < 0f && b.y > 0f, "the numerator is up and the denominator down: ${a.y}, ${b.y}")
        assertTrue(bar.fill != null)
        assertEquals(a.x, b.x, 0.01f, "both parts are centered")
        assertEquals(14f, a.style.size, "an inline fraction uses the script size")
        assertEquals(20f, runs("\\dfrac{a}{b}").first().style.size, "dfrac keeps the full size")
    }

    @Test
    fun aRadicalDrawsItsSignAndKeepsTheBodyInside() {
        val all = items("\\sqrt{x}")
        val sign = all.filterIsInstance<PathItem>().single()
        assertTrue(sign.stroke != null)
        assertTrue(all.filterIsInstance<TextRun>().single().x > 5f, "the body sits right of the sign")
        val indexed = runs("\\sqrt[3]{x}")
        assertEquals(10f, indexed.single { it.text == "3" }.style.size, "the index uses the scriptscript size")
    }

    @Test
    fun spacingFollowsTheAtomClasses() {
        // A binary plus gets a medium space on each side, a relation a thick one, and a leading minus none.
        val plus = runs("a+b")
        assertEquals(12f + 20f * 4 / 18, plus[1].x, 0.01f)
        val eq = runs("a=b")
        assertEquals(12f + 20f * 5 / 18, eq[1].x, 0.01f)
        val minus = runs("-b")
        assertEquals("\u2212", minus[0].text)
        assertEquals(12f, minus[1].x, 0.01f, "a leading minus is a sign, with no space")
    }

    @Test
    fun symbolsFontsAndFunctionNamesMapToTheirCharacters() {
        assertEquals(listOf("\u03B1", "\u2264", "\u221E"), runs("\\alpha \\leq \\infty").map { it.text })
        assertTrue(run("\\alpha", "\u03B1").style.italic)
        assertTrue(!run("\\Gamma", "\u0393").style.italic)
        assertEquals("\u211D", runs("\\mathbb{R}").single().text)
        assertEquals("\u2112", runs("\\mathcal{L}").single().text)
        assertEquals("\uD835\uDD3C", runs("\\mathbb{E}").single().text)
        assertTrue(run("\\mathbf{v}", "v").style.weight.value == 700)
        val sin = run("\\sin x", "sin")
        assertTrue(!sin.style.italic, "a function name is upright")
        assertTrue(run("\\sin x", "x").x > sin.x + 3 * 12f, "a thin space follows a function name")
    }

    @Test
    fun aLimitTakesItsScriptsBelowAndASumAbove() {
        val lim = runs("\\lim_{n\\to\\infty}")
        val word = lim.single { it.text == "lim" }
        assertTrue(lim.single { it.text == "n" }.y > word.y + 5f, "the limit script is below")
        val sum = runs("\\sum_{i=1}^{n}")
        val sigma = sum.single { it.text == "\u2211" }
        assertTrue(sum.single { it.text == "n" }.y < sigma.y - 20f, "the upper limit is above the sign")
        val integral = runs("\\int_0^1")
        assertTrue(integral.single { it.text == "1" }.x > integral.single { it.text == "\u222B" }.x, "an integral keeps its limits at the side")
    }

    @Test
    fun leftAndRightGrowAroundTheirBody() {
        val all = items("\\left(\\frac{a}{b}\\right)")
        val parens = all.filterIsInstance<PathItem>().filter { it.stroke != null }
        assertEquals(2, parens.size, "two drawn parentheses")
        val box = MathText.layout(markupOf(math("\\left(\\frac{a}{b}\\right)")), style, TextShaper.Monospace)
        val flat = MathText.layout(markupOf(math("(x)")), style, TextShaper.Monospace)
        assertTrue(box.ascent + box.descent > flat.ascent + flat.descent, "the delimiters are taller than plain ones")
    }

    @Test
    fun anUnknownCommandDrawsAsTextAndIsReported() {
        assertEquals("\\foo", runs("\\foo + x").first().text)
        val spec = plot {
            title = math("\\foo x")
            point(listOf(1.0 to 2.0), x = { it.first }, y = { it.second })
        }
        val pipeline = PlotPipeline()
        pipeline.scene(spec, 300f, 200f)
        assertEquals(listOf("unknown math command \\foo in the title"), pipeline.last!!.diagnostics.warnings)
    }

    @Test
    fun aMathTitleBecomesAGroupAndTheLayoutMeasuresItWhole() {
        val spec = plot {
            title = labelOf("Energy ", math("E = mc^2"))
            yAxis { title = labelOf("Speed (", math("m\\,s^{-1}"), ")") }
            point(listOf(1.0 to 2.0, 2.0 to 3.0), x = { it.first }, y = { it.second })
        }
        val scene = PlotPipeline().scene(spec, 400f, 300f)
        fun all(items: List<SceneItem>): List<SceneItem> = items.flatMap { if (it is Group) all(it.items) + it else listOf(it) }
        val flat = scene.layers.flatMap { all(it.items) }
        assertTrue(flat.filterIsInstance<TextRun>().none { MathText.has(it.text) }, "no run keeps the math markers")
        assertTrue(flat.filterIsInstance<TextRun>().any { it.text == "Energy " }, "the text around the math keeps its style")
        assertTrue(flat.filterIsInstance<TextRun>().any { it.text == "c" } && flat.filterIsInstance<TextRun>().any { it.text == "2" && it.style.size < 14f })
        val groups = scene.layers.flatMap { it.items }.filterIsInstance<Group>()
        assertEquals(2, groups.size, "the title and the y axis title")
        assertTrue(groups.any { it.transform.b != 0f }, "the y axis title keeps its rotation")
    }

    @Test
    fun aMathLabelReadsAsPlainText() {
        assertEquals("Speed (m s^(\u22121))", labelOf("Speed (", math("m\\,s^{-1}"), ")").toString())
        assertEquals("\u03B1/\u03B2", math("\\frac{\\alpha}{\\beta}").toString())
        assertEquals("plain", labelOf("plain").toString())
    }

    @Test
    fun primesFollowTheBaseAtFullSize() {
        val prime = run("f''(x)", "\u2032\u2032")
        assertEquals(20f, prime.style.size)
        assertEquals(0f, prime.y)
    }
}
