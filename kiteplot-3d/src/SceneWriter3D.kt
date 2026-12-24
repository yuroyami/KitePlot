/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draws this plot into a scene of [width] by [height], seen from [view].
 *
 * The marks are sorted from far to near, so every renderer can draw them. Two triangles that cross each other can not be sorted:
 * the one with the nearer center covers the other. A [renderer] draws them with a depth buffer instead, into an image with
 * [pixelScale] pixels for each unit of the scene.
 *
 * A plot with its own theme does not use [theme], and one with its own locale does not use [locale]. [shaper] measures the text.
 */
@ExperimentalKitePlotApi
public fun Plot3DSpec.toScene(
    width: Float,
    height: Float,
    view: View3D = View3D(),
    theme: Theme = Theme.KiteLight,
    shaper: TextShaper = TextShaper.Monospace,
    locale: PlotLocale = PlotLocale.English,
    renderer: Renderer3D? = null,
    pixelScale: Float = 1f,
): Scene {
    require(pixelScale > 0f && pixelScale.isFinite()) { "pixelScale must be positive, got $pixelScale" }
    return SceneWriter3D(this, width, height, view, this.theme ?: theme, shaper, this.locale ?: locale).write(renderer, pixelScale)
}

/**
 * The mark at the scene point ([x], [y]) of the scene that [toScene] makes with the same values, or null. A point or a line
 * within [radius] wins over a surface, unless the surface covers it. On a surface, the text has the values at that place.
 */
@ExperimentalKitePlotApi
public fun Plot3DSpec.hitAt(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    view: View3D = View3D(),
    theme: Theme = Theme.KiteLight,
    shaper: TextShaper = TextShaper.Monospace,
    radius: Float = 16f,
    locale: PlotLocale = PlotLocale.English,
): PlotHit? = SceneWriter3D(this, width, height, view, this.theme ?: theme, shaper, this.locale ?: locale).hit(x, y, radius)

/**
 * The part of a plot of [width] by [height] that the axis box is fitted into, below the title. [View3D.panX] and [View3D.panY]
 * are parts of its size. Give it the [theme], the [shaper] and the [locale] of [toScene].
 */
@ExperimentalKitePlotApi
public fun Plot3DSpec.panelIn(
    width: Float, height: Float, theme: Theme = Theme.KiteLight, shaper: TextShaper = TextShaper.Monospace, locale: PlotLocale = PlotLocale.English,
): SceneRect {
    val used = this.theme ?: theme
    return Layout3D(this, width, height, used, shaper, (this.locale ?: locale).numbers).panel
}

private class SceneWriter3D(
    private val spec: Plot3DSpec,
    private val width: Float,
    private val height: Float,
    view: View3D,
    private val theme: Theme,
    private val shaper: TextShaper,
    locale: PlotLocale,
) {
    private val symbols = locale.numbers
    private val tickStyle = theme.typography.tickLabel
    private val layout = Layout3D(spec, width, height, theme, shaper, symbols)
    private val panel = layout.panel
    private val size = spec.size
    private val projector = Projector(view, panel, size[0], size[1], size[2])
    private val toward = doubleArrayOf(projector.towardX, projector.towardY, projector.towardZ)
    private val scales = List(3) { ContinuousScale(ScaleTransform.Linear, spec.domains[it]) }
    private val out = DoubleArray(3)

    /** The side of each axis with the wall behind the data, as -1 or 1. */
    private val back = IntArray(3) { if (toward[it] < -1e-9) 1 else -1 }

    fun write(renderer: Renderer3D?, pixelScale: Float): Scene {
        val box = ArrayList<SceneItem>()
        val text = ArrayList<SceneItem>()
        spec.title?.let { title ->
            val style = theme.typography.title
            val m = shaper.measure(title, style)
            text += TextRun(title, theme.spacing, theme.spacing + m.ascent, style, m)
        }
        val ticks = List(3) { val d = scales[it].domain; Ticks.linear(d.low, d.high, 5).filter { t -> t.toDouble() in d.low..d.high } }
        val places = List(3) { axis -> ticks[axis].map { (scales[axis].map(it.toDouble()) - 0.5) * size[axis] } }
        for (axis in 0 until 3) wall(axis, places, box)
        for (axis in 0 until 3) labels(axis, places[axis], (spec.axes[axis].format?.inLocale(symbols) ?: NumberFormat.fixed(symbols = symbols)).formatAll(ticks[axis]), text)
        val whole = SceneRect(0f, 0f, width, height)
        layout.legend(text)
        text += SemanticAnchor(whole, "plot", spec.summary)
        val ground = PathItem(rect(whole), theme.background)
        return Scene(width, height, listOf(Layer("background", listOf(ground)), Layer("box", box), Layer("marks", renderer?.let { rendered(it, pixelScale) } ?: marks(pixelScale)), Layer("labels", text)))
    }

    /** The wall across [axis], with a grid line at each tick of the two other axes. */
    private fun wall(axis: Int, places: List<List<Double>>, items: MutableList<SceneItem>) {
        // The view runs along this wall, so it has no area.
        if (abs(toward[axis]) < 1e-6) return
        val u = (axis + 1) % 3
        val v = (axis + 2) % 3
        val p = DoubleArray(3)
        p[axis] = back[axis] * size[axis] / 2
        fun corner(a: Double, b: Double): Pair<Float, Float> {
            p[u] = a * size[u] / 2; p[v] = b * size[v] / 2
            return screen(p)
        }
        val corners = listOf(corner(-1.0, -1.0), corner(1.0, -1.0), corner(1.0, 1.0), corner(-1.0, 1.0))
        items += PathItem(
            ScenePath.build { corners.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() },
            theme.panelBackground, theme.axisLine.takeIf { it.visible }?.let { Stroke(it.color, it.width) },
        )
        if (!theme.gridMajor.visible) return
        val lines = ArrayList<Float>()
        for ((along, across) in listOf(u to v, v to u)) for (place in places[along]) for (end in intArrayOf(-1, 1)) {
            p[along] = place; p[across] = end * size[across] / 2
            val (x, y) = screen(p)
            lines += x; lines += y
        }
        if (lines.isEmpty()) return
        items += PolylineBatch(lines.toFloatArray(), IntArray(lines.size / 4) { it * 2 }, Stroke(theme.gridMajor.color, theme.gridMajor.width, dash = theme.gridMajor.dash))
    }

    /** The tick labels and the title of [axis], on the edge of the box that is nearest to the viewer and free of walls. */
    private fun labels(axis: Int, places: List<Double>, texts: List<String>, items: MutableList<SceneItem>) {
        val p = DoubleArray(3) { back[it] * size[it] / 2 }
        fun end(side: Int): Pair<Float, Float> { p[axis] = side * size[axis] / 2; return screen(p) }
        if (axis < 2) p[1 - axis] = -p[1 - axis]
        else {
            // Both upright edges between a wall and the open side fit. Take the left one.
            p[0] = -p[0]; val first = end(0).first
            p[0] = -p[0]; p[1] = -p[1]
            if (first < end(0).first) { p[0] = -p[0]; p[1] = -p[1] }
        }
        val (ax, ay) = end(-1)
        val (bx, by) = end(1)
        val length = hypot(bx - ax, by - ay)
        // The view runs along this axis.
        if (length < 24f) return
        val center = screen(DoubleArray(3))
        val mid = end(0)
        var nx = -(by - ay) / length
        var ny = (bx - ax) / length
        if (nx * (mid.first - center.first) + ny * (mid.second - center.second) < 0) { nx = -nx; ny = -ny }
        val metrics = texts.map { shaper.measure(it, tickStyle) }
        val gap = theme.tickLength + 3f
        val tick = theme.tick.takeIf { it.visible }?.let { Stroke(it.color, it.width) }
        val marks = ArrayList<Float>()
        // Neighbors must not touch, so a short axis shows every second label, every third one, and so on.
        val room = if (places.size < 2) length else (abs(places[1] - places[0]) / size[axis]).toFloat() * length
        val need = metrics.maxOfOrNull { minOf((it.width + 4f) / maxOf(abs(bx - ax) / length, 1e-3f), it.height / maxOf(abs(by - ay) / length, 1e-3f)) } ?: 0f
        val every = maxOf(1, ceil(need / maxOf(room, 1f)).toInt())
        for ((i, place) in places.withIndex()) {
            p[axis] = place
            val (x, y) = screen(p)
            marks += x; marks += y; marks += x + nx * theme.tickLength; marks += y + ny * theme.tickLength
            if (i % every == 0) beside(texts[i], x + nx * gap, y + ny * gap, nx, ny, tickStyle).let { if (claim(it.bounds())) items += it }
        }
        if (tick != null && marks.isNotEmpty()) items += PolylineBatch(marks.toFloatArray(), IntArray(marks.size / 4) { it * 2 }, tick)
        val title = spec.axes[axis].title ?: return
        val deep = gap + (metrics.maxOfOrNull { abs(nx) * it.width + abs(ny) * it.height } ?: 0f) + 4f
        items += beside(title, mid.first + nx * deep, mid.second + ny * deep, nx, ny, theme.typography.axisTitle)
    }

    private val taken = ArrayList<SceneRect>()

    /** Takes the place [r] for a label. False when another label is there, as where two axes meet. */
    private fun claim(r: SceneRect): Boolean {
        if (taken.any { it.left < r.right + 2f && r.left < it.right + 2f && it.top < r.bottom && r.top < it.bottom }) return false
        taken += r
        return true
    }

    /** [text] next to the point ([x], [y]), on the side that ([nx], [ny]) points to. */
    private fun beside(text: String, x: Float, y: Float, nx: Float, ny: Float, style: TextStyle): TextRun {
        val m = shaper.measure(text, style)
        val align = when { nx > 0.35f -> TextAnchor.Horizontal.Start; nx < -0.35f -> TextAnchor.Horizontal.End; else -> TextAnchor.Horizontal.Center }
        return TextRun(text, x, y + ny * m.height / 2 + (m.ascent - m.descent) / 2, style, m, align)
    }

    private fun screen(p: DoubleArray): Pair<Float, Float> {
        projector.project(p[0], p[1], p[2], out)
        return out[0].toFloat() to out[1].toFloat()
    }

    /** A triangle, a line piece or a point. [corners] holds its screen points. */
    private class Shape(val depth: Double, val corners: FloatArray, val color: Int, val width: Float)

    private fun boxed(layer: Layer3D) = DoubleArray(layer.points.size) { (scales[it % 3].map(layer.points[it]) - 0.5) * size[it % 3] }

    // The screen x, the screen y and the depth of each vertex.
    private fun projected(box: DoubleArray) = DoubleArray(box.size).also { at ->
        for (i in 0 until box.size / 3) projector.project(box[i * 3], box[i * 3 + 1], box[i * 3 + 2], at, i * 3)
    }

    private fun Layer3D.isPlaced(i: Int) = points[i * 3].isFinite() && points[i * 3 + 1].isFinite() && points[i * 3 + 2].isFinite()

    private fun marks(pixelScale: Float): List<SceneItem> {
        // Nothing else in a scene can show a cloud.
        if (spec.layers.any { it is Layer3D.Volume }) return rendered(SoftwareRenderer3D(), pixelScale).orEmpty()
        val shapes = ArrayList<Shape>()
        for ((index, layer) in spec.layers.withIndex()) {
            val n = layer.points.size / 3
            val box = boxed(layer)
            val at = projected(box)
            when (layer) {
                is Layer3D.Volume -> {}
                is Layer3D.Triangles -> triangles(layer, box, at, { layer.isPlaced(it) }, shapes)
                is Layer3D.Points -> for (i in 0 until n) if (layer.isPlaced(i)) {
                    val corner = floatArrayOf(at[i * 3].toFloat(), at[i * 3 + 1].toFloat())
                    shapes += Shape(at[i * 3 + 2] - NEARER, corner, layout.colorOf(index, i).argb, layer.size ?: theme.pointSize)
                }
                is Layer3D.Line -> {
                    val color = layout.colorOf(index, 0).argb
                    for (i in 1 until n) if (layer.isPlaced(i - 1) && layer.isPlaced(i)) {
                        val a = i * 3 - 3; val b = i * 3
                        val ends = floatArrayOf(at[a].toFloat(), at[a + 1].toFloat(), at[b].toFloat(), at[b + 1].toFloat())
                        shapes += Shape((at[a + 2] + at[b + 2]) / 2 - NEARER, ends, color, layer.width ?: theme.lineWidth)
                    }
                }
            }
        }
        shapes.sortByDescending { it.depth }
        return batches(shapes)
    }

    private fun rendered(renderer: Renderer3D, pixelScale: Float): List<SceneItem>? {
        val shapes = spec.shapes?.takeIf { it.first == theme }?.second ?: shapes().also { spec.shapes = theme to it }
        val w = ceil(width * pixelScale).toInt()
        val h = ceil(height * pixelScale).toInt()
        if (w <= 0 || h <= 0) return null
        // The picture ends on a whole pixel, which can be a little outside of the scene.
        val matrix = projector.clipMatrix(w / pixelScale, h / pixelScale)
        val pixels = renderer.render(Frame3D(shapes, w, h, pixelScale, matrix, FloatArray(3) { toward[it].toFloat() })) ?: return null
        return listOf(RasterImage(pixels, w, h, SceneRect(0f, 0f, w / pixelScale, h / pixelScale), smooth = true))
    }

    /** The marks with their data in box units, for a [Renderer3D]. They do not depend on the view. */
    private fun shapes(): Shapes3D {
        val meshes = ArrayList<Mesh3D>()
        val points = ArrayList<Points3D>()
        val lines = ArrayList<Segments3D>()
        val volumes = ArrayList<Volume3D>()
        for ((index, layer) in spec.layers.withIndex()) {
            val n = layer.points.size / 3
            val box = boxed(layer)
            when (layer) {
                is Layer3D.Volume -> volumes += volume(layer, box)
                is Layer3D.Triangles -> {
                    val map = layer.colormap ?: theme.colormap
                    val isWhole = (0 until n).all { layer.isPlaced(it) }
                    val kept = if (isWhole) layer.indices else {
                        val ok = layer.indices.indices.step(3).filter { t -> (0 until 3).all { layer.isPlaced(layer.indices[t + it]) } }
                        IntArray(ok.size * 3) { layer.indices[ok[it / 3] + it % 3] }
                    }
                    meshes += Mesh3D(
                        // No triangle uses a vertex without a place, and zero keeps it out of the way of the GPU.
                        FloatArray(box.size) { i -> box[i].toFloat().let { if (it.isFinite()) it else 0f } },
                        if (layer.lit) normals(box, layer.indices) { layer.isPlaced(it) }.let { d -> FloatArray(d.size) { d[it].toFloat() } } else null,
                        IntArray(n) { i -> if (layer.isPlaced(i)) (layer.color ?: map.map(scales[2].map(layer.points[i * 3 + 2]))).argb else 0 },
                        kept,
                    )
                }
                is Layer3D.Points -> {
                    val shown = (0 until n).filter { layer.isPlaced(it) }
                    points += Points3D(
                        FloatArray(shown.size * 3) { box[shown[it / 3] * 3 + it % 3].toFloat() }, IntArray(shown.size) { layout.colorOf(index, shown[it]).argb }, layer.size ?: theme.pointSize,
                    )
                }
                is Layer3D.Line -> {
                    val shown = (1 until n).filter { layer.isPlaced(it - 1) && layer.isPlaced(it) }
                    lines += Segments3D(
                        FloatArray(shown.size * 6) { box[(shown[it / 6] - 1) * 3 + it % 6].toFloat() }, layout.colorOf(index, 0).argb, layer.width ?: theme.lineWidth,
                    )
                }
            }
        }
        return Shapes3D(meshes, points, lines, volumes)
    }

    private fun volume(layer: Layer3D.Volume, box: DoubleArray): Volume3D {
        val cube = layer.cube
        val map = layer.colormap ?: theme.colormap
        // Three steps for two cells of the longest side, and never so few that the steps show.
        val steps = (maxOf(cube.columns, cube.rows, cube.layers) * 3 / 2).coerceIn(96, 512)
        val opacities = FloatArray(256) { i ->
            val whole = layer.opacity(i / 255.0)
            require(whole in 0.0..1.0) { "the opacity of a volume must be from 0 to 1, got $whole" }
            (1 - (1 - whole).pow(1.0 / steps)).toFloat()
        }
        return Volume3D(
            FloatArray(3) { box[it].toFloat() }, FloatArray(3) { box[it + 3].toFloat() }, cube.columns, cube.rows, cube.layers,
            FloatArray(cube.values.size) { i -> cube.values[i].let { if (it.isFinite()) ((it - layer.low) / (layer.high - layer.low)).toFloat().coerceIn(0f, 1f) else Float.NaN } },
            IntArray(256) { map.map(it / 255.0).argb }, opacities, ((0 until 3).maxOf { box[it + 3] - box[it] } / steps).toFloat(),
        )
    }

    fun hit(px: Float, py: Float, radius: Float): PlotHit? {
        val index = spec.hits?.takeIf { it.view == projector.view && it.panel == panel }
            ?: HitIndex(projector.view, panel, spec.layers, spec.layers.map { projected(boxed(it)) }) { layer, i -> layer.isPlaced(i) }.also { spec.hits = it }
        val placed = index.placed
        var cover = Double.POSITIVE_INFINITY
        var hit: PlotHit? = null
        index.near(px, py) { l, t ->
            val layer = spec.layers[l] as Layer3D.Triangles
            val at = placed[l]
            val a = layer.indices[t]; val b = layer.indices[t + 1]; val c = layer.indices[t + 2]
            // The shares of the three corners at the pointer. All are positive inside the triangle.
            val ax = at[a * 3]; val ay = at[a * 3 + 1]
            val ux = at[b * 3] - ax; val uy = at[b * 3 + 1] - ay
            val vx = at[c * 3] - ax; val vy = at[c * 3 + 1] - ay
            val area = ux * vy - uy * vx
            if (abs(area) < 1e-9) return@near
            val wb = ((px - ax) * vy - (py - ay) * vx) / area
            val wc = (ux * (py - ay) - uy * (px - ax)) / area
            val wa = 1 - wb - wc
            // The small slack keeps a pointer exactly on a shared edge from falling between two triangles.
            if (wa < -1e-6 || wb < -1e-6 || wc < -1e-6) return@near
            val depth = wa * at[a * 3 + 2] + wb * at[b * 3 + 2] + wc * at[c * 3 + 2]
            if (depth >= cover) return@near
            cover = depth
            val value = DoubleArray(3) { wa * layer.points[a * 3 + it] + wb * layer.points[b * 3 + it] + wc * layer.points[c * 3 + it] }
            val row = if (wa >= wb && wa >= wc) a else if (wb >= wc) b else c
            hit = PlotHit(MarkKey(nameOf(l), row.toString()), row, px, py, 0f, describe(l, row, value))
        }
        var nearest = radius
        for ((l, layer) in spec.layers.withIndex()) {
            if (layer is Layer3D.Triangles || layer is Layer3D.Volume) continue
            val at = placed[l]
            for (i in 0 until layer.points.size / 3) {
                if (!layer.isPlaced(i)) continue
                val d = hypot(at[i * 3].toFloat() - px, at[i * 3 + 1].toFloat() - py)
                if (d > nearest || at[i * 3 + 2] - NEARER > cover) continue
                nearest = d
                val text = describe(l, i, DoubleArray(3) { layer.points[i * 3 + it] })
                hit = PlotHit(MarkKey(nameOf(l), i.toString()), i, at[i * 3].toFloat(), at[i * 3 + 1].toFloat(), d, text)
            }
        }
        return hit
    }

    private fun nameOf(index: Int) = spec.layers[index].name ?: "layer ${index + 1}"

    private fun describe(index: Int, row: Int, value: DoubleArray): String {
        val layer = spec.layers[index]
        val parts = List(3) { axis -> "${spec.axes[axis].title ?: "xyz"[axis]} ${(spec.axes[axis].format?.inLocale(symbols) ?: NumberFormat.significant(4, symbols)).format(value[axis])}" }
        val extra = (layer as? Layer3D.Points)?.let { p -> p.levels?.get(row) ?: p.values?.get(row)?.let { NumberFormat.significant(4, symbols).format(it) } }
        return listOfNotNull(layer.name, extra?.ifEmpty { null }).joinToString(" ").let { if (it.isEmpty()) "" else "$it: " } + parts.joinToString()
    }

    private fun triangles(layer: Layer3D.Triangles, box: DoubleArray, at: DoubleArray, ok: (Int) -> Boolean, shapes: MutableList<Shape>) {
        val normals = if (layer.lit) normals(box, layer.indices, ok) else null
        val map = layer.colormap ?: theme.colormap
        val colors = IntArray(box.size / 3) { i ->
            val base = layer.color ?: map.map(scales[2].map(layer.points[i * 3 + 2]))
            if (normals == null) base.argb else shade(base, normals, i * 3).argb
        }
        for (t in layer.indices.indices step 3) {
            val a = layer.indices[t]; val b = layer.indices[t + 1]; val c = layer.indices[t + 2]
            if (!ok(a) || !ok(b) || !ok(c)) continue
            val color = mean(colors[a], colors[b], colors[c])
            val corners = floatArrayOf(
                at[a * 3].toFloat(), at[a * 3 + 1].toFloat(), at[b * 3].toFloat(), at[b * 3 + 1].toFloat(), at[c * 3].toFloat(), at[c * 3 + 1].toFloat(),
            )
            // Neighbors overlap a little, so the background does not show through their shared edge.
            if (color ushr 24 == 255) grow(corners, OVERLAP)
            shapes += Shape((at[a * 3 + 2] + at[b * 3 + 2] + at[c * 3 + 2]) / 3, corners, color, 0f)
        }
    }

    /** One unit normal for each vertex: the mean of its triangles, weighted by their areas. */
    private fun normals(box: DoubleArray, indices: IntArray, ok: (Int) -> Boolean): DoubleArray {
        val n = DoubleArray(box.size)
        for (t in indices.indices step 3) {
            val a = indices[t]; val b = indices[t + 1]; val c = indices[t + 2]
            if (!ok(a) || !ok(b) || !ok(c)) continue
            val ux = box[b * 3] - box[a * 3]; val uy = box[b * 3 + 1] - box[a * 3 + 1]; val uz = box[b * 3 + 2] - box[a * 3 + 2]
            val vx = box[c * 3] - box[a * 3]; val vy = box[c * 3 + 1] - box[a * 3 + 1]; val vz = box[c * 3 + 2] - box[a * 3 + 2]
            for (v in intArrayOf(a, b, c)) {
                n[v * 3] += uy * vz - uz * vy; n[v * 3 + 1] += uz * vx - ux * vz; n[v * 3 + 2] += ux * vy - uy * vx
            }
        }
        for (i in n.indices step 3) {
            val length = sqrt(n[i] * n[i] + n[i + 1] * n[i + 1] + n[i + 2] * n[i + 2])
            if (length > 0) { n[i] /= length; n[i + 1] /= length; n[i + 2] /= length }
        }
        return n
    }

    /** Both sides of a mesh catch the light, which shines from the viewer. */
    private fun shade(base: PlotColor, normals: DoubleArray, at: Int): PlotColor {
        val facing = abs(normals[at] * toward[0] + normals[at + 1] * toward[1] + normals[at + 2] * toward[2]).coerceAtMost(1.0)
        val light = 0.5 + 0.5 * facing
        val shine = 0.12 * facing.pow(30)
        fun channel(v: Int) = (v * light * (1 - shine) + 255 * shine).roundToInt().coerceIn(0, 255)
        return PlotColor.of(channel(base.red), channel(base.green), channel(base.blue), base.alpha)
    }

    /** Turns neighbors of one kind and one look into one batch, in the order of [shapes]. */
    private fun batches(shapes: List<Shape>): List<SceneItem> {
        val items = ArrayList<SceneItem>()
        var from = 0
        while (from < shapes.size) {
            val first = shapes[from]
            val kind = first.corners.size
            var to = from + 1
            while (to < shapes.size && shapes[to].corners.size == kind && (kind != 4 || (shapes[to].color == first.color && shapes[to].width == first.width))) to++
            val run = shapes.subList(from, to)
            val points = FloatArray(run.size * kind) { run[it / kind].corners[it % kind] }
            items += when (kind) {
                6 -> TriangleMesh(points, IntArray(run.size * 3) { run[it / 3].color })
                4 -> PolylineBatch(points, IntArray(run.size) { it * 2 }, Stroke(PlotColor(first.color), first.width, LineCap.Round))
                else -> PointBatch(MarkerShape.Circle, points, FloatArray(run.size) { run[it].width }, IntArray(run.size) { run[it].color })
            }
            from = to
        }
        return items
    }

    private fun mean(a: Int, b: Int, c: Int): Int {
        fun part(shift: Int) = (((a ushr shift) and 255) + ((b ushr shift) and 255) + ((c ushr shift) and 255) + 1) / 3 shl shift
        return part(24) or part(16) or part(8) or part(0)
    }

    private fun rect(r: SceneRect) = ScenePath.build { moveTo(r.left, r.top); lineTo(r.right, r.top); lineTo(r.right, r.bottom); lineTo(r.left, r.bottom); close() }

    private companion object {
        /** How far each edge of a triangle moves out, in pixels. */
        const val OVERLAP = 0.35f

        /** Moves points and lines toward the viewer, so a surface that they lie on does not cover them. */
        const val NEARER = 0.01
    }
}

/**
 * Moves each edge of the triangle [c] (three x, y pairs) out by [by]. A corner moves at most three times as far. So a needle
 * gets wider at its blunt corner, and its sharp corners do not run away. A triangle with no area stays as it is.
 */
internal fun grow(c: FloatArray, by: Float) {
    val area = (c[2] - c[0]) * (c[5] - c[1]) - (c[3] - c[1]) * (c[4] - c[0])
    if (abs(area) < 1e-6f) return
    val side = if (area > 0) 1f else -1f
    // The unit normal of the edge from corner i to the next one, pointing out.
    val nx = FloatArray(3)
    val ny = FloatArray(3)
    for (i in 0 until 3) {
        val j = (i + 1) % 3
        val dx = c[j * 2] - c[i * 2]
        val dy = c[j * 2 + 1] - c[i * 2 + 1]
        val length = hypot(dx, dy)
        nx[i] = dy / length * side
        ny[i] = -dx / length * side
    }
    for (i in 0 until 3) {
        val before = (i + 2) % 3
        val sx = nx[i] + nx[before]
        val sy = ny[i] + ny[before]
        val reach = 1f + nx[i] * nx[before] + ny[i] * ny[before]
        val length = hypot(sx, sy)
        val far = if (length < 1e-6f) 0f else minOf(length / maxOf(reach, 1e-6f), 3f) * by / length
        c[i * 2] += sx * far
        c[i * 2 + 1] += sy * far
    }
}
