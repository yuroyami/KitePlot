/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.hierarchy.Linkage
import io.github.yuroyami.kiteplot.hierarchy.circlePackingChart
import io.github.yuroyami.kiteplot.hierarchy.cluster
import io.github.yuroyami.kiteplot.hierarchy.clusteredHeatmap
import io.github.yuroyami.kiteplot.hierarchy.dendrogram
import io.github.yuroyami.kiteplot.hierarchy.distances
import io.github.yuroyami.kiteplot.hierarchy.icicleChart
import io.github.yuroyami.kiteplot.hierarchy.sunburstChart
import io.github.yuroyami.kiteplot.hierarchy.treemapChart
import io.github.yuroyami.kiteplot.hierarchy.vennDiagram
import io.github.yuroyami.kiteplot.network.Stage
import io.github.yuroyami.kiteplot.network.alluvialChart
import io.github.yuroyami.kiteplot.network.arcDiagram
import io.github.yuroyami.kiteplot.network.chordChart
import io.github.yuroyami.kiteplot.network.networkGraph
import io.github.yuroyami.kiteplot.network.sankeyChart
import io.github.yuroyami.kiteplot.plot
import kotlin.random.Random

fun treemap(): PlotSpec = plot {
    title = "Files on a disk"
    treemapChart(disk, name = { it.name }, padding = 0.01)
}

fun sunburst(): PlotSpec = plot {
    title = "Files on a disk"
    sunburstChart(disk, name = { it.name })
}

fun icicle(): PlotSpec = plot {
    title = "Files on a disk"
    icicleChart(disk, name = { it.name })
}

fun circlePacking(): PlotSpec = plot {
    title = "Files on a disk"
    circlePackingChart(disk, name = { it.name })
}

fun clusterTree(): PlotSpec {
    val some = penguins.filterIndexed { i, _ -> i % 12 == 0 }
    val rows = some.map { doubleArrayOf(it.flipper, it.bill) }
    return plot {
        title = "Penguins of a similar size"
        dendrogram(cluster(distances(rows), Linkage.Ward), name = { row -> some[row].species.take(3) + " $row" })
    }
}

fun geneClusters(): FigureSpec {
    val random = Random(8)
    val genes = List(14) { i -> DoubleArray(9) { j -> (if (i % 3 == j % 3) 2.0 else -0.7) + random.normal(0.0, 0.5) } }
    return clusteredHeatmap(genes, List(14) { "Gene $it" }, List(9) { "S$it" }, title = "Genes in nine samples", center = 0.0)
}

fun sankeyDiagram(): PlotSpec = plot {
    title = "From source to use (TWh)"
    sankeyChart(energy)
}

fun chordDiagram(): PlotSpec = plot {
    title = "Energy between sectors"
    chordChart(energy)
}

fun alluvialDiagram(): PlotSpec {
    val stages = listOf(Stage<Penguin>("Island") { it.island }, Stage("Species") { it.species }, Stage("Mass") { if (it.mass > 4200) "Heavy" else "Light" })
    return plot {
        title = "Penguins by island, species and mass"
        alluvialChart(penguins, stages)
    }
}

fun friendNetwork(): PlotSpec = plot {
    title = "Who writes to whom"
    networkGraph(messages)
}

fun friendArcs(): PlotSpec = plot {
    title = "Who writes to whom"
    arcDiagram(messages)
}

fun vennChart(): PlotSpec = plot {
    title = "Languages that developers use"
    vennDiagram(mapOf("Kotlin" to (0 until 60).toSet(), "Swift" to (40 until 85).toSet(), "Rust" to ((52 until 66) + (80 until 100)).toSet()))
}
