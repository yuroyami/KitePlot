/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.render.raster.toPng
import io.github.yuroyami.kiteplot.render.svg.SvgOptions
import io.github.yuroyami.kiteplot.render.svg.SvgRenderer
import io.github.yuroyami.kiteplot.render.svg.toSvg
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.three.toScene
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Keeps the pictures and the code of README.md in step with the library. KITEPLOT_RECORD_GOLDENS=1 writes the pictures. */
@OptIn(ExperimentalKitePlotApi::class)
class ReadmeTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "gallery/src/entries").exists() }
    private val readme = File(root, "README.md").readText()

    // The dark pictures have the page color of GitHub, so no edge shows around them.
    private val themes = mapOf("" to Theme.KiteLight, "-dark" to Theme.KiteDark.copy(background = PlotColor.rgb(0x0D1117)))

    /** The charts of the gallery that README.md shows. */
    private val tiles = listOf("globe", "candlestickChart", "sankeyDiagram", "ridgelinePlot", "scatterWithFit", "sunburst")

    private val charts = entries.associateBy { it.id }

    private fun draw(spec: PlotSpec, width: Float, height: Float, theme: Theme): String {
        val frame = PlotPipeline().apply { fallbackTheme = theme }.frame(spec, width, height, dark = theme.isDark)
        return SvgRenderer.render(frame.scene, SvgOptions(title = spec.title?.toString(), description = frame.summary))
    }

    private val pictures: Map<String, String> = buildMap {
        for ((suffix, theme) in themes) {
            put("waves$suffix", SvgRenderer.render(waves.toScene(880f, 400f, fromTheSide, theme), SvgOptions(title = "Two waves", description = waves.summary)))
            put("steps$suffix", draw(steps, 640f, 320f, theme))
            for (id in tiles) put(id + suffix, draw(charts.getValue(id).plot!!(), 420f, 270f, theme))
        }
    }

    @Test
    fun thePicturesShowWhatTheLibraryDraws() {
        for ((name, svg) in pictures) {
            val file = File(root, "docs/readme/$name.svg")
            if (System.getenv("KITEPLOT_RECORD_GOLDENS") == "1") file.apply { parentFile.mkdirs() }.writeText(svg)
            assertEquals(if (file.exists()) file.readText() else "", svg, "docs/readme/$name.svg is old. Run the tests with KITEPLOT_RECORD_GOLDENS=1.")
        }
    }

    @Test
    fun everyPictureThatIsShownExists() {
        fun namesIn(text: String) = Regex("""readme/([\w-]+)\.svg""").findAll(text).map { it.groupValues[1] }.toSet()
        assertEquals(pictures.keys.sorted(), namesIn(readme).sorted())
        for (page in File(root, "docs").listFiles { f -> f.extension == "md" }!!) assertEquals(emptySet(), namesIn(page.readText()) - pictures.keys, page.name)
    }

    @Test
    fun theCodeOfTheReadmeCompiles() {
        val sources = listOf("gallery/src/docs/ReadmeSamples.kt", "gallery/test@jvm/ReadmeTest.kt").map { File(root, it).readText() }
        for (name in listOf("first", "files")) {
            val section = sources.firstNotNullOf { Regex("""(?s)\[start:$name]\n(.*?)\n *// --8<-- \[end:$name]""").find(it) }.groupValues[1].trimIndent()
            assertTrue(section in readme, "README.md does not show the section $name:\n$section")
        }
        val imports = sources.flatMap { it.lines() }.filter { it.startsWith("import ") }.toSet()
        assertEquals(emptyList(), readme.lines().filter { it.startsWith("import ") && it !in imports })
    }

    @Test
    fun theReadmeWritesFiles() {
        // --8<-- [start:files]
        val svg: String = steps.toSvg(640f, 320f)
        val png: ByteArray = steps.toPng(640f, 320f)
        // --8<-- [end:files]
        assertTrue(svg.startsWith("<svg"))
        assertEquals("PNG", png.copyOfRange(1, 4).decodeToString())
    }
}
