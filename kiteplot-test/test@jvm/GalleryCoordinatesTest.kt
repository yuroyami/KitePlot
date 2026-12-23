/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.FrequencyResponse
import io.github.yuroyami.kiteplot.ParallelAxis
import io.github.yuroyami.kiteplot.Variable
import io.github.yuroyami.kiteplot.bodePlot
import io.github.yuroyami.kiteplot.correlationMatrix
import io.github.yuroyami.kiteplot.nichols
import io.github.yuroyami.kiteplot.nyquist
import io.github.yuroyami.kiteplot.pairPlot
import io.github.yuroyami.kiteplot.parallel
import io.github.yuroyami.kiteplot.pictogram
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.smithChart
import io.github.yuroyami.kiteplot.ternary
import io.github.yuroyami.kiteplot.waffle
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test

@OptIn(ExperimentalKitePlotApi::class)
class GalleryCoordinatesTest {
    private val goldens = GoldenImages.fromEnvironment("goldens")
    private fun save(name: String, width: Float = 400f, chart: CartesianScope.() -> Unit) = goldens.assertMatches(name, plot(chart).toScene(width, 360f))

    private class Row(val kind: String, val v: List<Double>)

    private val rows = Random(9).let { r ->
        List(60) { i ->
            val k = i % 3
            val a = k * 2.0 + r.nextDouble() + r.nextDouble()
            Row("kind ${"ABC"[k]}", listOf(a, 10 - 1.5 * a + r.nextDouble(0.0, 2.0), r.nextDouble(0.0, 5.0), 100 * a + 80 * r.nextDouble()))
        }
    }
    private val names = listOf("length", "width", "age", "mass")

    // 4 / (1 + jw)^3, a stable loop.
    private val response = List(200) { i ->
        val w = 10.0.pow(-2 + 4 * i / 199.0)
        var re = 4.0
        var im = 0.0
        repeat(3) { val d = 1 + w * w; val r = (re + im * w) / d; im = (im - re * w) / d; re = r }
        FrequencyResponse(w, re, im)
    }

    @Test
    fun writeTheGallery() {
        val r = Random(2)
        val soils = List(50) { listOf(r.nextDouble(), r.nextDouble().pow(2), r.nextDouble()) }
        save("ternary") { ternary("Sand", "Silt", "Clay") { point(soils, { it[0] }, { it[1] }, { it[2] }) } }
        save("ternary-contour") { ternary("A", "B", "C") { contour(filled = true) { a, b, c -> a * b * c + 0.05 * a } } }
        save("parallel", 480f) { parallel(rows, names.indices.map { k -> ParallelAxis(names[k]) { it.v[k] } }) { colorBy { it.kind } } }
        save("smith") { smithChart { line(List(80) { it / 79.0 }, { 0.4 + 1.2 * it }, { -2 + 4.5 * it }); point(listOf(0), { 1.0 }, { 0.0 }) } }
        save("nyquist") { nyquist(response) }
        save("nichols") { nichols(response) }
        save("correlation") { correlationMatrix(rows, names.indices.map { k -> Variable(names[k]) { it.v[k] } }) }
        goldens.assertMatches("pictogram", plot { pictogram(listOf("Bus" to 62.0, "Bike" to 38.0, "Walk" to 25.0), { it.second }, { it.first }, unit = 10.0) }.toScene(400f, 220f))
        goldens.assertMatches("waffle", plot { waffle(listOf("Rent" to 38.0, "Food" to 27.0, "Travel" to 21.0, "Fun" to 14.0), { it.second }, { it.first }) }.toScene(400f, 300f))
        goldens.assertMatches("bode", bodePlot(response).toScene(480f, 400f))
        goldens.assertMatches("pairs", pairPlot(rows, names.indices.map { k -> Variable<Row>(names[k]) { it.v[k] } }, group = { it.kind }).toScene(600f, 560f))
    }
}
