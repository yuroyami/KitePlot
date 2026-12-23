/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.PlotWords
import io.github.yuroyami.kiteplot.pipeline.DropReason
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlotWordsTest {
    private object German : PlotWords() {
        override fun plotOf(mark: String?) = if (mark == "line") "Liniendiagramm" else "Diagramm"
        override fun series(count: Int, names: List<String>) = if (count == 1) "1 Reihe" else "$count Reihen"
        override fun range(axis: String, from: String, to: String) = "$axis von $from bis $to"
        override val rising get() = "steigend"
        override fun lowest(value: String, at: String) = "bei $at am kleinsten mit $value"
        override fun highest(value: String, at: String) = "bei $at am gr\u00f6\u00dften mit $value"
        override fun last(value: String) = "zuletzt $value"
        override fun notShown(counts: Map<DropReason, Int>) = "${counts.values.sum()} Werte fehlen"
        override fun median(value: String) = "Median $value"
        override val missing get() = "fehlt"
        override val figure get() = "Abbildung"
        override fun panels(count: Int) = "$count Felder"
        override fun panel(number: Int) = "Feld $number"
    }

    private val german = PlotLocale("de", NumberSymbols(decimal = ",", group = ".")).withWords(German)

    @Test
    fun theSummarySpeaksTheLanguageOfTheLocale() {
        val spec = plot {
            locale = german
            title = "Schritte"
            line(listOf(0.5, 1.5, null, 2.5), x = { it ?: 2.0 }, y = { it }) { name = "Tage" }
        }
        assertEquals(
            "Liniendiagramm: Schritte. 1 Reihe. x von 0,5 bis 2,5. y von 0,5 bis 2,5. " +
                "Tage: steigend, bei 0,5 am kleinsten mit 0,5, bei 2,5 am gr\u00f6\u00dften mit 2,5, zuletzt 2,5. 1 Werte fehlen.",
            PlotPipeline().frame(spec, 400f, 300f).summary,
        )
    }

    @Test
    fun tooltipsAndFiguresUseTheWordsToo() {
        val box = plot { locale = german; boxplot(listOf(1.0, 2.0, 3.0, 9.0), x = { "A" }, y = { it }) }
        val text = PlotPipeline().frame(box, 400f, 300f).marks.first().text
        assertTrue("Median 2,5" in text, text)
        val panel = plot { line(listOf(0.0, 1.0), x = { it }, y = { it }) }
        val summary = FigurePipeline().frame(figure(1, 2) { panel(panel, 0, 0); panel(panel, 0, 1) }, 600f, 300f, locale = german).summary
        assertTrue(summary.startsWith("Abbildung, 2 Felder. Feld 1: Liniendiagramm."), summary)
    }

    @Test
    fun otherWordsMakeAnotherLocale() {
        assertEquals(german, PlotLocale("de", NumberSymbols(decimal = ",", group = ".")).withWords(German))
        assertTrue(german != german.withWords(PlotWords.English))
    }
}
