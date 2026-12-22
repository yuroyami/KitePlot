/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.finance

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.test.GoldenImages
import io.github.yuroyami.kiteplot.test.fromEnvironment
import kotlin.random.Random
import kotlin.test.Test

@OptIn(ExperimentalKitePlotApi::class)
class GalleryFinanceTest {
    private val goldens = GoldenImages.fromEnvironment("goldens")
    private val prices = Random(11).let { r -> var v = 100.0; DoubleArray(240) { v += r.nextDouble(-2.4, 2.5); v } }
    private val volume = Random(12).let { r -> DoubleArray(240) { r.nextDouble(10.0, 100.0) } }

    private fun save(name: String, chart: CartesianScope.() -> Unit) = goldens.assertMatches(name, plot(chart).toScene(400f, 260f))

    @Test
    fun writeTheGallery() {
        save("renko") { renkoChart(prices, 3.0) }
        save("kagi") { kagiChart(prices, 5.0) }
        save("point-and-figure") { pointAndFigureChart(prices, 1.5) }
        save("volume-profile") { volumeProfileChart(prices, volume) }
        val rnd = Random(4)
        save("depth") { depthChart(List(40) { Order(100 - 0.1 * (it + 1), rnd.nextDouble(1.0, 9.0)) }, List(40) { Order(100 + 0.1 * (it + 1), rnd.nextDouble(1.0, 9.0)) }) }
    }
}
