/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.vector.KiteBlendMode
import io.github.yuroyami.kitecanvas.vector.KiteMatrix
import io.github.yuroyami.kitecanvas.vector.KitePath
import io.github.yuroyami.kitecanvas.vector.Paint
import io.github.yuroyami.kitecanvas.vector.RasterSurface
import io.github.yuroyami.kitecanvas.vector.StrokeStyle
import io.github.yuroyami.kitecanvas.vector.Cap
import io.github.yuroyami.kitecanvas.vector.Join
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.BlendMode
import io.github.yuroyami.kiteplot.scene.GradientPolyline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.LineJoin
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The output of [RasterRenderer.render]: the [pixels] with straight alpha, and the scene items that this
 * renderer could not draw, by kind.
 */
public class RasterResult(
    public val pixels: PixelBuffer,
    public val skipped: Map<String, Int>,
)

/**
 * Draws a [Scene] into pixels with no UI. The result is the same on every platform, because KiteCanvas
 * draws in plain Kotlin.
 *
 * Text runs are not drawn yet: headless text needs the shared Kite font library. They are counted in
 * [RasterResult.skipped].
 */
public object RasterRenderer {
    /**
     * Draws [scene] at [pixelScale] pixels per scene unit, over [background], or over transparent pixels when
     * [background] is null.
     */
    public fun render(scene: Scene, pixelScale: Float = 1f, background: PlotColor? = PlotColor.White): RasterResult {
        require(pixelScale > 0f && pixelScale.isFinite()) { "pixelScale must be positive, got $pixelScale" }
        val width = ceil(scene.width * pixelScale).toInt().coerceAtLeast(1)
        val height = ceil(scene.height * pixelScale).toInt().coerceAtLeast(1)
        val surface = RasterSurface(width, height)
        background?.let { surface.clear(it.argb) }
        val painter = Painter(surface)
        val base = KiteMatrix.scaling(pixelScale.toDouble(), pixelScale.toDouble())
        for (layer in scene.layers) {
            painter.group(layer.items, base.concat(matrix(layer.transform)), layer.clip, layer.opacity, layer.blend)
        }
        return RasterResult(surface.toPixelBuffer(), painter.skipped.toMap())
    }

    /**
     * The pixels of [scene], for code that works with KiteCanvas directly.
     *
     * This is the one place in KitePlot where a KiteCanvas type is public.
     */
    public fun renderToPixelBuffer(scene: Scene, pixelScale: Float = 1f, background: PlotColor? = PlotColor.White): PixelBuffer =
        render(scene, pixelScale, background).pixels

    /** [scene] as PNG file bytes. */
    public fun renderToPng(scene: Scene, pixelScale: Float = 1f, background: PlotColor? = PlotColor.White): ByteArray {
        val pixels = renderToPixelBuffer(scene, pixelScale, background)
        return ImageKodec.encodePng(KiteBitmap(pixels.width, pixels.height, pixels.ints.copyOfRange(pixels.offset, pixels.offset + pixels.width * pixels.height)))
    }

    /** The pixel scale that prints a scene [sceneWidth] units wide at [widthMillimetres] and [dpi]. */
    public fun pixelScaleForPrint(sceneWidth: Float, widthMillimetres: Float, dpi: Float): Float {
        require(sceneWidth > 0f && widthMillimetres > 0f && dpi > 0f) { "every size must be positive" }
        return widthMillimetres / 25.4f * dpi / sceneWidth
    }

    internal fun matrix(t: Transform): KiteMatrix =
        KiteMatrix(t.a.toDouble(), t.b.toDouble(), t.c.toDouble(), t.d.toDouble(), t.e.toDouble(), t.f.toDouble())
}

private class Painter(private val surface: RasterSurface) {
    val skipped = LinkedHashMap<String, Int>()
    private val markers = HashMap<String, KitePath>()

    fun group(items: List<SceneItem>, matrix: KiteMatrix, clip: SceneRect?, opacity: Float, blend: BlendMode) {
        val layered = opacity != 1f || blend != BlendMode.Normal
        if (blend == BlendMode.Plus) skip("blend Plus (drawn as Screen)")
        if (layered) surface.pushLayer(alpha = opacity.toDouble(), blendMode = blendOf(blend))
        clip?.let { surface.pushClip(rect(it), matrix) }
        for (item in items) draw(item, matrix)
        if (clip != null) surface.popClip()
        if (layered) surface.popLayer()
    }

    private fun draw(item: SceneItem, m: KiteMatrix) {
        when (item) {
            is PathItem -> {
                val path = path(item.path)
                item.fill?.let { surface.fill(path, m, Paint.Solid(it.argb)) }
                item.stroke?.let { surface.stroke(path, m, Paint.Solid(it.color.argb), style(it)) }
            }
            is PolylineBatch -> {
                val b = KitePath.Builder()
                for (line in item.starts.indices) {
                    val start = item.starts[line]
                    val n = item.lineLength(line)
                    for (i in 0 until n) {
                        val x = item.points[(start + i) * 2].toDouble()
                        val y = item.points[(start + i) * 2 + 1].toDouble()
                        if (i == 0) b.moveTo(x, y) else b.lineTo(x, y)
                    }
                }
                surface.stroke(b.build(), m, Paint.Solid(item.stroke.color.argb), style(item.stroke))
            }
            is GradientPolyline -> {
                // Each segment takes the mix of its two end colors.
                val style = StrokeStyle(item.width.toDouble(), Cap.Round, Join.Round)
                for (i in 0 until item.colors.size - 1) {
                    val seg = KitePath.Builder().apply {
                        moveTo(item.points[i * 2].toDouble(), item.points[i * 2 + 1].toDouble())
                        lineTo(item.points[i * 2 + 2].toDouble(), item.points[i * 2 + 3].toDouble())
                    }.build()
                    surface.stroke(seg, m, Paint.Solid(mix(item.colors[i], item.colors[i + 1])), style)
                }
            }
            is PointBatch -> {
                val shape = markers.getOrPut(item.shape.name) { marker(item.shape.name) }
                for (i in 0 until item.count) {
                    val s = item.sizeAt(i).toDouble()
                    val at = m.concat(KiteMatrix(s, 0.0, 0.0, s, item.points[i * 2].toDouble(), item.points[i * 2 + 1].toDouble()))
                    surface.fill(shape, at, Paint.Solid(item.fillAt(i).argb))
                    item.stroke?.let { surface.stroke(shape, at, Paint.Solid(it.color.argb), style(it, perUnit = s)) }
                }
            }
            is RectBatch -> for (i in 0 until item.count) {
                val r = SceneRect(
                    minOf(item.rects[i * 4], item.rects[i * 4 + 2]), minOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3]),
                    maxOf(item.rects[i * 4], item.rects[i * 4 + 2]), maxOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3]),
                )
                val radius = item.radii?.let { if (it.size == 1) it[0] else it[i] } ?: 0f
                val path = if (radius > 0f) roundRect(r, radius) else rect(r)
                surface.fill(path, m, Paint.Solid(item.fillAt(i).argb))
                item.stroke?.let { surface.stroke(path, m, Paint.Solid(it.color.argb), style(it)) }
            }
            is TriangleMesh -> {
                // Flat shading: each triangle takes the mix of its vertex colors.
                val idx = item.indices ?: IntArray(item.vertices.size / 2) { it }
                for (t in 0 until item.triangleCount) {
                    val a = idx[t * 3]; val b = idx[t * 3 + 1]; val c = idx[t * 3 + 2]
                    val tri = KitePath.Builder().apply {
                        moveTo(item.vertices[a * 2].toDouble(), item.vertices[a * 2 + 1].toDouble())
                        lineTo(item.vertices[b * 2].toDouble(), item.vertices[b * 2 + 1].toDouble())
                        lineTo(item.vertices[c * 2].toDouble(), item.vertices[c * 2 + 1].toDouble())
                        close()
                    }.build()
                    surface.fill(tri, m, Paint.Solid(mix3(item.colors[a], item.colors[b], item.colors[c])))
                }
            }
            is RasterImage -> {
                val buffer = PixelBuffer.ofInts(item.pixels, item.pixelWidth, item.pixelHeight, AlphaKind.Straight)
                val d = item.destination
                // Row 0 of the buffer sits at y = 1 of the unit square, so the y axis flips.
                val place = KiteMatrix(d.width.toDouble(), 0.0, 0.0, -d.height.toDouble(), d.left.toDouble(), d.bottom.toDouble())
                surface.drawPixels(buffer, m.concat(place), smooth = item.smooth)
            }
            is Group -> group(item.items, m.concat(RasterRenderer.matrix(item.transform)), item.clip, item.opacity, BlendMode.Normal)
            is TextRun -> skip("text")
            is SemanticAnchor -> Unit
        }
    }

    private fun skip(kind: String) {
        skipped[kind] = (skipped[kind] ?: 0) + 1
    }

    private fun style(s: Stroke, perUnit: Double = 1.0): StrokeStyle = StrokeStyle(
        width = s.width / perUnit,
        cap = when (s.cap) { LineCap.Butt -> Cap.Butt; LineCap.Round -> Cap.Round; LineCap.Square -> Cap.Square },
        join = when (s.join) { LineJoin.Miter -> Join.Miter; LineJoin.Round -> Join.Round; LineJoin.Bevel -> Join.Bevel },
        dashes = s.dash?.let { d -> DoubleArray(d.size) { d[it] / perUnit } },
        dashPhase = s.dashPhase / perUnit,
    )

    private fun blendOf(b: BlendMode): KiteBlendMode = when (b) {
        BlendMode.Normal -> KiteBlendMode.Normal
        BlendMode.Multiply -> KiteBlendMode.Multiply
        BlendMode.Screen, BlendMode.Plus -> KiteBlendMode.Screen
    }
}

private fun path(p: ScenePath): KitePath {
    val b = KitePath.Builder()
    p.forEach { verb, pts ->
        when (verb) {
            ScenePath.Verb.MoveTo -> b.moveTo(pts[0].toDouble(), pts[1].toDouble())
            ScenePath.Verb.LineTo -> b.lineTo(pts[0].toDouble(), pts[1].toDouble())
            ScenePath.Verb.QuadTo -> b.quadTo(pts[0].toDouble(), pts[1].toDouble(), pts[2].toDouble(), pts[3].toDouble())
            ScenePath.Verb.CubicTo -> b.curveTo(
                pts[0].toDouble(), pts[1].toDouble(), pts[2].toDouble(), pts[3].toDouble(), pts[4].toDouble(), pts[5].toDouble(),
            )
            ScenePath.Verb.Close -> b.close()
        }
    }
    return b.build()
}

private fun rect(r: SceneRect): KitePath = KitePath.Builder().apply {
    rectangle(r.left.toDouble(), r.top.toDouble(), r.width.toDouble(), r.height.toDouble())
}.build()

private fun roundRect(r: SceneRect, radius: Float): KitePath {
    val k = minOf(radius, r.width / 2, r.height / 2).toDouble()
    val l = r.left.toDouble(); val t = r.top.toDouble(); val rt = r.right.toDouble(); val bt = r.bottom.toDouble()
    return KitePath.Builder().apply {
        arc(l + k, t + k, k, 180.0, 90.0)
        arc(rt - k, t + k, k, 270.0, 90.0)
        arc(rt - k, bt - k, k, 0.0, 90.0)
        arc(l + k, bt - k, k, 90.0, 90.0)
        close()
    }.build()
}

// Marker outlines with a diameter of 1, centered on the origin. An unknown shape is a circle.
private fun marker(name: String): KitePath = KitePath.Builder().apply {
    fun poly(vararg xy: Double) {
        moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
        close()
    }
    val h = 0.5
    val w = 0.15
    when (name) {
        "square" -> poly(-0.45, -0.45, 0.45, -0.45, 0.45, 0.45, -0.45, 0.45)
        "diamond" -> poly(0.0, -h, h, 0.0, 0.0, h, -h, 0.0)
        "triangle-up" -> poly(0.0, -h, h, 0.4, -h, 0.4)
        "triangle-down" -> poly(0.0, h, h, -0.4, -h, -0.4)
        "plus" -> poly(-w, -h, w, -h, w, -w, h, -w, h, w, w, w, w, h, -w, h, -w, w, -h, w, -h, -w, -w, -w)
        "cross" -> {
            val c = 0.7071
            val pts = doubleArrayOf(-w, -h, w, -h, w, -w, h, -w, h, w, w, w, w, h, -w, h, -w, w, -h, w, -h, -w, -w, -w)
            poly(*DoubleArray(pts.size) { i -> if (i % 2 == 0) (pts[i] - pts[i + 1]) * c else (pts[i - 1] + pts[i]) * c })
        }
        "star" -> {
            val xy = DoubleArray(20)
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) h else h * 0.45
                val a = -kotlin.math.PI / 2 + i * kotlin.math.PI / 5
                xy[i * 2] = r * kotlin.math.cos(a); xy[i * 2 + 1] = r * kotlin.math.sin(a)
            }
            poly(*xy)
        }
        else -> { arc(0.0, 0.0, h, 0.0, 360.0); close() }
    }
}.build()

private fun mix(a: Int, b: Int): Int = mixN(intArrayOf(a, b))
private fun mix3(a: Int, b: Int, c: Int): Int = mixN(intArrayOf(a, b, c))

private fun mixN(colors: IntArray): Int {
    var aa = 0; var r = 0; var g = 0; var b = 0
    for (c in colors) { aa += c ushr 24; r += (c ushr 16) and 255; g += (c ushr 8) and 255; b += c and 255 }
    val n = colors.size.toFloat()
    return ((aa / n).roundToInt() shl 24) or ((r / n).roundToInt() shl 16) or ((g / n).roundToInt() shl 8) or (b / n).roundToInt()
}
