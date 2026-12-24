/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.svg

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteBitmap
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
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.io.encoding.Base64
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Options for [SvgRenderer].
 *
 * @param title the `<title>` of the SVG, which a screen reader reads first.
 * @param description the `<desc>` of the SVG, for example the summary of [io.github.yuroyami.kiteplot.pipeline.PlotFrame.summary].
 * @param background a color under the whole plot, or null for none.
 * @param decimals the number of decimals of coordinates.
 * @param markLabels writes each point and bar as a labelled element, so a screen reader can read every value.
 *   It makes the file larger, about 100 bytes per mark, up to the anchor limit of the scene.
 * @param idPrefix the start of every id in the SVG. Ids are shared by a whole web page, so two plots in one page need
 *   different ones. By default it comes from the content of the plot, so two different plots never share an id.
 */
public class SvgOptions(
    public val title: String? = null,
    public val description: String? = null,
    public val background: PlotColor? = null,
    public val decimals: Int = 2,
    public val markLabels: Boolean = false,
    public val idPrefix: String? = null,
) {
    init {
        require(idPrefix == null || Regex("[A-Za-z_][A-Za-z0-9_-]*").matches(idPrefix)) {
            "idPrefix must start with a letter and hold only letters, digits, '-' and '_', got '$idPrefix'"
        }
        require(decimals in 0..6) { "decimals must be from 0 to 6, got $decimals" }
    }
}

/** Writes a scene as an SVG document. */
public object SvgRenderer {
    /** [scene] as SVG text. */
    public fun render(scene: Scene, options: SvgOptions = SvgOptions()): String = SvgWriter(scene, options).write()
}

/**
 * This spec as SVG text at [width] by [height] scene units, with the plot title as `<title>` and the screen
 * reader summary as `<desc>`. A [view] shows a zoom, a selection, hidden series and drawings.
 */
public fun PlotSpec.toSvg(width: Float, height: Float, dark: Boolean = false, shaper: TextShaper = TextShaper.Monospace, view: PlotView = PlotView.Initial): String {
    val frame = PlotPipeline(shaper).frame(this, width, height, dark, view = view)
    return SvgRenderer.render(frame.scene, SvgOptions(title = title?.toString(), description = frame.summary))
}

/**
 * This figure as SVG text at [width] by [height] scene units, with the figure title as `<title>` and the
 * summary of its panels as `<desc>`.
 */
public fun FigureSpec.toSvg(width: Float, height: Float, dark: Boolean = false, shaper: TextShaper = TextShaper.Monospace, view: FigureView = FigureView.Initial): String {
    val frame = FigurePipeline(shaper).frame(this, width, height, dark, view = view)
    return SvgRenderer.render(frame.scene, SvgOptions(title = title?.toString(), description = frame.summary))
}

/** Stands for the prefix of an id until the SVG is complete. [escape] never lets it through from a text. */
private const val ID = '\u0001'

private class SvgWriter(private val scene: Scene, private val options: SvgOptions) {
    private val out = StringBuilder()
    private val defs = StringBuilder()
    private val symbols = LinkedHashSet<String>()
    private val gradients = LinkedHashMap<Fill.LinearGradient, String>()
    private var clipCount = 0
    private val scale = pow10(options.decimals)

    fun write(): String {
        val body = StringBuilder()
        swap(body) {
            options.background?.let { rect(0f, 0f, scene.width, scene.height, it, 0f) }
            for (layer in scene.layers) {
                val attrs = StringBuilder(" id=\"").append(ID).append(escape(layer.id)).append('"')
                group(attrs, layer.clip, layer.transform, layer.opacity, layer.blend) { layer.items.forEach(::item) }
            }
        }
        out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(num(scene.width)).append("\" height=\"")
            .append(num(scene.height)).append("\" viewBox=\"0 0 ").append(num(scene.width)).append(' ').append(num(scene.height))
            .append("\" role=\"img\"")
        val labelled = listOfNotNull(options.title?.let { ID + "title" }, options.description?.let { ID + "desc" })
        if (labelled.isNotEmpty()) out.append(" aria-labelledby=\"").append(labelled.joinToString(" ")).append('"')
        out.append(">\n")
        options.title?.let { out.append("<title id=\"${ID}title\">").append(escape(it)).append("</title>\n") }
        options.description?.let { out.append("<desc id=\"${ID}desc\">").append(escape(it)).append("</desc>\n") }
        if (defs.isNotEmpty()) out.append("<defs>\n").append(defs).append("</defs>\n")
        out.append(body)
        out.append("</svg>\n")
        val text = out.toString()
        return text.replace(ID.toString(), (options.idPrefix ?: ("kp" + hash(text))) + "-")
    }

    // FNV-1a over the whole SVG, so the ids of two different plots differ and the same plot always gives the same text.
    private fun hash(text: String): String {
        var h = 0x811C9DC5u
        for (c in text) h = (h xor c.code.toUInt()) * 0x01000193u
        return h.toString(36)
    }

    // Writes into [target] for the time of [block].
    private var sink: StringBuilder = out
    private inline fun swap(target: StringBuilder, block: () -> Unit) {
        val before = sink
        sink = target
        block()
        sink = before
    }

    private inline fun group(attrs: StringBuilder, clip: Clip?, transform: Transform, opacity: Float, blend: BlendMode, block: () -> Unit) {
        if (clip != null) {
            val id = "${ID}clip-${clipCount++}"
            defs.append("<clipPath id=\"").append(id).append("\">")
            when (clip) {
                is Clip.Rect -> defs.append("<rect x=\"").append(num(clip.rect.left)).append("\" y=\"").append(num(clip.rect.top))
                    .append("\" width=\"").append(num(clip.rect.width)).append("\" height=\"").append(num(clip.rect.height)).append("\"/>")
                is Clip.Shape -> defs.append("<path d=\"").append(pathData(clip.path)).append("\"/>")
            }
            defs.append("</clipPath>\n")
            attrs.append(" clip-path=\"url(#").append(id).append(")\"")
        }
        if (transform != Transform.Identity) {
            attrs.append(" transform=\"matrix(").append(listOf(transform.a, transform.b, transform.c, transform.d, transform.e, transform.f).joinToString(" ") { num(it) }).append(")\"")
        }
        if (opacity < 1f) attrs.append(" opacity=\"").append(num(opacity)).append('"')
        when (blend) {
            BlendMode.Normal -> Unit
            BlendMode.Multiply -> attrs.append(" style=\"mix-blend-mode:multiply\"")
            BlendMode.Screen -> attrs.append(" style=\"mix-blend-mode:screen\"")
            BlendMode.Plus -> attrs.append(" style=\"mix-blend-mode:plus-lighter\"")
        }
        sink.append("<g").append(attrs).append(">\n")
        block()
        sink.append("</g>\n")
    }

    private fun item(item: SceneItem) {
        when (item) {
            is PathItem -> {
                sink.append("<path d=\"").append(pathData(item.path)).append('"')
                when (val f = item.fill) {
                    null -> fill(null)
                    is Fill.Solid -> fill(f.color)
                    is Fill.LinearGradient -> sink.append(" fill=\"url(#").append(gradientId(f)).append(")\"")
                }
                item.stroke?.let { stroke(it) }
                sink.append("/>\n")
            }
            is PolylineBatch -> polylines(item)
            is GradientPolyline -> gradient(item)
            is PointBatch -> points(item)
            is RectBatch -> rects(item)
            is TriangleMesh -> mesh(item)
            is RasterImage -> image(item)
            is TextRun -> text(item)
            is Group -> group(StringBuilder(), item.clip, item.transform, item.opacity, BlendMode.Normal) { item.items.forEach(::item) }
            // The SVG carries its summary in <desc>. With markLabels, each mark also gets a labelled rectangle.
            is SemanticAnchor -> if (options.markLabels && item.isMark) {
                val b = item.bounds
                sink.append("<rect x=\"").append(num(b.left)).append("\" y=\"").append(num(b.top)).append("\" width=\"").append(num(b.width))
                    .append("\" height=\"").append(num(b.height)).append("\" fill=\"none\" role=\"img\" aria-label=\"").append(escape(item.label))
                    .append("\"><title>").append(escape(item.label)).append("</title></rect>\n")
            }
        }
    }

    // One path for all lines of a batch, in relative commands.
    private fun polylines(item: PolylineBatch) {
        if (item.pointCount == 0) return
        val d = StringBuilder()
        val p = item.points
        for (line in 0 until item.lineCount) {
            val start = item.starts[line]
            val end = start + item.lineLength(line)
            if (end - start < 2) continue
            var cx = round(p[start * 2])
            var cy = round(p[start * 2 + 1])
            d.append('M').append(fmt(cx)).append(' ').append(fmt(cy)).append('l')
            for (k in start + 1 until end) {
                val x = round(p[k * 2])
                val y = round(p[k * 2 + 1])
                d.append(fmt(x - cx, true)).append(fmt(y - cy, true))
                cx = x
                cy = y
            }
        }
        sink.append("<path d=\"").append(d.toString().trim()).append("\" fill=\"none\"")
        stroke(item.stroke)
        sink.append("/>\n")
    }

    // SVG has no color along a path, so each segment is drawn in the mean color of its two ends.
    private fun gradient(item: GradientPolyline) {
        val n = item.points.size / 2
        if (n < 2) return
        sink.append("<g fill=\"none\" stroke-width=\"").append(num(item.width)).append("\" stroke-linecap=\"round\">\n")
        for (k in 1 until n) {
            val c = PlotColor(mix(item.colors[k - 1], item.colors[k]))
            sink.append("<path d=\"M").append(num(item.points[k * 2 - 2])).append(' ').append(num(item.points[k * 2 - 1]))
                .append('L').append(num(item.points[k * 2])).append(' ').append(num(item.points[k * 2 + 1])).append('"')
            color("stroke", c)
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    private fun gradientId(f: Fill.LinearGradient): String = gradients.getOrPut(f) {
        val id = "${ID}fill-${gradients.size}"
        defs.append("<linearGradient id=\"").append(id).append("\" gradientUnits=\"userSpaceOnUse\" x1=\"").append(num(f.x0)).append("\" y1=\"")
            .append(num(f.y0)).append("\" x2=\"").append(num(f.x1)).append("\" y2=\"").append(num(f.y1)).append("\">")
        stop(f.offsets[0], f.colors[0])
        for (k in 1 until f.colors.size) blend(f.offsets[k - 1], f.colors[k - 1], f.offsets[k], f.colors[k])
        defs.append("</linearGradient>\n")
        id
    }

    private fun stop(offset: Float, argb: Int) {
        val c = PlotColor(argb)
        defs.append("<stop offset=\"").append(fmt4(offset.toDouble())).append("\" stop-color=\"").append(hex(c)).append('"')
        if (c.alpha < 255) defs.append(" stop-opacity=\"").append(num(c.alpha / 255f)).append('"')
        defs.append("/>")
    }

    // The stops after [a] up to [b]. The other renderers weigh a color by its opacity, so green fades out as green.
    // SVG blends color and opacity apart, which would let the color of an invisible end shine through.
    private fun blend(from: Float, a: Int, to: Float, b: Int) {
        val sameColor = (a xor b) and 0xFFFFFF == 0
        val sameAlpha = a ushr 24 == b ushr 24
        when {
            sameColor || sameAlpha -> Unit
            b ushr 24 == 0 -> stop(to, a and 0xFFFFFF)
            a ushr 24 == 0 -> stop(from, b and 0xFFFFFF)
            else -> for (i in 1 until BLEND_STEPS) stop(from + (to - from) * i / BLEND_STEPS, weighted(a, b, i.toFloat() / BLEND_STEPS))
        }
        stop(to, b)
    }

    private fun weighted(a: Int, b: Int, t: Float): Int {
        val wa = (a ushr 24) * (1 - t)
        val wb = (b ushr 24) * t
        fun channel(shift: Int) = (((a ushr shift and 255) * wa + (b ushr shift and 255) * wb) / (wa + wb)).roundToInt() shl shift
        return ((wa + wb).roundToInt() shl 24) or channel(16) or channel(8) or channel(0)
    }

    // A marker is one shape with a diameter of 1, placed with <use> and scaled to the point size.
    private fun points(item: PointBatch) {
        // The scale would also change the width of a stroke, so outlined markers are shapes of their own.
        if (item.stroke != null) return outlined(item, item.stroke!!)
        val id = symbol(item.shape)
        sink.append("<g>\n")
        for (i in 0 until item.count) {
            sink.append("<use href=\"#").append(id).append("\" transform=\"translate(").append(num(item.points[i * 2])).append(' ')
                .append(num(item.points[i * 2 + 1])).append(")scale(").append(num(item.sizeAt(i))).append(")\"")
            fill(item.fillAt(i))
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    private fun outlined(item: PointBatch, line: Stroke) {
        val outline = item.shape.polygon()
        sink.append("<g")
        stroke(line)
        sink.append(">\n")
        for (i in 0 until item.count) {
            val x = item.points[i * 2]
            val y = item.points[i * 2 + 1]
            val size = item.sizeAt(i)
            if (outline == null) {
                sink.append("<circle cx=\"").append(num(x)).append("\" cy=\"").append(num(y)).append("\" r=\"").append(num(size / 2)).append('"')
            } else {
                sink.append("<polygon points=\"")
                for (k in outline.indices step 2) {
                    if (k > 0) sink.append(' ')
                    sink.append(num(x + outline[k] * size)).append(',').append(num(y + outline[k + 1] * size))
                }
                sink.append('"')
            }
            fill(item.fillAt(i))
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    private fun symbol(shape: MarkerShape): String {
        val id = "${ID}m-" + shape.name.filter { it.isLetterOrDigit() || it == '-' }
        if (symbols.add(id)) {
            val xy = shape.polygon()
            if (xy == null) {
                defs.append("<circle id=\"").append(id).append("\" r=\"0.5\"/>\n")
            } else {
                defs.append("<polygon id=\"").append(id).append("\" points=\"").append(xy.toList().chunked(2).joinToString(" ") { (x, y) -> "${fmt4(x)},${fmt4(y)}" }).append("\"/>\n")
            }
        }
        return id
    }

    private fun rects(item: RectBatch) {
        val sameFill = item.fills.size == 1
        sink.append("<g")
        if (sameFill) fill(item.fillAt(0))
        item.stroke?.let { stroke(it) }
        if (item.isCrisp) sink.append(" shape-rendering=\"crispEdges\"")
        sink.append(">\n")
        for (i in 0 until item.count) {
            // SVG draws nothing for a negative width or height, so the corners go in order.
            val l = minOf(item.rects[i * 4], item.rects[i * 4 + 2])
            val t = minOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3])
            val r = maxOf(item.rects[i * 4], item.rects[i * 4 + 2])
            val b = maxOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3])
            val radius = item.radii?.let { if (it.size == 1) it[0] else it[i] } ?: 0f
            sink.append("<rect x=\"").append(num(l)).append("\" y=\"").append(num(t)).append("\" width=\"").append(num(r - l))
                .append("\" height=\"").append(num(b - t)).append('"')
            radius(radius, r - l, b - t)
            if (!sameFill) fill(item.fillAt(i))
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    // SVG limits the radius of each direction on its own, which turns a large radius into an ellipse.
    private fun radius(radius: Float, width: Float, height: Float) {
        val r = minOf(radius, width / 2, height / 2)
        if (r > 0f) sink.append(" rx=\"").append(num(r)).append('"')
    }

    private fun rect(l: Float, t: Float, r: Float, b: Float, c: PlotColor, radius: Float) {
        sink.append("<rect x=\"").append(num(l)).append("\" y=\"").append(num(t)).append("\" width=\"").append(num(r - l)).append("\" height=\"").append(num(b - t)).append('"')
        radius(radius, r - l, b - t)
        fill(c)
        sink.append("/>\n")
    }

    // Each triangle in the mean color of its three corners, as the raster backend draws it.
    private fun mesh(item: TriangleMesh) {
        // One path per run of same-color triangles, so shared edges leave no seam.
        sink.append("<g>\n")
        item.forEachFlatRun { color, pts ->
            sink.append("<path d=\"")
            outline(pts)
            sink.append('"')
            fill(PlotColor(color))
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    /**
     * Writes the outline of triangles with one color. All triangles turn the same way, so an edge inside the area runs once in each
     * direction and drops out. A point keeps its winding number, so the nonzero fill covers the same area as the triangles.
     */
    private fun outline(pts: FloatArray) {
        val next = LinkedHashMap<Pair<Float, Float>, ArrayList<Pair<Float, Float>>>()
        fun edge(from: Pair<Float, Float>, to: Pair<Float, Float>) {
            if (next[to]?.remove(from) != true) next.getOrPut(from) { ArrayList(2) } += to
        }
        // Adding 0 turns -0 into 0, which is another key.
        fun point(k: Int) = (round(pts[k]) + 0f) to (round(pts[k + 1]) + 0f)
        for (k in pts.indices step 6) {
            val a = point(k)
            val b = point(k + 2)
            val c = point(k + 4)
            val area = (b.first - a.first).toDouble() * (c.second - a.second) - (c.first - a.first).toDouble() * (b.second - a.second)
            if (area == 0.0) continue
            val (p, q) = if (area > 0) b to c else c to b
            edge(a, p)
            edge(p, q)
            edge(q, a)
        }
        for ((start, ends) in next) while (ends.isNotEmpty()) {
            sink.append('M').append(fmt(start.first)).append(',').append(fmt(start.second))
            // Every point has as many edges in as out, so the walk ends where it started.
            var at = ends.removeAt(ends.lastIndex)
            var from = start
            while (at != start) {
                val to = next.getValue(at).let { it.removeAt(it.lastIndex) }
                // A point in the middle of a straight side adds nothing.
                val turn = (at.first - from.first).toDouble() * (to.second - at.second) - (to.first - at.first).toDouble() * (at.second - from.second)
                if (turn != 0.0) {
                    sink.append('L').append(fmt(at.first)).append(',').append(fmt(at.second))
                    from = at
                }
                at = to
            }
            sink.append('Z')
        }
    }

    private fun image(item: RasterImage) {
        val png = ImageKodec.encodePng(KiteBitmap(item.pixelWidth, item.pixelHeight, item.pixels.copyOf()))
        val d = item.destination
        sink.append("<image x=\"").append(num(d.left)).append("\" y=\"").append(num(d.top)).append("\" width=\"").append(num(d.width))
            .append("\" height=\"").append(num(d.height)).append("\" preserveAspectRatio=\"none\"")
        if (!item.smooth) sink.append(" style=\"image-rendering:pixelated\"")
        sink.append(" href=\"data:image/png;base64,").append(Base64.encode(png)).append("\"/>\n")
    }

    // The scene holds the baseline, which is where SVG puts text.
    private fun text(item: TextRun) {
        val s = item.style
        sink.append("<text x=\"").append(num(item.x)).append("\" y=\"").append(num(item.y)).append("\" font-size=\"").append(num(s.size))
            .append("\" font-family=\"").append(escape(s.family ?: "sans-serif")).append('"')
        when (item.align) {
            TextAnchor.Horizontal.Start -> Unit
            TextAnchor.Horizontal.Center -> sink.append(" text-anchor=\"middle\"")
            TextAnchor.Horizontal.End -> sink.append(" text-anchor=\"end\"")
        }
        if (s.weight.value != 400) sink.append(" font-weight=\"").append(s.weight.value).append('"')
        if (s.tabularFigures) sink.append(" style=\"font-variant-numeric:tabular-nums\"")
        if (s.italic) sink.append(" font-style=\"italic\"")
        if (item.rotation != 0f) sink.append(" transform=\"rotate(").append(num(item.rotation)).append(' ').append(num(item.x)).append(' ').append(num(item.y)).append(")\"")
        fill(s.color)
        sink.append('>').append(escape(item.text)).append("</text>\n")
    }

    private fun pathData(path: ScenePath): String {
        val d = StringBuilder()
        var cx = 0f
        var cy = 0f
        var sx = 0f
        var sy = 0f
        path.forEach { verb, p ->
            when (verb) {
                ScenePath.Verb.MoveTo -> {
                    d.append('M').append(num(p[0])).append(' ').append(num(p[1]))
                    cx = round(p[0]); cy = round(p[1]); sx = cx; sy = cy
                }
                ScenePath.Verb.LineTo -> {
                    val x = round(p[0]); val y = round(p[1])
                    d.append('l').append(fmt(x - cx, false)).append(fmt(y - cy, true))
                    cx = x; cy = y
                }
                ScenePath.Verb.QuadTo -> {
                    val x = round(p[2]); val y = round(p[3])
                    d.append('q').append(fmt(round(p[0]) - cx, false)).append(fmt(round(p[1]) - cy, true))
                        .append(fmt(x - cx, true)).append(fmt(y - cy, true))
                    cx = x; cy = y
                }
                ScenePath.Verb.CubicTo -> {
                    val x = round(p[4]); val y = round(p[5])
                    d.append('c').append(fmt(round(p[0]) - cx, false)).append(fmt(round(p[1]) - cy, true))
                        .append(fmt(round(p[2]) - cx, true)).append(fmt(round(p[3]) - cy, true))
                        .append(fmt(x - cx, true)).append(fmt(y - cy, true))
                    cx = x; cy = y
                }
                ScenePath.Verb.Close -> { d.append('z'); cx = sx; cy = sy }
            }
        }
        return d.toString()
    }

    private fun stroke(s: Stroke) {
        color("stroke", s.color)
        sink.append(" stroke-width=\"").append(num(s.width)).append('"')
        when (s.cap) {
            LineCap.Butt -> Unit
            LineCap.Round -> sink.append(" stroke-linecap=\"round\"")
            LineCap.Square -> sink.append(" stroke-linecap=\"square\"")
        }
        when (s.join) {
            LineJoin.Miter -> Unit
            LineJoin.Round -> sink.append(" stroke-linejoin=\"round\"")
            LineJoin.Bevel -> sink.append(" stroke-linejoin=\"bevel\"")
        }
        s.dash?.let { dash -> sink.append(" stroke-dasharray=\"").append(dash.joinToString(" ") { num(it) }).append('"') }
        if (s.dashPhase != 0f) sink.append(" stroke-dashoffset=\"").append(num(s.dashPhase)).append('"')
    }

    private fun fill(c: PlotColor?) {
        if (c == null) sink.append(" fill=\"none\"") else color("fill", c)
    }

    private fun color(attribute: String, c: PlotColor) {
        sink.append(' ').append(attribute).append("=\"").append(hex(c)).append('"')
        if (c.alpha < 255) sink.append(' ').append(attribute).append("-opacity=\"").append(num(c.alpha / 255f)).append('"')
    }

    private fun hex(c: PlotColor): String = "#" + (c.argb and 0xFFFFFF).toString(16).padStart(6, '0')

    private fun round(v: Float): Float = ((v * scale).roundToLong() / scale).toFloat()

    private fun num(v: Float): String = fmt(round(v), false)
    private fun num(v: Double): String = num(v.toFloat())

    // A number with at most the set decimals, no trailing zeros and no "-0". With [separate], a leading space
    // is added unless the number starts with a minus sign, which separates it already.
    private fun fmt(v: Float, separate: Boolean = false): String {
        val units = (v * scale).roundToLong()
        if (units == 0L) return if (separate) " 0" else "0"
        val negative = units < 0
        val abs = abs(units)
        val whole = (abs / scale.toLong())
        val frac = (abs % scale.toLong()).toString().padStart(options.decimals, '0').trimEnd('0')
        val body = if (frac.isEmpty()) whole.toString() else "$whole.$frac"
        return when {
            negative -> "-$body"
            separate -> " $body"
            else -> body
        }
    }

    private fun fmt4(v: Double): String = (((v * 1e4).roundToInt()) / 1e4).toString().removeSuffix(".0")
}

/** [text] with the five XML special characters escaped. */
internal fun escape(text: String): String {
    val sb = StringBuilder(text.length)
    for (ch in text) when (ch) {
        '&' -> sb.append("&amp;")
        '<' -> sb.append("&lt;")
        '>' -> sb.append("&gt;")
        '"' -> sb.append("&quot;")
        '\'' -> sb.append("&apos;")
        // Control characters other than tab and newline are not allowed in XML 1.0.
        else -> if (ch < ' ' && ch != '\t' && ch != '\n' && ch != '\r') sb.append('?') else sb.append(ch)
    }
    return sb.toString()
}

private fun pow10(n: Int): Double {
    var p = 1.0
    repeat(n) { p *= 10.0 }
    return p
}

/** Two colors with different opacities blend in this many straight steps. */
private const val BLEND_STEPS = 8

private fun mix(a: Int, b: Int): Int = mixAll(intArrayOf(a, b))

private fun mixAll(colors: IntArray): Int {
    var aa = 0; var r = 0; var g = 0; var b = 0
    for (c in colors) { aa += c ushr 24; r += (c ushr 16) and 255; g += (c ushr 8) and 255; b += c and 255 }
    val n = colors.size.toFloat()
    return ((aa / n).roundToInt() shl 24) or ((r / n).roundToInt() shl 16) or ((g / n).roundToInt() shl 8) or (b / n).roundToInt()
}
