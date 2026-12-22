/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.test.GoldenImages
import io.github.yuroyami.kiteplot.test.fromEnvironment
import kotlin.random.Random
import kotlin.test.Test

@OptIn(ExperimentalKitePlotApi::class)
class GalleryNetworkTest {
    private val goldens = GoldenImages.fromEnvironment("goldens")

    // Invented numbers.
    private val energy = listOf(
        Link("Solar", "Power", 30.0), Link("Wind", "Power", 45.0), Link("Gas", "Power", 25.0), Link("Gas", "Heat", 35.0), Link("Oil", "Transport", 50.0),
        Link("Power", "Homes", 40.0), Link("Power", "Industry", 45.0), Link("Power", "Transport", 15.0), Link("Heat", "Homes", 25.0), Link("Heat", "Industry", 10.0),
    )
    private val people = Random(6).let { r -> List(26) { val a = r.nextInt(14); Link("P$a", "P${(a + 1 + r.nextInt(if (it % 4 == 0) 12 else 3)) % 14}", r.nextDouble(1.0, 8.0)) } }

    private fun save(name: String, width: Float, chart: CartesianScope.() -> Unit) = goldens.assertMatches(name, plot(chart).toScene(width, 300f))

    @Test
    fun writeTheGallery() {
        save("sankey", 480f) { sankeyChart(energy) }
        save("chord", 300f) { chordChart(energy) }
        save("arc-diagram", 480f) { arcDiagram(people) }
        val rnd = Random(9)
        val trips = List(200) { val c = rnd.nextInt(3); listOf(listOf("North", "South", "East")[c], listOf("Train", "Car", "Bike")[(c + rnd.nextInt(2)) % 3], if (rnd.nextInt(4) > c) "On time" else "Late") }
        save("alluvial", 480f) { alluvialChart(trips, listOf(Stage("Region") { it[0] }, Stage("Way") { it[1] }, Stage("Arrival") { it[2] })) }
        save("network", 300f) { networkGraph(people) }
    }
}
