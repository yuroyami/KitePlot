/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.svg

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalKitePlotApi::class)
class MeshOutlineTest {
    private val red = 0xFFFF0000.toInt()

    // The loops of the only path, each as x, y pairs.
    private fun loops(vertices: FloatArray): List<List<Double>> {
        val scene = Scene(100f, 100f, listOf(Layer("marks", listOf(TriangleMesh(vertices, IntArray(vertices.size / 2) { red })))))
        val d = Regex("<path d=\"([^\"]*)\"").findAll(SvgRenderer.render(scene)).single().groupValues[1]
        return d.split('Z').filter { it.isNotEmpty() }.map { loop -> Regex("-?[0-9.]+").findAll(loop).map { it.value.toDouble() }.toList() }
    }

    private fun side(ax: Double, ay: Double, bx: Double, by: Double, x: Double, y: Double) = (bx - ax) * (y - ay) - (by - ay) * (x - ax)

    private fun winding(loops: List<List<Double>>, x: Double, y: Double): Int = loops.sumOf { p ->
        (p.indices step 2).sumOf { i ->
            val j = (i + 2) % p.size
            val s = side(p[i], p[i + 1], p[j], p[j + 1], x, y)
            if (p[i + 1] <= y && p[j + 1] > y && s > 0) 1 else if (p[i + 1] > y && p[j + 1] <= y && s < 0) -1 else 0
        }
    }

    @Test
    fun aGridOfOneColorIsOneRectangle() {
        val v = ArrayList<Float>()
        for (r in 0 until 10) for (c in 0 until 10) {
            val (x, y) = c * 5f to r * 5f
            v += listOf(x, y, x + 5, y, x, y + 5, x + 5, y, x + 5, y + 5, x, y + 5)
        }
        assertEquals(setOf(0.0 to 0.0, 50.0 to 0.0, 50.0 to 50.0, 0.0 to 50.0), loops(v.toFloatArray()).single().chunked(2) { it[0] to it[1] }.toSet())
    }

    @Test
    fun theOutlineCoversTheAreaOfTheTriangles() {
        val random = Random(5)
        repeat(150) {
            // Corners on a coarse grid, so many triangles share edges, overlap, or turn the other way.
            val v = FloatArray(6 * random.nextInt(1, 25)) { random.nextInt(0, 7) * 10f }
            val loops = if (v.toList().chunked(6).all { side(it[0].toDouble(), it[1].toDouble(), it[2].toDouble(), it[3].toDouble(), it[4].toDouble(), it[5].toDouble()) == 0.0 }) emptyList() else loops(v)
            repeat(100) {
                val x = random.nextDouble(0.0, 60.0)
                val y = random.nextDouble(0.0, 60.0)
                val covered = v.toList().chunked(6).any { t ->
                    val p = t.map { it.toDouble() }
                    val s = listOf(side(p[0], p[1], p[2], p[3], x, y), side(p[2], p[3], p[4], p[5], x, y), side(p[4], p[5], p[0], p[1], x, y))
                    s.all { it > 0 } || s.all { it < 0 }
                }
                assertEquals(covered, winding(loops, x, y) != 0, "at $x, $y of ${v.toList()}")
            }
        }
    }
}
