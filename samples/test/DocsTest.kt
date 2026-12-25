/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.StringColumn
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
        "units" to hikePlot.toSvg(640f, 320f),
        "peaks" to peakPlot.toSvg(640f, 320f),
        "time" to timeSeries().toSvg(640f, 320f),
        "stream" to livePlot().toSvg(640f, 320f),
        "waterfall" to waterfall().toSvg(640f, 320f),
        "facets" to facets().toSvg(640f, 320f),
        "histogram" to distribution().toSvg(640f, 320f),
        "reference" to predictions().toSvg(640f, 320f),
        "durations" to splitTimes().toSvg(640f, 320f),
        "dashes" to salesByKind().toSvg(640f, 300f),
        "steps" to airQuality().toSvg(640f, 320f),
        "streamgraph" to streamGraph().toSvg(640f, 320f),
        "math" to mathLabels().toSvg(640f, 320f),
        "mark" to windMap().toSvg(640f, 320f),
        "batch" to spikePlot().toSvg(640f, 320f),
        "coordinates" to floorPlot().toSvg(640f, 320f),
        "signal" to vibration().toSvg(640f, 420f),
        "million" to aMillionPoints().toSvg(640f, 320f),
        "finance" to priceAndRsi().toSvg(640f, 420f),
        "map" to flightsFromLisbon().toSvg(640f, 360f),
        "countries" to continents().toSvg(640f, 320f),
        "hexmap" to strikes(java.util.Random(6).let { r -> List(6000) { k -> listOf(-60.0, 22.0, 110.0)[k % 3] + r.nextGaussian() * 16 to r.nextGaussian() * 12 } }).toSvg(640f, 320f),
        "drawings" to drawnPrices(),
        "theme" to themedPlot().toSvg(640f, 360f),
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
    fun theJsonOfTheDocsIsWhatThePlotWrites() {
        val sales = DataTable.of("region" to StringColumn(listOf("North", "South")), "total" to DoubleColumn(doubleArrayOf(4200.0, 3100.0)))
        assertEquals(salesJson, salesAsJson(sales))
        assertEquals("Sales by region", salesFromJson(salesJson, sales).title.toString())
    }

    @Test
    fun everyPageUsesSectionsAndPicturesThatExist() {
        val pages = docs.listFiles { f -> f.extension == "md" }!!
        val headings = File(docs, "gallery").listFiles { f -> f.extension == "md" }!!.associate { page ->
            page.nameWithoutExtension to Regex("""(?m)^#+ (.+)""").findAll(page.readText()).map { it.groupValues[1].lowercase().replace(' ', '-') }.toSet()
        }
        val shown = HashSet<String>()
        for (page in pages) {
            val text = page.readText()
            for (m in Regex("""--8<-- "([\w/@]+\.kt):(\w+)"""").findAll(text)) {
                val (file, section) = m.destructured
                val source = File(docs.parentFile, file).readText()
                assertTrue("[start:$section]" in source && "[end:$section]" in source, "${page.name}: $file has no section $section")
            }
            for (m in Regex("""gallery/([\w-]+)\.md#([\w-]+)""").findAll(text)) {
                val (group, heading) = m.destructured
                assertTrue(heading in headings[group].orEmpty(), "${page.name}: the gallery has no heading ${m.value}")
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
