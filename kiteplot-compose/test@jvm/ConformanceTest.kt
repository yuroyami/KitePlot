/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.render.svg.SvgRenderer
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.test.ConformanceScene
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM

/** The screen, the raster backend and the SVG backend draw the same picture. */
class ConformanceTest {
    private val scale = 4
    private val out = File("build/conformance").apply { mkdirs() }

    private class Picture(val width: Int, val height: Int, val argb: IntArray)

    private fun picture(image: Image): Picture {
        val bitmap = Bitmap.makeFromImage(image)
        return Picture(bitmap.width, bitmap.height, IntArray(bitmap.width * bitmap.height) { bitmap.getColor(it % bitmap.width, it / bitmap.width) })
    }

    private fun save(name: String, image: Image): Picture {
        File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        return picture(image)
    }

    private fun raster(scene: Scene): Picture = save("raster", Image.makeFromEncoded(RasterRenderer.renderToPng(scene, scale.toFloat())))

    private fun screen(scene: Scene): Picture {
        val host = ImageComposeScene((scene.width * scale).toInt(), (scene.height * scale).toInt(), Density(scale.toFloat())) {
            val measurer = rememberTextMeasurer()
            Canvas(Modifier.fillMaxSize().background(Color.White)) { drawScene(scene, measurer) }
        }
        try {
            return save("compose", host.render())
        } finally {
            host.close()
        }
    }

    private fun svg(scene: Scene): Picture {
        val text = SvgRenderer.render(scene)
        File(out, "scene.svg").writeText(text)
        val surface = Surface.makeRasterN32Premul((scene.width * scale).toInt(), (scene.height * scale).toInt())
        surface.canvas.clear(org.jetbrains.skia.Color.WHITE)
        surface.canvas.scale(scale.toFloat(), scale.toFloat())
        // Skia knows only the older name of the href attribute.
        val older = text.replace("<svg ", "<svg xmlns:xlink=\"http://www.w3.org/1999/xlink\" ").replace(" href=\"", " xlink:href=\"")
        SVGDOM(Data.makeFromBytes(older.encodeToByteArray())).apply { setContainerSize(scene.width, scene.height) }.render(surface.canvas)
        return save("svg", surface.makeImageSnapshot())
    }

    // The share of the pixels of a cell that differ clearly, edges left out: a pixel counts only when no neighbor in
    // the other picture has its color, because two renderers smooth the same edge in their own way.
    private fun difference(a: Picture, b: Picture, cell: ConformanceScene.Cell): Double {
        fun near(p: Int, q: Int) = (0..16 step 8).all { abs((p shr it and 255) - (q shr it and 255)) <= 24 }
        var different = 0
        var all = 0
        val r = cell.area
        for (y in (r.top * scale).toInt() until (r.bottom * scale).toInt()) for (x in (r.left * scale).toInt() until (r.right * scale).toInt()) {
            all++
            val p = a.argb[y * a.width + x]
            val isFound = (-1..1).any { dy ->
                (-1..1).any { dx ->
                    val u = x + dx
                    val v = y + dy
                    u in 0 until b.width && v in 0 until b.height && near(p, b.argb[v * b.width + u])
                }
            }
            if (!isFound) different++
        }
        return different.toDouble() / all
    }

    private fun assertSame(names: String, a: Picture, b: Picture, except: Set<String> = emptySet()) {
        assertEquals(a.width to a.height, b.width to b.height)
        val wrong = ConformanceScene.cells.filter { it.name !in except }.mapNotNull { cell ->
            val d = maxOf(difference(a, b, cell), difference(b, a, cell))
            if (d > 0.004) "${cell.name}: ${(d * 1000).toInt() / 10.0}%" else null
        }
        assertEquals(emptyList(), wrong, "$names differ. The pictures are in ${out.absolutePath}")
    }

    @Test
    fun theScreenMatchesTheRasterBackend() = assertSame("the screen and the raster backend", screen(ConformanceScene.scene), raster(ConformanceScene.scene))

    @Test
    // This SVG reader has no blend modes and loads no embedded images. A browser draws all three like the raster backend.
    fun svgMatchesTheRasterBackend() =
        assertSame("SVG and the raster backend", svg(ConformanceScene.scene), raster(ConformanceScene.scene), except = setOf("multiply", "pixels", "smooth pixels"))

    @Test
    fun tilesThatTouchShowNoLineOnAnyBackend() {
        val tiles = RectBatch(floatArrayOf(2.3f, 2f, 10.4f, 18f, 10.4f, 2f, 19.7f, 18f), intArrayOf(0xFF2C29E2.toInt()), isCrisp = true)
        val scene = Scene(24f, 20f, listOf(Layer("tiles", listOf(tiles), transform = Transform.translate(0.37f, 0f))))
        for ((name, p) in listOf("raster" to raster(scene), "compose" to screen(scene))) {
            val row = (0 until p.width).map { p.argb[p.height / 2 * p.width + it] }
            assertEquals(setOf(0xFF2C29E2.toInt(), -1), row.toSet(), "$name has a blended pixel")
            assertEquals(2, row.zipWithNext().count { (a, b) -> a != b }, "$name shows one block")
        }
        // Skia's SVG reader does not know this attribute. Browsers do.
        assertTrue("shape-rendering=\"crispEdges\"" in SvgRenderer.render(scene))
    }
}
