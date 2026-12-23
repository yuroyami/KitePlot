/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kiteplot.render.svg.toSvg
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Keeps the pictures and the code of the docs in step with the library. KITEPLOT_RECORD_GOLDENS=1 writes the pictures. */
class DocsTest {
    private val docs = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "docs") }.first { File(it, "index.md").exists() }
    private val pictures = mapOf(
        "first" to firstPlot().toSvg(640f, 320f),
        "layers" to layeredPlot().toSvg(640f, 320f),
        "color" to coloredPlot().toSvg(640f, 400f),
        "table" to plotFromColumns().toSvg(640f, 320f),
        "time" to timeSeries().toSvg(640f, 320f),
        "stream" to livePlot().toSvg(640f, 320f),
        "facets" to facets().toSvg(640f, 320f),
        "histogram" to distribution().toSvg(640f, 320f),
        "math" to mathLabels().toSvg(640f, 320f),
        "mark" to windMap().toSvg(640f, 320f),
    )

    @Test
    fun thePicturesShowWhatTheLibraryDraws() {
        for ((name, svg) in pictures) {
            val file = File(docs, "images/$name.svg")
            if (System.getenv("KITEPLOT_RECORD_GOLDENS") == "1") file.writeText(svg)
            assertEquals(file.readText(), svg, "docs/images/$name.svg is old. Run the tests with KITEPLOT_RECORD_GOLDENS=1.")
        }
    }

    @Test
    fun everyPageUsesSectionsAndPicturesThatExist() {
        val sources = File(docs.parentFile, "samples/src").listFiles()!!.associate { it.name to it.readText() }
        val pages = docs.listFiles { f -> f.extension == "md" }!!
        val shown = HashSet<String>()
        for (page in pages) {
            val text = page.readText()
            for (m in Regex("""--8<-- "samples/src/(\w+\.kt):(\w+)"""").findAll(text)) {
                val (file, section) = m.destructured
                assertTrue("[start:$section]" in sources.getValue(file) && "[end:$section]" in sources.getValue(file), "${page.name}: $file has no section $section")
            }
            Regex("""\(images/(\w+)\.svg\)""").findAll(text).forEach { shown += it.groupValues[1] }
        }
        assertEquals(pictures.keys.sorted(), shown.sorted())
    }

    @Test
    fun theExportsAreFiles() {
        assertTrue(asSvg().startsWith("<svg"))
        assertEquals("PNG", asPng().copyOfRange(1, 4).decodeToString())
        assertEquals("GIF89a", asGif(firstPlot(), layeredPlot()).copyOf(6).decodeToString())
    }
}
