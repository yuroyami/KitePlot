/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.render.svg.SvgRenderer
import io.github.yuroyami.kiteplot.render.svg.toSvg
import io.github.yuroyami.kiteplot.three.toScene
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Keeps the code view, the pictures and the docs page of the gallery in step with src/entries. KITEPLOT_RECORD_GOLDENS=1 writes them. */
@OptIn(ExperimentalKitePlotApi::class)
class GalleryTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "gallery/src/entries").exists() }

    /** The code of each entry function by its name. An entry starts at `fun name()` and ends before the next top level line. */
    private val code: Map<String, String> = File(root, "gallery/src/entries").listFiles()!!.sorted().flatMap { file ->
        Regex("""^fun (\w+)\(\): (?:PlotSpec|FigureSpec|Plot3DSpec).*?(?=\n\n(?=\S)|\Z)""", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
            .findAll(file.readText()).map { it.groupValues[1] to it.value.trimEnd() }
    }.toMap()

    private fun check(path: String, text: String) {
        val file = File(root, path)
        if (System.getenv("KITEPLOT_RECORD_GOLDENS") == "1") file.apply { parentFile.mkdirs() }.writeText(text)
        assertEquals(if (file.exists()) file.readText() else "", text, "$path is old. Run the tests with KITEPLOT_RECORD_GOLDENS=1.")
    }

    @Test
    fun everyFunctionIsAnEntry() {
        assertEquals(code.keys.sorted(), entries.map { it.id }.sorted())
    }

    @Test
    fun theCodeViewShowsTheCodeThatDraws() {
        val lines = entries.joinToString("") { entry ->
            val text = code.getValue(entry.id).replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "\\n")
            "    \"${entry.id}\" to \"$text\",\n"
        }
        check(
            "gallery/src/Sources.kt",
            "/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */\n\npackage io.github.yuroyami.kiteplot.gallery\n\n" +
                "/** The code of each entry by its id. GalleryTest writes this file. */\nval sources: Map<String, String> = mapOf(\n$lines)\n",
        )
    }

    @Test
    fun thePicturesShowWhatTheLibraryDraws() {
        for (entry in entries) {
            val svg = entry.plot?.invoke()?.toSvg(640f, 400f) ?: entry.figure?.invoke()?.toSvg(640f, 400f)
                ?: SvgRenderer.render(entry.plot3D!!().toScene(640f, 400f))
            check("docs/gallery/${entry.id}.svg", svg)
        }
    }

    /** The app animates from one entry to the next, so every pair must have frames in between. */
    @Test
    fun everyEntryCanTurnIntoEveryOther() {
        val plots = entries.mapNotNull { entry -> entry.plot?.let { entry.id to it() } }
        val pipeline = PlotPipeline()
        val faults = plots.flatMap { (a, from) ->
            plots.mapNotNull { (b, to) -> runCatching { pipeline.tween(from, to, 0.5, 640f, 400f) }.exceptionOrNull()?.let { "$a to $b: $it" } }
        }
        assertEquals(emptyList(), faults)
    }

    /** The page docs/gallery.md has a small picture of each chart, and one page for each group has the code. */
    @Test
    fun theDocsPagesShowEveryEntry() {
        val overview = StringBuilder("# Gallery\n\nEach picture leads to the code that draws it.\n")
        val groups = entries.groupBy { it.group }
        for ((group, members) in groups) {
            overview.append("\n## $group\n\n<div class=\"kiteplot-gallery\" markdown>\n\n")
            val page = StringBuilder("# $group\n\nThe classes and lists that several charts share are in\n")
                .append("[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).\n")
            for (entry in members) {
                overview.append("[![](gallery/${entry.id}.svg){ loading=lazy }${entry.name}](gallery/${slug(group)}.md#${slug(entry.name)})\n")
                page.append("\n## ${entry.name}\n\n![${entry.name}](${entry.id}.svg)\n\n```kotlin\n${code.getValue(entry.id)}\n```\n")
            }
            overview.append("\n</div>\n")
            check("docs/gallery/${slug(group)}.md", page.toString())
        }
        overview.append("\n## The gallery app\n\nThe same charts are in an app that also shows the zoom, the tooltips and the animations. Clone the repository, then run:\n\n")
            .append("```sh\n./kotlin run -m gallery-desktop\n```\n\n`gallery-web`, `gallery-android` and `gallery-ios` are the same app on the other platforms.\n")
        check("docs/gallery.md", overview.toString())
        val pages = File(root, "docs/gallery").listFiles { f -> f.extension == "md" }!!.map { it.nameWithoutExtension }
        assertEquals(groups.keys.map(::slug).sorted(), pages.sorted())
    }

    /** The anchor that MkDocs makes from [heading]. */
    private fun slug(heading: String) = heading.lowercase().replace(' ', '-')
}
