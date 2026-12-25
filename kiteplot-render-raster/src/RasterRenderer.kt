/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.JpegEncodeOptions
import io.github.yuroyami.imagekodec.JpegSubsampling
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.imagekodec.WebpEncodeOptions
import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.vector.Cap
import io.github.yuroyami.kitecanvas.vector.GradientColors
import io.github.yuroyami.kitecanvas.vector.GradientStop
import io.github.yuroyami.kitecanvas.vector.Join
import io.github.yuroyami.kitecanvas.vector.KiteBlendMode
import io.github.yuroyami.kitecanvas.vector.KiteColor
import io.github.yuroyami.kitecanvas.vector.KiteMatrix
import io.github.yuroyami.kitecanvas.vector.KitePath
import io.github.yuroyami.kitecanvas.vector.Paint
import io.github.yuroyami.kitecanvas.vector.RasterSurface
import io.github.yuroyami.kitecanvas.vector.StrokeStyle
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.FigureView
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.pipeline.FigurePipeline
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.BlendMode
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Fill
import io.github.yuroyami.kiteplot.scene.GradientPolyline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.LineJoin
import io.github.yuroyami.kiteplot.scene.MarkerShape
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
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.math.ceil
import kotlin.math.round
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
 * Text runs need a font, so they are not drawn. They are counted in [RasterResult.skipped]. `PlotFonts` in the
 * module `kiteplot-text` turns them into shapes first.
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
        background?.let { surface.clear(KiteColor.argb(it.argb)) }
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
    public fun renderToPng(scene: Scene, pixelScale: Float = 1f, background: PlotColor? = PlotColor.White): ByteArray =
        ImageKodec.encodePng(bitmap(scene, pixelScale, background))

    /** [scene] as WebP file bytes. The file is lossless, or smaller and lossy with a [quality] from 0 to 100. */
    public fun renderToWebp(scene: Scene, quality: Int? = null, pixelScale: Float = 1f, background: PlotColor? = PlotColor.White): ByteArray =
        ImageKodec.encodeWebp(bitmap(scene, pixelScale, background), WebpEncodeOptions(lossless = quality == null, quality = quality ?: 75))

    /**
     * [scene] as JPEG file bytes, with a [quality] from 0 to 100. A JPEG is lossy and leaves faint marks around thin lines, so
     * use PNG or WebP where you can. It has no transparent pixels, so [background] must be opaque.
     */
    public fun renderToJpeg(scene: Scene, quality: Int = 90, pixelScale: Float = 1f, background: PlotColor = PlotColor.White): ByteArray {
        require(background.alpha == 255) { "a JPEG has no transparent pixels, so its background must be opaque, got $background" }
        // Colors at half the size would blur thin colored lines.
        return ImageKodec.encodeJpeg(bitmap(scene, pixelScale, background), JpegEncodeOptions(quality, JpegSubsampling.S444, optimizeHuffman = true))
    }

    private fun bitmap(scene: Scene, pixelScale: Float, background: PlotColor?): KiteBitmap {
        val p = renderToPixelBuffer(scene, pixelScale, background)
        return KiteBitmap(p.width, p.height, p.ints.copyOfRange(p.offset, p.offset + p.width * p.height))
    }

    /** The pixel scale that prints a scene [sceneWidth] units wide at [widthMillimetres] and [dpi]. */
    public fun pixelScaleForPrint(sceneWidth: Float, widthMillimetres: Float, dpi: Float): Float {
        require(sceneWidth > 0f && widthMillimetres > 0f && dpi > 0f) { "every size must be positive" }
        return widthMillimetres / 25.4f * dpi / sceneWidth
    }

    internal fun matrix(t: Transform): KiteMatrix =
        KiteMatrix(t.a.toDouble(), t.b.toDouble(), t.c.toDouble(), t.d.toDouble(), t.e.toDouble(), t.f.toDouble())
}

internal class Painter(private val surface: RasterSurface) {
    val skipped = LinkedHashMap<String, Int>()
    private val markers = HashMap<String, KitePath>()

    /** The number of clips and layers around the item. */
    private var depth = 0

    fun group(items: List<SceneItem>, matrix: KiteMatrix, clip: Clip?, opacity: Float, blend: BlendMode) {
        val layered = opacity != 1f || blend != BlendMode.Normal
        if (blend == BlendMode.Plus) skip("blend Plus (drawn as Screen)")
        if (layered) surface.pushLayer(alpha = opacity.toDouble(), blendMode = blendOf(blend))
        if (clip != null || layered) depth++
        when (clip) {
            null -> Unit
            is Clip.Rect -> surface.pushClip(rect(clip.rect), matrix)
            is Clip.Shape -> surface.pushClip(path(clip.path), matrix)
        }
        for (item in items) draw(item, matrix)
        if (clip != null || layered) depth--
        if (clip != null) surface.popClip()
        if (layered) surface.popLayer()
    }

    private fun draw(item: SceneItem, m: KiteMatrix) {
        when (item) {
            is PathItem -> {
                val path = path(item.path)
                item.fill?.let { surface.fill(path, paint(it), m) }
                item.stroke?.let { surface.stroke(path, solid(it.color.argb), style(it), m) }
            }
            is PolylineBatch -> {
                val b = KitePath.Builder()
                for (line in 0 until item.lineCount) {
                    val start = item.starts[line]
                    val n = item.lineLength(line)
                    for (i in 0 until n) {
                        val x = item.points[(start + i) * 2].toDouble()
                        val y = item.points[(start + i) * 2 + 1].toDouble()
                        if (i == 0) b.moveTo(x, y) else b.lineTo(x, y)
                    }
                }
                surface.stroke(b.build(), solid(item.stroke.color.argb), style(item.stroke), m)
            }
            is GradientPolyline -> {
                // Each segment takes the mix of its two end colors.
                val style = StrokeStyle(item.width.toDouble(), Cap.Round, Join.Round)
                for (i in 0 until item.colors.size - 1) {
                    val seg = KitePath.Builder().apply {
                        moveTo(item.points[i * 2].toDouble(), item.points[i * 2 + 1].toDouble())
                        lineTo(item.points[i * 2 + 2].toDouble(), item.points[i * 2 + 3].toDouble())
                    }.build()
                    surface.stroke(seg, solid(mix(item.colors[i], item.colors[i + 1])), style, m)
                }
            }
            is PointBatch -> {
                val shape = markers.getOrPut(item.shape.name) { marker(item.shape.name) }
                for (i in 0 until item.count) {
                    val s = item.sizeAt(i).toDouble()
                    val at = m.concat(KiteMatrix(s, 0.0, 0.0, s, item.points[i * 2].toDouble(), item.points[i * 2 + 1].toDouble()))
                    surface.fill(shape, solid(item.fillAt(i).argb), at)
                    item.stroke?.let { surface.stroke(shape, solid(it.color.argb), style(it, perUnit = s), at) }
                }
            }
            is RectBatch -> for (i in 0 until item.count) {
                val r = SceneRect(
                    minOf(item.rects[i * 4], item.rects[i * 4 + 2]), minOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3]),
                    maxOf(item.rects[i * 4], item.rects[i * 4 + 2]), maxOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3]),
                )
                if (hidesAll(item, i, r, m)) {
                    surface.clear(KiteColor.argb(item.fillAt(i).argb))
                    continue
                }
                val radius = item.radii?.let { if (it.size == 1) it[0] else it[i] } ?: 0f
                val path = if (radius > 0f) roundRect(r, radius) else rect(r)
                // A turned rectangle has no edge along the pixels.
                if (item.isCrisp && radius == 0f && m.b == 0.0 && m.c == 0.0) surface.fill(snapped(r, m), solid(item.fillAt(i).argb))
                else surface.fill(path, solid(item.fillAt(i).argb), m)
                item.stroke?.let { surface.stroke(path, solid(it.color.argb), style(it), m) }
            }
            is TriangleMesh -> {
                // Flat shading. A run of same-color triangles fills as one path, so shared edges leave no seam.
                item.forEachFlatRun { color, pts ->
                    val run = KitePath.Builder().apply {
                        for (k in pts.indices step 6) {
                            moveTo(pts[k].toDouble(), pts[k + 1].toDouble())
                            lineTo(pts[k + 2].toDouble(), pts[k + 3].toDouble())
                            lineTo(pts[k + 4].toDouble(), pts[k + 5].toDouble())
                            close()
                        }
                    }.build()
                    surface.fill(run, solid(color), m)
                }
            }
            is RasterImage -> {
                val buffer = PixelBuffer.ofInts(item.pixels, item.pixelWidth, item.pixelHeight, AlphaKind.Straight)
                val d = item.destination
                val place = KiteMatrix(
                    d.width.toDouble() / item.pixelWidth, 0.0, 0.0, d.height.toDouble() / item.pixelHeight, d.left.toDouble(), d.top.toDouble(),
                )
                surface.drawPixels(buffer, m.concat(place), smooth = item.smooth)
            }
            is Group -> group(item.items, m.concat(RasterRenderer.matrix(item.transform)), item.clip, item.opacity, BlendMode.Normal)
            is TextRun -> skip("text")
            is SemanticAnchor -> Unit
        }
    }

    /** Whether [r] paints over every pixel, as the background of a theme does. Then a clear gives the same pixels much faster. */
    private fun hidesAll(item: RectBatch, i: Int, r: SceneRect, m: KiteMatrix): Boolean =
        depth == 0 && item.radii == null && item.stroke == null && item.fillAt(i).alpha == 255 && m.b == 0.0 && m.c == 0.0 && m.a > 0 && m.d > 0 &&
            m.a * r.left + m.e <= 0 && m.d * r.top + m.f <= 0 && m.a * r.right + m.e >= surface.width && m.d * r.bottom + m.f >= surface.height

    private fun solid(argb: Int): Paint = Paint.Solid(KiteColor.argb(argb))

    private fun paint(fill: Fill): Paint = when (fill) {
        is Fill.Solid -> solid(fill.color.argb)
        is Fill.LinearGradient -> Paint.LinearGradient(
            fill.x0.toDouble(), fill.y0.toDouble(), fill.x1.toDouble(), fill.y1.toDouble(),
            GradientColors.Stops(fill.colors.indices.map { GradientStop(fill.offsets[it].toDouble(), KiteColor.argb(fill.colors[it])) }),
        )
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
        miterLimit = MITER_LIMIT,
    )

    private fun blendOf(b: BlendMode): KiteBlendMode = when (b) {
        BlendMode.Normal -> KiteBlendMode.Normal
        BlendMode.Multiply -> KiteBlendMode.Multiply
        BlendMode.Screen, BlendMode.Plus -> KiteBlendMode.Screen
    }
}

/** The miter limit of SVG and Compose. */
private const val MITER_LIMIT = 4.0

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

/** The rectangle [r] in pixels, with every edge at the nearest whole one. */
private fun snapped(r: SceneRect, m: KiteMatrix): KitePath {
    val x = round(m.a * r.left + m.e)
    val y = round(m.d * r.top + m.f)
    return KitePath.Builder().apply { rectangle(x, y, round(m.a * r.right + m.e) - x, round(m.d * r.bottom + m.f) - y) }.build()
}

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

// Marker outlines with a diameter of 1, centered on the origin, from the shared marker polygons.
private fun marker(name: String): KitePath = KitePath.Builder().apply {
    val xy = MarkerShape(name).polygon()
    if (xy == null) {
        arc(0.0, 0.0, 0.5, 0.0, 360.0)
    } else {
        moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
    }
    close()
}.build()

private fun mix(a: Int, b: Int): Int = mixN(intArrayOf(a, b))

private fun mixN(colors: IntArray): Int {
    var aa = 0; var r = 0; var g = 0; var b = 0
    for (c in colors) { aa += c ushr 24; r += (c ushr 16) and 255; g += (c ushr 8) and 255; b += c and 255 }
    val n = colors.size.toFloat()
    return ((aa / n).roundToInt() shl 24) or ((r / n).roundToInt() shl 16) or ((g / n).roundToInt() shl 8) or (b / n).roundToInt()
}

/**
 * This spec as a PNG file at [width] by [height] scene units, with [pixelScale] pixels for each unit. The theme paints the
 * background, so a theme with a transparent one gives a file with transparent pixels. A [view] shows a zoom, a selection, hidden series and drawings.
 */
public fun PlotSpec.toPng(
    width: Float,
    height: Float,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
    view: PlotView = PlotView.Initial,
): ByteArray = RasterRenderer.renderToPng(PlotPipeline(shaper).frame(this, width, height, dark, pixelScale, view = view).scene, pixelScale, background = null)

/**
 * This figure as a PNG file at [width] by [height] scene units, with [pixelScale] pixels for each unit. The theme paints the
 * background, so a theme with a transparent one gives a file with transparent pixels.
 */
public fun FigureSpec.toPng(
    width: Float,
    height: Float,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
    view: FigureView = FigureView.Initial,
): ByteArray = RasterRenderer.renderToPng(FigurePipeline(shaper).frame(this, width, height, dark, pixelScale, view = view).scene, pixelScale, background = null)

/** This spec as a WebP file. It is lossless, or smaller and lossy with a [quality] from 0 to 100. The other values are the ones of [toPng]. */
public fun PlotSpec.toWebp(
    width: Float,
    height: Float,
    quality: Int? = null,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
    view: PlotView = PlotView.Initial,
): ByteArray = RasterRenderer.renderToWebp(PlotPipeline(shaper).frame(this, width, height, dark, pixelScale, view = view).scene, quality, pixelScale, background = null)

/** This spec as a JPEG file with a [quality] from 0 to 100. A transparent theme background turns white. The other values are the ones of [toPng]. */
public fun PlotSpec.toJpeg(
    width: Float,
    height: Float,
    quality: Int = 90,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
    view: PlotView = PlotView.Initial,
): ByteArray = RasterRenderer.renderToJpeg(PlotPipeline(shaper).frame(this, width, height, dark, pixelScale, view = view).scene, quality, pixelScale)

/** This figure as a WebP file. It is lossless, or smaller and lossy with a [quality] from 0 to 100. The other values are the ones of [toPng]. */
public fun FigureSpec.toWebp(
    width: Float,
    height: Float,
    quality: Int? = null,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
    view: FigureView = FigureView.Initial,
): ByteArray = RasterRenderer.renderToWebp(FigurePipeline(shaper).frame(this, width, height, dark, pixelScale, view = view).scene, quality, pixelScale, background = null)

/** This figure as a JPEG file with a [quality] from 0 to 100. A transparent theme background turns white. The other values are the ones of [toPng]. */
public fun FigureSpec.toJpeg(
    width: Float,
    height: Float,
    quality: Int = 90,
    dark: Boolean = false,
    shaper: TextShaper = TextShaper.Monospace,
    pixelScale: Float = 1f,
    view: FigureView = FigureView.Initial,
): ByteArray = RasterRenderer.renderToJpeg(FigurePipeline(shaper).frame(this, width, height, dark, pixelScale, view = view).scene, quality, pixelScale)
