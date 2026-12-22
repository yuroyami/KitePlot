/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.BlendMode
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Fill
import io.github.yuroyami.kiteplot.scene.GradientPolyline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Layer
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
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.scene.TriangleMesh

/**
 * One scene that uses everything a renderer must draw, except text. Draw [scene] with two renderers and compare
 * them cell by cell: each of the [cells] shows one feature, so a difference names what is wrong.
 */
public object ConformanceScene {
    /** The part of the scene that shows the feature [name]. */
    public class Cell(public val name: String, public val area: SceneRect)

    private const val SIDE = 60f
    private const val COLUMNS = 5

    private val blue = PlotColor.rgb(0x2563EB)
    private val red = PlotColor.rgb(0xDC2626)
    private val green = PlotColor.rgb(0x16A34A)

    // Each feature draws in a cell from (0, 0) to (60, 60).
    private val features: List<Pair<String, Layer>> = listOf(
        "curves" to layer(
            PathItem(ScenePath.build { moveTo(8f, 50f); quadTo(30f, -10f, 52f, 50f); close() }, fill = blue),
            PathItem(ScenePath.build { moveTo(8f, 30f); cubicTo(20f, 0f, 40f, 60f, 52f, 30f) }, stroke = Stroke(red, 3f)),
        ),
        "gradient fill" to layer(
            PathItem(rectangle(8f, 8f, 52f, 52f), Fill.LinearGradient(0f, 14f, 0f, 46f, floatArrayOf(0f, 0.5f, 1f), intArrayOf(blue.argb, green.argb, blue.withAlpha(0f).argb))),
        ),
        "slanted gradient" to layer(
            PathItem(rectangle(8f, 8f, 52f, 52f), Fill.LinearGradient(12f, 12f, 48f, 40f, floatArrayOf(0f, 1f), intArrayOf(red.argb, blue.argb))),
        ),
        "caps and joins" to layer(
            zigzag(12f, Stroke(blue, 6f, LineCap.Butt, LineJoin.Miter)),
            zigzag(30f, Stroke(red, 6f, LineCap.Round, LineJoin.Round)),
            zigzag(48f, Stroke(green, 6f, LineCap.Square, LineJoin.Bevel)),
        ),
        "miter limit" to layer(
            PolylineBatch(floatArrayOf(10f, 50f, 30f, 16f, 50f, 50f), intArrayOf(0), Stroke(blue, 5f, join = LineJoin.Miter)),
            PolylineBatch(floatArrayOf(24f, 55f, 30f, 32f, 36f, 55f), intArrayOf(0), Stroke(red, 3f, join = LineJoin.Miter)),
        ),
        "dashes" to layer(
            PolylineBatch(floatArrayOf(6f, 15f, 54f, 15f), intArrayOf(0), Stroke(blue, 4f, dash = floatArrayOf(8f, 4f))),
            // An odd number of lengths repeats: 7 on, 7 off.
            PolylineBatch(floatArrayOf(6f, 30f, 54f, 30f), intArrayOf(0), Stroke(red, 4f, dash = floatArrayOf(7f))),
            PolylineBatch(floatArrayOf(6f, 45f, 54f, 45f), intArrayOf(0), Stroke(green, 4f, dash = floatArrayOf(8f, 4f), dashPhase = 5f)),
        ),
        "two lines in one batch" to layer(
            PolylineBatch(floatArrayOf(8f, 10f, 50f, 20f, 8f, 40f, 30f, 50f, 52f, 40f), intArrayOf(0, 2), Stroke(blue, 2f)),
        ),
        "gradient line" to layer(
            GradientPolyline(floatArrayOf(8f, 50f, 20f, 14f, 40f, 46f, 52f, 10f), intArrayOf(blue.argb, red.argb, green.argb, blue.argb), 5f),
        ),
        "markers" to layer(*markers(null)),
        "outlined markers" to layer(*markers(Stroke(PlotColor.Black, 1.5f, join = LineJoin.Miter))),
        "rectangles" to layer(
            // The second one has its corners in the other order.
            RectBatch(floatArrayOf(6f, 6f, 26f, 54f, 54f, 54f, 34f, 20f), intArrayOf(blue.argb, green.argb)),
        ),
        "round corners" to layer(
            RectBatch(floatArrayOf(8f, 8f, 28f, 52f, 34f, 20f, 52f, 52f), intArrayOf(blue.argb), floatArrayOf(6f, 40f), Stroke(red, 2f)),
        ),
        "mesh" to layer(
            TriangleMesh(floatArrayOf(8f, 8f, 52f, 8f, 52f, 52f, 8f, 52f), IntArray(4) { blue.withAlpha(0.5f).argb }, intArrayOf(0, 1, 2, 0, 3, 2)),
        ),
        "pixels" to layer(image(smooth = false)),
        "smooth pixels" to layer(image(smooth = true)),
        "clipped rectangle" to Layer(
            "", listOf(RectBatch(floatArrayOf(0f, 0f, 60f, 60f), intArrayOf(blue.argb))), clip = Clip.Rect(SceneRect(-14f, -14f, 14f, 14f)),
            // The clip turns and moves with the layer.
            transform = Transform.rotate(30f).then(Transform.translate(30f, 30f)),
        ),
        "clipped shape" to Layer(
            "", listOf(RectBatch(floatArrayOf(0f, 0f, 60f, 60f), intArrayOf(red.argb))),
            clip = Clip.Shape(ScenePath.build { moveTo(30f, 6f); lineTo(54f, 50f); lineTo(6f, 50f); close() }),
        ),
        "opacity of a group" to layer(
            Group(listOf(RectBatch(floatArrayOf(8f, 8f, 40f, 40f), intArrayOf(blue.argb)), RectBatch(floatArrayOf(20f, 20f, 52f, 52f), intArrayOf(red.argb))), opacity = 0.5f),
        ),
        "nested groups" to layer(
            Group(
                listOf(Group(listOf(RectBatch(floatArrayOf(-5f, -5f, 5f, 5f), intArrayOf(green.argb))), Transform.rotate(45f), opacity = 0.6f)),
                Transform.scale(3f, 2f).then(Transform.translate(30f, 30f)), Clip.Rect(SceneRect(-6f, -20f, 20f, 20f)),
            ),
        ),
        "multiply" to Layer(
            // The two squares do not blend with each other, only with the band under the layer.
            "", listOf(RectBatch(floatArrayOf(8f, 8f, 40f, 40f), intArrayOf(PlotColor.rgb(0xF59E0B).argb)), RectBatch(floatArrayOf(20f, 20f, 52f, 52f), intArrayOf(PlotColor.rgb(0x67E8F9).argb))),
            blend = BlendMode.Multiply,
        ),
    )

    /** One cell for each feature. */
    public val cells: List<Cell> = features.mapIndexed { i, (name, _) ->
        val x = i % COLUMNS * SIDE
        val y = i / COLUMNS * SIDE
        Cell(name, SceneRect(x, y, x + SIDE, y + SIDE))
    }

    /** The scene with all features on a white ground, with a gray band under each cell so opacity shows. */
    public val scene: Scene = Scene(
        COLUMNS * SIDE, (features.size + COLUMNS - 1) / COLUMNS * SIDE,
        buildList {
            val bands = FloatArray(cells.size * 4)
            for ((i, cell) in cells.withIndex()) {
                bands[i * 4] = cell.area.left; bands[i * 4 + 1] = cell.area.top + 24f
                bands[i * 4 + 2] = cell.area.right; bands[i * 4 + 3] = cell.area.top + 36f
            }
            add(Layer("ground", listOf(RectBatch(bands, intArrayOf(PlotColor.rgb(0xCBD5E1).argb)))))
            for ((i, feature) in features.withIndex()) {
                val l = feature.second
                val move = Transform.translate(cells[i].area.left, cells[i].area.top)
                add(Layer(feature.first.replace(' ', '-'), l.items, l.clip, l.transform.then(move), l.opacity, l.blend))
            }
        },
    )

    private fun layer(vararg items: SceneItem) = Layer("", items.toList())

    private fun rectangle(l: Float, t: Float, r: Float, b: Float) = ScenePath.Builder().rect(SceneRect(l, t, r, b)).build()

    private fun zigzag(y: Float, stroke: Stroke) = PolylineBatch(floatArrayOf(12f, y + 5f, 24f, y - 5f, 36f, y + 5f, 48f, y - 5f), intArrayOf(0), stroke)

    private fun markers(stroke: Stroke?): Array<SceneItem> = MarkerShape.Cycle.mapIndexed { i, shape ->
        PointBatch(shape, floatArrayOf(10f + i % 3 * 20f, 10f + i / 3 * 20f), floatArrayOf(10f + i % 2 * 5f), intArrayOf((if (i % 2 == 0) blue else red).argb), stroke)
    }.toTypedArray()

    private fun image(smooth: Boolean): RasterImage {
        val colors = listOf(blue, red, green, PlotColor.Black, blue.withAlpha(0.4f), PlotColor.White)
        // The box does not start or end on a whole unit.
        return RasterImage(IntArray(6) { colors[it].argb }, 3, 2, SceneRect(8.3f, 10.6f, 51.7f, 49.4f), smooth)
    }
}
