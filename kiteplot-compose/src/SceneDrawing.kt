/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle as ComposeTextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.pixels.compose.toImageBitmap
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.BlendMode
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Fill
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
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke as SceneStroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle as SceneTextStyle
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.scene.TriangleMesh

/** This color as a Compose [Color]. */
public fun PlotColor.toColor(): Color = Color(argb)

/** This Compose color as a [PlotColor], in sRGB. */
public fun Color.toPlotColor(): PlotColor = PlotColor(toArgbInt())

private fun Color.toArgbInt(): Int {
    val c = convert(androidx.compose.ui.graphics.colorspace.ColorSpaces.Srgb)
    fun ch(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    return (ch(c.alpha) shl 24) or (ch(c.red) shl 16) or (ch(c.green) shl 8) or ch(c.blue)
}

/**
 * Draws [scene] into this draw scope, scaled so the scene fits. Text is drawn with [textMeasurer], so it matches
 * the layout only when the scene was measured with the same fonts, as [Plot] does.
 */
@ExperimentalKitePlotApi
public fun DrawScope.drawScene(scene: Scene, textMeasurer: TextMeasurer) {
    SceneDrawer(this, textMeasurer, ImageCache()).draw(scene)
}

/** Raster images as image bitmaps, by pixel array, so a redraw does not convert them again. */
internal class ImageCache {
    private val map = LinkedHashMap<IntArray, ImageBitmap>()

    fun get(item: RasterImage): ImageBitmap = map.getOrPut(item.pixels) {
        PixelBuffer.ofInts(item.pixels, item.pixelWidth, item.pixelHeight, AlphaKind.Straight).toImageBitmap()
    }.also { while (map.size > MAX) map.remove(map.keys.first()) }

    private companion object {
        /** Two live grids have up to 26 images in view. */
        const val MAX = 32
    }
}

internal class SceneDrawer(
    private val scope: DrawScope,
    private val measurer: TextMeasurer,
    private val images: ImageCache,
) {
    private var k = 1f
    private val path = Path()
    private val crisp = Paint().apply { isAntiAlias = false }

    private companion object {
        /** The bounds of a group layer. A turned or moved group can reach any side of its own origin, so nothing is cut here. */
        val EVERYWHERE = Rect(-1e6f, -1e6f, 1e6f, 1e6f)
    }

    fun draw(scene: Scene) {
        k = minOf(scope.size.width / scene.width, scope.size.height / scene.height)
        for (layer in scene.layers) group(layer.items, layer.clip, layer.transform, layer.opacity, layer.blend)
    }

    // Opacity and blend mode apply to the finished group, so its own items never show through each other.
    private fun group(items: List<SceneItem>, clip: Clip?, transform: Transform, opacity: Float, mode: BlendMode) {
        val isLayer = opacity < 1f || mode != BlendMode.Normal
        val canvas = scope.drawContext.canvas
        if (isLayer) canvas.saveLayer(EVERYWHERE, Paint().apply { alpha = opacity; blendMode = mode.toCompose() })
        scope.withTransform({
            if (!transform.isIdentity) transform(matrix(transform))
            when (clip) {
                null -> Unit
                is Clip.Rect -> clip.rect.let { clipRect(it.left * k, it.top * k, it.right * k, it.bottom * k) }
                is Clip.Shape -> clipPath(Path().also { build(clip.path, it) })
            }
        }) { items.forEach(::item) }
        if (isLayer) canvas.restore()
    }

    // Scene transforms are in scene units, so only the translation scales.
    private fun matrix(t: Transform) = Matrix().apply {
        values[Matrix.ScaleX] = t.a
        values[Matrix.SkewY] = t.b
        values[Matrix.SkewX] = t.c
        values[Matrix.ScaleY] = t.d
        values[Matrix.TranslateX] = t.e * k
        values[Matrix.TranslateY] = t.f * k
    }

    private fun item(item: SceneItem) {
        when (item) {
            is PathItem -> {
                build(item.path, path)
                when (val f = item.fill) {
                    null -> Unit
                    is Fill.Solid -> scope.drawPath(path, f.color.toColor())
                    is Fill.LinearGradient -> scope.drawPath(path, brush(f))
                }
                item.stroke?.let { scope.drawPath(path, it.color.toColor(), style = it.toCompose()) }
            }
            is PolylineBatch -> polylines(item)
            is GradientPolyline -> gradient(item)
            is PointBatch -> points(item)
            is RectBatch -> rects(item)
            is TriangleMesh -> mesh(item)
            is RasterImage -> image(item)
            is TextRun -> text(item)
            is Group -> group(item.items, item.clip, item.transform, item.opacity, BlendMode.Normal)
            is SemanticAnchor -> Unit
        }
    }

    private fun brush(f: Fill.LinearGradient): Brush = Brush.linearGradient(
        colorStops = Array(f.colors.size) { f.offsets[it] to Color(f.colors[it]) },
        start = Offset(f.x0 * k, f.y0 * k),
        end = Offset(f.x1 * k, f.y1 * k),
    )

    private fun build(source: ScenePath, path: Path) {
        path.reset()
        source.forEach { verb, p ->
            when (verb) {
                ScenePath.Verb.MoveTo -> path.moveTo(p[0] * k, p[1] * k)
                ScenePath.Verb.LineTo -> path.lineTo(p[0] * k, p[1] * k)
                ScenePath.Verb.QuadTo -> path.quadraticTo(p[0] * k, p[1] * k, p[2] * k, p[3] * k)
                ScenePath.Verb.CubicTo -> path.cubicTo(p[0] * k, p[1] * k, p[2] * k, p[3] * k, p[4] * k, p[5] * k)
                ScenePath.Verb.Close -> path.close()
            }
        }
    }

    private fun polylines(item: PolylineBatch) {
        path.reset()
        val p = item.points
        for (line in 0 until item.lineCount) {
            val start = item.starts[line]
            val end = start + item.lineLength(line)
            if (end - start < 2) continue
            path.moveTo(p[start * 2] * k, p[start * 2 + 1] * k)
            for (i in start + 1 until end) path.lineTo(p[i * 2] * k, p[i * 2 + 1] * k)
        }
        scope.drawPath(path, item.stroke.color.toColor(), style = item.stroke.toCompose())
    }

    // Each segment in the mean color of its two ends, as in the SVG output.
    private fun gradient(item: GradientPolyline) {
        val p = item.points
        for (i in 1 until p.size / 2) {
            scope.drawLine(
                Color(mix(item.colors[i - 1], item.colors[i])),
                Offset(p[i * 2 - 2] * k, p[i * 2 - 1] * k),
                Offset(p[i * 2] * k, p[i * 2 + 1] * k),
                strokeWidth = item.width * k,
                cap = StrokeCap.Round,
            )
        }
    }

    // Marker outlines come from the core, with a diameter of 1 around the point.
    private fun points(item: PointBatch) {
        val outline = item.shape.polygon()
        val stroke = item.stroke?.toCompose()
        for (i in 0 until item.count) {
            val cx = item.points[i * 2] * k
            val cy = item.points[i * 2 + 1] * k
            val s = item.sizeAt(i) * k
            val fill = item.fillAt(i).toColor()
            if (outline == null) {
                scope.drawCircle(fill, s / 2, Offset(cx, cy))
                if (stroke != null) scope.drawCircle(item.stroke!!.color.toColor(), s / 2, Offset(cx, cy), style = stroke)
            } else {
                path.reset()
                path.moveTo(cx + outline[0].toFloat() * s, cy + outline[1].toFloat() * s)
                for (j in 2 until outline.size step 2) path.lineTo(cx + outline[j].toFloat() * s, cy + outline[j + 1].toFloat() * s)
                path.close()
                scope.drawPath(path, fill)
                if (stroke != null) scope.drawPath(path, item.stroke!!.color.toColor(), style = stroke)
            }
        }
    }

    private fun rects(item: RectBatch) {
        val stroke = item.stroke?.toCompose()
        for (i in 0 until item.count) {
            val l = minOf(item.rects[i * 4], item.rects[i * 4 + 2]) * k
            val t = minOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3]) * k
            val size = Size(maxOf(item.rects[i * 4], item.rects[i * 4 + 2]) * k - l, maxOf(item.rects[i * 4 + 1], item.rects[i * 4 + 3]) * k - t)
            val r = (item.radii?.let { if (it.size == 1) it[0] else it[i] } ?: 0f) * k
            val color = item.fillAt(i).toColor()
            if (item.isCrisp && r == 0f && stroke == null) {
                crisp.color = color
                scope.drawContext.canvas.drawRect(l, t, l + size.width, t + size.height, crisp)
            } else if (r > 0f) {
                scope.drawRoundRect(color, Offset(l, t), size, CornerRadius(r))
                if (stroke != null) scope.drawRoundRect(item.stroke!!.color.toColor(), Offset(l, t), size, CornerRadius(r), style = stroke)
            } else {
                scope.drawRect(color, Offset(l, t), size)
                if (stroke != null) scope.drawRect(item.stroke!!.color.toColor(), Offset(l, t), size, style = stroke)
            }
        }
    }

    // Each triangle in the mean color of its three corners, as the raster backend draws it.
    // A run of same-color triangles draws as one path, so shared edges leave no anti-aliasing seam.
    private fun mesh(item: TriangleMesh) {
        item.forEachFlatRun { color, pts ->
            path.reset()
            for (i in pts.indices step 6) {
                path.moveTo(pts[i] * k, pts[i + 1] * k)
                path.lineTo(pts[i + 2] * k, pts[i + 3] * k)
                path.lineTo(pts[i + 4] * k, pts[i + 5] * k)
                path.close()
            }
            scope.drawPath(path, Color(color))
        }
    }

    // Drawn at its own pixel size under a scale, because Compose takes only whole pixels as the size of an image.
    private fun image(item: RasterImage) {
        val d = item.destination
        scope.withTransform({
            translate(d.left * k, d.top * k)
            scale(d.width * k / item.pixelWidth, d.height * k / item.pixelHeight, Offset.Zero)
        }) {
            drawImage(
                images.get(item),
                dstSize = IntSize(item.pixelWidth, item.pixelHeight),
                filterQuality = if (item.smooth) FilterQuality.Low else FilterQuality.None,
            )
        }
    }

    // The scene holds the baseline and which point of it is fixed. The font of the screen can be wider than the one
    // that measured the scene, so the left end comes from the size here.
    private fun text(item: TextRun) {
        val layout = measurer.measure(item.text, item.style.toCompose(), softWrap = false, maxLines = 1)
        val w = layout.size.width.toFloat()
        val x = item.x * k
        val y = item.y * k
        val left = when (item.align) {
            TextAnchor.Horizontal.Start -> x
            TextAnchor.Horizontal.Center -> x - w / 2
            TextAnchor.Horizontal.End -> x - w
        }
        val corner = Offset(left, y - layout.firstBaseline)
        if (item.rotation == 0f) {
            scope.drawText(layout, topLeft = corner)
        } else {
            scope.rotate(item.rotation, Offset(x, y)) { drawText(layout, topLeft = corner) }
        }
    }

    private fun SceneStroke.toCompose() = ComposeStroke(
        width = width * k,
        cap = when (cap) {
            LineCap.Butt -> StrokeCap.Butt
            LineCap.Round -> StrokeCap.Round
            LineCap.Square -> StrokeCap.Square
        },
        join = when (join) {
            LineJoin.Miter -> StrokeJoin.Miter
            LineJoin.Round -> StrokeJoin.Round
            LineJoin.Bevel -> StrokeJoin.Bevel
        },
        pathEffect = dash?.let { d ->
            // An odd number of lengths repeats, as in SVG. Skia takes only an even number.
            PathEffect.dashPathEffect(FloatArray(if (d.size % 2 == 0) d.size else d.size * 2) { d[it % d.size] * k }, dashPhase * k)
        },
    )
}

private fun BlendMode.toCompose() = when (this) {
    BlendMode.Normal -> ComposeBlendMode.SrcOver
    BlendMode.Multiply -> ComposeBlendMode.Multiply
    BlendMode.Screen -> ComposeBlendMode.Screen
    BlendMode.Plus -> ComposeBlendMode.Plus
}

/** The Compose text style of a scene text style. Sizes are in sp, so the font scale of the system applies. */
internal fun SceneTextStyle.toCompose(): ComposeTextStyle = ComposeTextStyle(
    color = color.toColor(),
    fontSize = size.sp,
    // A label with no letters, such as "\u22125", would follow a right-to-left app and put its minus at the end.
    textDirection = TextDirection.ContentOrLtr,
    fontWeight = FontWeight(weight.value),
    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    fontFeatureSettings = if (tabularFigures) "tnum" else null,
    fontFamily = when (family?.lowercase()) {
        null -> null
        "monospace" -> FontFamily.Monospace
        "serif" -> FontFamily.Serif
        "cursive" -> FontFamily.Cursive
        else -> FontFamily.SansSerif
    },
)

// Mixes two ARGB colors, with [t] of [b].
private fun mix(a: Int, b: Int, t: Float = 0.5f): Int {
    fun ch(shift: Int) = ((((a ushr shift) and 255) * (1 - t) + ((b ushr shift) and 255) * t) + 0.5f).toInt()
    return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}
