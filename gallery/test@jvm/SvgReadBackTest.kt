/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.vector.Cap
import io.github.yuroyami.kitecanvas.vector.FillRule
import io.github.yuroyami.kitecanvas.vector.GradientColors
import io.github.yuroyami.kitecanvas.vector.GradientStop
import io.github.yuroyami.kitecanvas.vector.Join
import io.github.yuroyami.kitecanvas.vector.KiteColor
import io.github.yuroyami.kitecanvas.vector.Paint
import io.github.yuroyami.kitecanvas.vector.RasterSurface
import io.github.yuroyami.kitecanvas.vector.StrokeStyle
import io.github.yuroyami.kitepdf.core.KiteRectangle
import io.github.yuroyami.kitepdf.core.font.FontSpec
import io.github.yuroyami.kitepdf.core.font.TextGlyph
import io.github.yuroyami.kitepdf.core.render.KiteBlendMode
import io.github.yuroyami.kitepdf.core.render.KiteCanvas
import io.github.yuroyami.kitepdf.core.render.KiteImageData
import io.github.yuroyami.kitepdf.core.render.KiteMatrix
import io.github.yuroyami.kitepdf.core.render.KitePath
import io.github.yuroyami.kitepdf.core.render.KiteShading
import io.github.yuroyami.kitepdf.core.render.RgbColor
import io.github.yuroyami.kitepdf.core.render.sampleStops
import io.github.yuroyami.kitepdf.core.render.toRgbaBytes
import io.github.yuroyami.kitepdf.svg.SvgDocument
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.render.raster.rasterized
import io.github.yuroyami.kiteplot.render.svg.SvgRenderer
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.three.toScene
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import io.github.yuroyami.kitecanvas.vector.KiteBlendMode as SurfaceBlend
import io.github.yuroyami.kitecanvas.vector.KiteMatrix as SurfaceMatrix
import io.github.yuroyami.kitecanvas.vector.KitePath as SurfacePath

/** Reads each SVG of the gallery with KitePDF, which has its own SVG reader, and compares it with the raster output. Neither side draws text here. */
@OptIn(ExperimentalKitePlotApi::class)
class SvgReadBackTest {
    @Test
    fun everySvgOfTheGalleryShowsWhatTheRasterOutputShows() {
        val far = entries.mapNotNull { entry ->
            val scene = entry.plot?.invoke()?.toScene(640f, 400f) ?: entry.figure?.invoke()?.toScene(640f, 400f) ?: entry.plot3D!!().toScene(640f, 400f)
            val d = difference(scene)
            if (d > 0.001) "${entry.id}: $d" else null
        }
        assertTrue(far.isEmpty(), far.joinToString("\n"))
    }

    /** The marks as an image look the same in the SVG too, and the scene keeps its text. */
    @Test
    fun aRasterizedLayerInAnSvgShowsWhatThePointsShow() {
        var seed = 7L
        fun next(): Double { seed = (seed * 1103515245 + 12345) % 2147483648; return seed / 2147483648.0 }
        val scene = plot { title = "Many points"; point(List(60_000) { next() to next() * next() }, x = { it.first }, y = { it.second }) { size(3f); alpha(0.4f) } }.toScene(640f, 400f)
        val light = scene.rasterized(dpi = 192f)
        val full = SvgRenderer.render(scene)
        val small = SvgRenderer.render(light)
        assertTrue(small.length < full.length / 2, "${small.length} of ${full.length}")
        assertEquals(1, Regex("<image ").findAll(small).count())
        assertEquals(Regex("<text .*").findAll(full).map { it.value }.toList(), Regex("<text .*").findAll(small).map { it.value }.toList())
        assertEquals(0.0, difference(light))
    }

    /** The share of pixels where one channel differs by more than 24 of 255. */
    private fun difference(scene: Scene): Double {
        val raster = RasterRenderer.renderToPixelBuffer(smooth(scene))
        val surface = RasterSurface(raster.width, raster.height).apply { clear(KiteColor.argb(-1)) }
        SvgDocument.open(SvgRenderer.render(scene).encodeToByteArray()).pages.single().let { it.renderTo(SurfaceCanvas(surface), it.displayToDeviceBase()) }
        val svg = surface.toPixelBuffer()
        var far = 0
        for (y in 0 until raster.height) for (x in 0 until raster.width) {
            val a = raster.argbAt(x, y)
            val b = svg.argbAt(x, y)
            if ((0..24 step 8).any { abs((a ushr it and 255) - (b ushr it and 255)) > 24 }) far++
        }
        return far.toDouble() / (raster.width * raster.height)
    }

    /** KitePDF does not read `shape-rendering="crispEdges"`, so the raster output does not move tiles to whole pixels here either. */
    private fun smooth(scene: Scene): Scene {
        fun smooth(item: SceneItem): SceneItem = when (item) {
            is RectBatch -> RectBatch(item.rects, item.fills, item.radii, item.stroke, isCrisp = false, count = item.count)
            is Group -> Group(item.items.map(::smooth), item.transform, item.clip, item.opacity)
            else -> item
        }
        return Scene(scene.width, scene.height, scene.layers.map { Layer(it.id, it.items.map(::smooth), it.clip, it.transform, it.opacity, it.blend) })
    }
}

/** Draws what KitePDF reads on the surface that the raster output of KitePlot draws on. */
private class SurfaceCanvas(private val surface: RasterSurface) : KiteCanvas {
    override fun beginPage(widthPt: Double, heightPt: Double, deviceCtm: KiteMatrix) {}
    override fun endPage() {}

    override fun fillPath(path: KitePath, ctm: KiteMatrix, color: RgbColor, evenOdd: Boolean, alpha: Double, blendMode: KiteBlendMode) =
        surface.fill(path(path), Paint.Solid(argb(color, alpha)), matrix(ctm), rule(evenOdd), blendMode = blend(blendMode))

    override fun strokePath(
        path: KitePath, ctm: KiteMatrix, color: RgbColor, lineWidth: Double, alpha: Double, blendMode: KiteBlendMode,
        dashArray: List<Double>?, dashPhase: Double, lineCap: Int, lineJoin: Int, miterLimit: Double,
    ) = surface.stroke(
        path(path), Paint.Solid(argb(color, alpha)),
        StrokeStyle(lineWidth, Cap.entries.first { it.name == listOf("Butt", "Round", "Square")[lineCap] }, Join.entries.first { it.name == listOf("Miter", "Round", "Bevel")[lineJoin] }, miterLimit, dashArray?.toDoubleArray(), dashPhase),
        matrix(ctm), blendMode = blend(blendMode),
    )

    override fun fillShading(shading: KiteShading, ctm: KiteMatrix, clipPath: KitePath?, alpha: Double, blendMode: KiteBlendMode) {
        val c = (shading as KiteShading.Axial).coords
        val stops = shading.sampleStops(64)!!
        val paint = Paint.LinearGradient(c[0], c[1], c[2], c[3], GradientColors.Stops(stops.colors.indices.map { GradientStop(stops.offsets[it].toDouble(), argb(stops.colors[it], alpha)) }))
        surface.fill(path(clipPath!!), paint, matrix(ctm), blendMode = blend(blendMode))
    }

    override fun drawGlyphs(
        glyphs: List<TextGlyph>, fontSize: Double, unitsPerEm: Int, hasOutlines: Boolean, fontSpec: FontSpec,
        textToDevice: KiteMatrix, color: RgbColor, alpha: Double, blendMode: KiteBlendMode,
    ) = Unit

    override fun drawImage(image: KiteImageData, ctm: KiteMatrix, alpha: Double) {
        val rgba = image.toRgbaBytes()!!
        fun at(i: Int) = rgba[i].toInt() and 255
        val pixels = IntArray(image.width * image.height) { (at(it * 4 + 3) shl 24) or (at(it * 4) shl 16) or (at(it * 4 + 1) shl 8) or at(it * 4 + 2) }
        // A PDF image fills the unit square, with its first row at the top, where y is 1.
        val unit = SurfaceMatrix(1.0 / image.width, 0.0, 0.0, -1.0 / image.height, 0.0, 1.0)
        surface.drawPixels(PixelBuffer.ofInts(pixels, image.width, image.height, AlphaKind.Straight), matrix(ctm).concat(unit), alpha, smooth = image.interpolate)
    }

    override fun pushClip(path: KitePath, ctm: KiteMatrix, evenOdd: Boolean) = surface.pushClip(path(path), matrix(ctm), rule(evenOdd))
    override fun popClip() = surface.popClip()
    override fun beginTransparencyGroup(bbox: KiteRectangle, ctm: KiteMatrix, isolated: Boolean, knockout: Boolean, alpha: Double, blendMode: KiteBlendMode) =
        surface.pushLayer(alpha, blend(blendMode))
    override fun endTransparencyGroup() = surface.popLayer()

    private fun argb(c: RgbColor, alpha: Double): KiteColor {
        fun byte(v: Double) = (v * 255).roundToInt().coerceIn(0, 255)
        return KiteColor.argb((byte(alpha) shl 24) or (byte(c.r) shl 16) or (byte(c.g) shl 8) or byte(c.b))
    }

    private fun blend(mode: KiteBlendMode) = SurfaceBlend.entries.first { it.name == mode.name }
    private fun rule(evenOdd: Boolean) = if (evenOdd) FillRule.EvenOdd else FillRule.NonZero

    private fun matrix(m: KiteMatrix) = SurfaceMatrix(m.a, m.b, m.c, m.d, m.e, m.f)

    private fun path(p: KitePath) = SurfacePath.Builder().apply {
        for (s in p.segments) when (s) {
            is KitePath.Segment.MoveTo -> moveTo(s.x, s.y)
            is KitePath.Segment.LineTo -> lineTo(s.x, s.y)
            is KitePath.Segment.QuadTo -> quadTo(s.x1, s.y1, s.x2, s.y2)
            is KitePath.Segment.CurveTo -> curveTo(s.x1, s.y1, s.x2, s.y2, s.x3, s.y3)
            KitePath.Segment.Close -> close()
        }
    }.build()
}
