/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PixelAxis
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.text.TextMetrics
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class SceneTest {
    @Test
    fun aMicrosecondWindowOverEpochNanosecondsDrawsASmoothLine() {
        val start = 1_767_225_600_000_000_000L
        val scale = TimeScale(start, start + 1_000L, EpochUnit.Nanoseconds)
        val axis = PixelAxis(0f, 1000f)
        // One point per nanosecond: each must land one pixel to the right of the last one.
        val xs = FloatArray(1001) { axis.toPixel(scale.map(start + it)) }
        for (i in 1 until xs.size) {
            assertTrue(abs(xs[i] - xs[i - 1] - 1f) < 1e-3f, "step $i is ${xs[i] - xs[i - 1]}")
        }
        // The naive way, a Double of the epoch value, collapses: steps of 0 or 256 ns.
        val naive = DoubleArray(1001) { (start + it).toDouble() }
        assertTrue(naive.toList().zipWithNext().any { (a, b) -> a == b })
    }

    @Test
    fun theDumpIsStable() {
        val scene = Scene(
            400f, 300f,
            listOf(
                Layer(
                    "grid",
                    listOf(PolylineBatch(floatArrayOf(0f, 100f, 400f, 100f, 0f, 200f, 400f, 200f), intArrayOf(0, 2), Stroke(PlotColor.rgb(0xDDDDDD), 0.5f))),
                    version = 1,
                ),
                Layer(
                    "marks",
                    listOf(
                        PointBatch(MarkerShape.Circle, floatArrayOf(10f, 20f, 30.333f, 40f), floatArrayOf(6f), intArrayOf(PlotColor.rgb(0x2C29E2).argb)),
                        RectBatch(floatArrayOf(50f, 100f, 70f, 300f, 80f, 150f, 100f, 300f), intArrayOf(PlotColor.rgb(0xEB6C0E).argb), radii = floatArrayOf(2f)),
                        PathItem(ScenePath.build { moveTo(0f, 0f); lineTo(10f, 10f); close() }, fill = PlotColor.Black),
                        Group(
                            listOf(SemanticAnchor(SceneRect(50f, 100f, 70f, 300f), "bar", "Apples: 40")),
                            transform = Transform.translate(5f, 0f),
                        ),
                    ),
                    clip = Clip.Rect(SceneRect(0f, 0f, 400f, 300f)),
                    version = 3,
                ),
                Layer(
                    "labels",
                    listOf(TextRun("Steps", 200f, 290f, TextStyle(size = 12f), TextMetrics(36f, 9f, 3f), TextAnchor.Horizontal.Center)),
                    volatile = true,
                ),
            ),
        )
        val expected = """
            scene 400x300
            layer grid version=1
              polylines lines=2 points=4 bounds=[0,100,400,200] stroke=#dddddd w=0.5
            layer marks clip=[0,0,400,300] version=3
              points shape=circle count=2 bounds=[10,20,30.33,40] sizes=6 fills=#2c29e2
              rects count=2 bounds=[50,100,100,300] fills=#eb6c0e radii=2
              path verbs=3 bounds=[0,0,10,10] fill=#000000
              group items=1 transform=(1,0,0,1,5,0)
                anchor role=bar label="Apples: 40" bounds=[50,100,70,300]
            layer labels volatile version=0
              text "Steps" at=200,290 align=Center width=36 size=12 color=#000000
        """.trimIndent() + "\n"
        assertEquals(expected, scene.dump())
        assertEquals(listOf("Apples: 40"), scene.anchors().map { it.label })
    }

    @Test
    fun batchesCheckTheirSizes() {
        assertFailsWith<IllegalArgumentException> {
            PointBatch(MarkerShape.Circle, floatArrayOf(0f, 0f, 1f, 1f), floatArrayOf(1f, 2f, 3f), intArrayOf(0))
        }
        assertFailsWith<IllegalArgumentException> { ScenePath.build { lineTo(1f, 1f) } }
        val lines = PolylineBatch(FloatArray(10), intArrayOf(0, 3), Stroke(PlotColor.Black))
        assertEquals(3, lines.lineLength(0))
        assertEquals(2, lines.lineLength(1))
    }

    @Test
    fun transformsCompose() {
        val t = Transform.scale(2f).then(Transform.translate(10f, 5f))
        assertEquals(12f, t.mapX(1f, 1f))
        assertEquals(7f, t.mapY(1f, 1f))
        val r = Transform.rotate(90f)
        assertTrue(abs(r.mapX(1f, 0f)) < 1e-6f && abs(r.mapY(1f, 0f) - 1f) < 1e-6f)
    }
}
