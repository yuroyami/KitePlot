/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.test.GoldenImages
import io.github.yuroyami.kiteplot.test.fromEnvironment
import kotlin.random.Random
import kotlin.test.Test

@OptIn(ExperimentalKitePlotApi::class)
class GalleryTreeTest {
    private val goldens = GoldenImages.fromEnvironment("goldens")

    private class Folder(val name: String, val size: Double, val folders: List<Folder> = emptyList())

    private val tree = Random(3).let { rnd ->
        val groups = listOf("Photos", "Music", "Code", "Games", "Mail").mapIndexed { i, name ->
            Folder(name, 0.0, List(3 + i % 3) { j -> Folder("$name $j", 0.0, List(rnd.nextInt(1, 6)) { k -> Folder("${'a' + k}", rnd.nextDouble(1.0, 12.0)) }) })
        }
        treeOf(Folder("Disk", 0.0, groups), { it.folders }, { it.size })
    }

    private fun save(name: String, width: Float, chart: CartesianScope.() -> Unit) = goldens.assertMatches(name, plot(chart).toScene(width, 300f))

    @Test
    fun writeTheGallery() {
        save("treemap", 480f) { treemapChart(tree, { it.name }) }
        save("treemap-nested", 480f) { treemapChart(tree, { it.name }, padding = 0.012) }
        save("icicle", 480f) { icicleChart(tree, { it.name }) }
        save("sunburst", 300f) { sunburstChart(tree, { it.name }) }
        val sets = mapOf("Kotlin" to (0 until 60).toSet(), "Swift" to (40 until 85).toSet(), "Rust" to ((52 until 66) + (80 until 100)).toSet())
        save("venn", 300f) { vennDiagram(sets) }
        save("euler", 300f) { eulerDiagram(sets + ("Compose" to (5 until 20).toSet())) }
        val rnd = Random(8)
        val rows = List(16) { i -> doubleArrayOf(i % 3 * 4 + rnd.nextDouble(), i % 2 + rnd.nextDouble()) }
        save("dendrogram", 480f) { dendrogram(cluster(distances(rows), Linkage.Ward), { "R$it" }) }
        val genes = List(14) { i -> DoubleArray(9) { j -> (if (i % 3 == j % 3) 2.0 else -0.7) + rnd.nextDouble(-0.8, 0.8) } }
        goldens.assertMatches("clustered-heatmap", clusteredHeatmap(genes, List(14) { "Gene $it" }, List(9) { "S$it" }, center = 0.0).toScene(480f, 420f))
        save("circle-packing", 300f) { circlePackingChart(tree, { it.name }) }
    }
}
