/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.svg

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.BlendMode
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
 * @param description the `<desc>` of the SVG, for example the summary of [PlotPipeline.summary].
 * @param background a color under the whole plot, or null for none.
 * @param decimals the number of decimals of coordinates.
 * @param markLabels writes each point and bar as a labelled element, so a screen reader can read every value.
 *   It makes the file larger, about 100 bytes per mark, up to the anchor limit of the scene.
 */
public class SvgOptions(
    public val title: String? = null,
    public val description: String? = null,
    public val background: PlotColor? = null,
    public val decimals: Int = 2,
    public val markLabels: Boolean = false,
) {
    init {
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
 * reader summary as `<desc>`.
 */
public fun PlotSpec.toSvg(width: Float, height: Float, dark: Boolean = false, shaper: TextShaper = TextShaper.Monospace): String {
    val pipeline = PlotPipeline(shaper)
    val scene = pipeline.scene(this, width, height, dark)
    return SvgRenderer.render(scene, SvgOptions(title = title?.let { io.github.yuroyami.kiteplot.plainLabel(it) }, description = pipeline.summary()))
}

/** This figure as SVG text at [width] by [height] scene units, with the figure title as `<title>`. */
public fun io.github.yuroyami.kiteplot.FigureSpec.toSvg(width: Float, height: Float, dark: Boolean = false, shaper: TextShaper = TextShaper.Monospace): String {
    val scene = io.github.yuroyami.kiteplot.pipeline.FigurePipeline(shaper).scene(this, width, height, dark)
    return SvgRenderer.render(scene, SvgOptions(title = title?.let { io.github.yuroyami.kiteplot.plainLabel(it) }))
}

private class SvgWriter(private val scene: Scene, private val options: SvgOptions) {
    private val out = StringBuilder()
    private val defs = StringBuilder()
    private val symbols = LinkedHashSet<String>()
    private var clipCount = 0
    private val scale = pow10(options.decimals)

    fun write(): String {
        val body = StringBuilder()
        swap(body) {
            options.background?.let { rect(0f, 0f, scene.width, scene.height, it, 0f) }
            for (layer in scene.layers) {
                val attrs = StringBuilder(" id=\"").append(escape(layer.id)).append('"')
                group(attrs, layer.clip, layer.transform, layer.opacity, layer.blend) { layer.items.forEach(::item) }
            }
        }
        out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(num(scene.width)).append("\" height=\"")
            .append(num(scene.height)).append("\" viewBox=\"0 0 ").append(num(scene.width)).append(' ').append(num(scene.height))
            .append("\" role=\"img\"")
        val labelled = listOfNotNull(options.title?.let { "kp-title" }, options.description?.let { "kp-desc" })
        if (labelled.isNotEmpty()) out.append(" aria-labelledby=\"").append(labelled.joinToString(" ")).append('"')
        out.append(">\n")
        options.title?.let { out.append("<title id=\"kp-title\">").append(escape(it)).append("</title>\n") }
        options.description?.let { out.append("<desc id=\"kp-desc\">").append(escape(it)).append("</desc>\n") }
        if (defs.isNotEmpty()) out.append("<defs>\n").append(defs).append("</defs>\n")
        out.append(body)
        out.append("</svg>\n")
        return out.toString()
    }

    // Writes into [target] for the time of [block].
    private var sink: StringBuilder = out
    private inline fun swap(target: StringBuilder, block: () -> Unit) {
        val before = sink
        sink = target
        block()
        sink = before
    }

    private inline fun group(attrs: StringBuilder, clip: SceneRect?, transform: Transform, opacity: Float, blend: BlendMode, block: () -> Unit) {
        if (clip != null) {
            val id = "kp-clip-${clipCount++}"
            defs.append("<clipPath id=\"").append(id).append("\"><rect x=\"").append(num(clip.left)).append("\" y=\"").append(num(clip.top))
                .append("\" width=\"").append(num(clip.width)).append("\" height=\"").append(num(clip.height)).append("\"/></clipPath>\n")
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
                fill(item.fill)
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
            is SemanticAnchor -> if (options.markLabels && (item.role == "point" || item.role == "bar")) {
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

    // A marker is one <symbol> with a diameter of 1, placed with <use> at the point size.
    private fun points(item: PointBatch) {
        val id = symbol(item.shape)
        sink.append("<g")
        item.stroke?.let { stroke(it) }
        sink.append(">\n")
        for (i in 0 until item.count) {
            val size = item.sizeAt(i)
            sink.append("<use href=\"#").append(id).append("\" x=\"").append(num(item.points[i * 2] - size / 2)).append("\" y=\"")
                .append(num(item.points[i * 2 + 1] - size / 2)).append("\" width=\"").append(num(size)).append("\" height=\"").append(num(size)).append('"')
            fill(item.fillAt(i))
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    private fun symbol(shape: MarkerShape): String {
        val id = "kp-m-" + shape.name.filter { it.isLetterOrDigit() || it == '-' }
        if (symbols.add(id)) {
            defs.append("<symbol id=\"").append(id).append("\" viewBox=\"-0.5 -0.5 1 1\" overflow=\"visible\">")
            val xy = shape.polygon()
            if (xy == null) {
                defs.append("<circle r=\"0.5\"/>")
            } else {
                defs.append("<polygon points=\"").append(xy.toList().chunked(2).joinToString(" ") { (x, y) -> "${fmt4(x)},${fmt4(y)}" }).append("\"/>")
            }
            defs.append("</symbol>\n")
        }
        return id
    }

    private fun rects(item: RectBatch) {
        val sameFill = item.fills.size == 1
        sink.append("<g")
        if (sameFill) fill(item.fillAt(0))
        item.stroke?.let { stroke(it) }
        sink.append(">\n")
        for (i in 0 until item.count) {
            val l = item.rects[i * 4]
            val t = item.rects[i * 4 + 1]
            val r = item.rects[i * 4 + 2]
            val b = item.rects[i * 4 + 3]
            val radius = item.radii?.let { if (it.size == 1) it[0] else it[i] } ?: 0f
            sink.append("<rect x=\"").append(num(l)).append("\" y=\"").append(num(t)).append("\" width=\"").append(num(r - l))
                .append("\" height=\"").append(num(b - t)).append('"')
            if (radius > 0f) sink.append(" rx=\"").append(num(radius)).append('"')
            if (!sameFill) fill(item.fillAt(i))
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    private fun rect(l: Float, t: Float, r: Float, b: Float, c: PlotColor, radius: Float) {
        sink.append("<rect x=\"").append(num(l)).append("\" y=\"").append(num(t)).append("\" width=\"").append(num(r - l)).append("\" height=\"").append(num(b - t)).append('"')
        if (radius > 0f) sink.append(" rx=\"").append(num(radius)).append('"')
        fill(c)
        sink.append("/>\n")
    }

    // Each triangle in the mean color of its three corners, as the raster backend draws it.
    private fun mesh(item: TriangleMesh) {
        // One path per run of same-color triangles, so shared edges leave no seam.
        sink.append("<g>\n")
        item.forEachFlatRun { color, pts ->
            sink.append("<path d=\"")
            for (k in pts.indices step 6) {
                sink.append('M').append(num(pts[k])).append(',').append(num(pts[k + 1]))
                sink.append('L').append(num(pts[k + 2])).append(',').append(num(pts[k + 3]))
                sink.append('L').append(num(pts[k + 4])).append(',').append(num(pts[k + 5])).append('Z')
            }
            sink.append('"')
            fill(PlotColor(color))
            sink.append("/>\n")
        }
        sink.append("</g>\n")
    }

    private fun image(item: RasterImage) {
        val png = ImageKodec.encodePng(KiteBitmap(item.pixelWidth, item.pixelHeight, item.pixels.copyOf()))
        val d = item.destination
        sink.append("<image x=\"").append(num(d.left)).append("\" y=\"").append(num(d.top)).append("\" width=\"").append(num(d.width))
            .append("\" height=\"").append(num(d.height)).append("\" preserveAspectRatio=\"none\"")
        if (!item.smooth) sink.append(" style=\"image-rendering:pixelated\"")
        sink.append(" href=\"data:image/png;base64,").append(Base64.encode(png)).append("\"/>\n")
    }

    // The baseline follows the same font metrics as the layout: ascent 0.8 and descent 0.2 of the size.
    private fun text(item: TextRun) {
        val s = item.style
        val dy = when (item.anchor.vertical) {
            TextAnchor.Vertical.Top -> 0.8f * s.size
            TextAnchor.Vertical.Middle -> 0.3f * s.size
            TextAnchor.Vertical.Baseline -> 0f
            TextAnchor.Vertical.Bottom -> -0.2f * s.size
        }
        val anchor = when (item.anchor.horizontal) {
            TextAnchor.Horizontal.Start -> "start"
            TextAnchor.Horizontal.Center -> "middle"
            TextAnchor.Horizontal.End -> "end"
        }
        sink.append("<text x=\"").append(num(item.x)).append("\" y=\"").append(num(item.y + dy)).append("\" font-size=\"").append(num(s.size))
            .append("\" font-family=\"").append(escape(s.family ?: "sans-serif")).append('"')
        if (anchor != "start") sink.append(" text-anchor=\"").append(anchor).append('"')
        if (s.weight.value != 400) sink.append(" font-weight=\"").append(s.weight.value).append('"')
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
        sink.append(' ').append(attribute).append("=\"#").append((c.argb and 0xFFFFFF).toString(16).padStart(6, '0')).append('"')
        if (c.alpha < 255) sink.append(' ').append(attribute).append("-opacity=\"").append(num(c.alpha / 255f)).append('"')
    }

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

private fun mix(a: Int, b: Int): Int = mixAll(intArrayOf(a, b))

private fun mixAll(colors: IntArray): Int {
    var aa = 0; var r = 0; var g = 0; var b = 0
    for (c in colors) { aa += c ushr 24; r += (c ushr 16) and 255; g += (c ushr 8) and 255; b += c and 255 }
    val n = colors.size.toFloat()
    return ((aa / n).roundToInt() shl 24) or ((r / n).roundToInt() shl 16) or ((g / n).roundToInt() shl 8) or (b / n).roundToInt()
}
