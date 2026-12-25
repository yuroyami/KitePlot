# Trees and networks

The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).

## Treemap

![Treemap](treemap.svg)

```kotlin
fun treemap(): PlotSpec = plot {
    title = "Files on a disk"
    treemapChart(disk, name = { it.name }, padding = 0.01)
}
```

## Sunburst

![Sunburst](sunburst.svg)

```kotlin
fun sunburst(): PlotSpec = plot {
    title = "Files on a disk"
    sunburstChart(disk, name = { it.name })
}
```

## Icicle

![Icicle](icicle.svg)

```kotlin
fun icicle(): PlotSpec = plot {
    title = "Files on a disk"
    icicleChart(disk, name = { it.name })
}
```

## Circle packing

![Circle packing](circlePacking.svg)

```kotlin
fun circlePacking(): PlotSpec = plot {
    title = "Files on a disk"
    circlePackingChart(disk, name = { it.name })
}
```

## Dendrogram

![Dendrogram](clusterTree.svg)

```kotlin
fun clusterTree(): PlotSpec {
    val some = penguins.filterIndexed { i, _ -> i % 12 == 0 }
    val rows = some.map { doubleArrayOf(it.flipper, it.bill) }
    return plot {
        title = "Penguins of a similar size"
        dendrogram(cluster(distances(rows), Linkage.Ward), name = { row -> some[row].species.take(3) + " $row" })
    }
}
```

## Clustered heatmap

![Clustered heatmap](geneClusters.svg)

```kotlin
fun geneClusters(): FigureSpec {
    val random = Random(8)
    val genes = List(14) { i -> DoubleArray(9) { j -> (if (i % 3 == j % 3) 2.0 else -0.7) + random.normal(0.0, 0.5) } }
    return clusteredHeatmap(genes, List(14) { "Gene $it" }, List(9) { "S$it" }, title = "Genes in nine samples", center = 0.0)
}
```

## Sankey

![Sankey](sankeyDiagram.svg)

```kotlin
fun sankeyDiagram(): PlotSpec = plot {
    title = "From source to use (TWh)"
    sankeyChart(energy)
}
```

## Chord

![Chord](chordDiagram.svg)

```kotlin
fun chordDiagram(): PlotSpec = plot {
    title = "Energy between sectors"
    chordChart(energy)
}
```

## Alluvial

![Alluvial](alluvialDiagram.svg)

```kotlin
fun alluvialDiagram(): PlotSpec {
    val stages = listOf(Stage<Penguin>("Island") { it.island }, Stage("Species") { it.species }, Stage("Mass") { if (it.mass > 4200) "Heavy" else "Light" })
    return plot {
        title = "Penguins by island, species and mass"
        alluvialChart(penguins, stages)
    }
}
```

## Network

![Network](friendNetwork.svg)

```kotlin
fun friendNetwork(): PlotSpec = plot {
    title = "Who writes to whom"
    networkGraph(messages)
}
```

## Arc diagram

![Arc diagram](friendArcs.svg)

```kotlin
fun friendArcs(): PlotSpec = plot {
    title = "Who writes to whom"
    arcDiagram(messages)
}
```

## Venn

![Venn](vennChart.svg)

```kotlin
fun vennChart(): PlotSpec = plot {
    title = "Languages that developers use"
    vennDiagram(mapOf("Kotlin" to (0 until 60).toSet(), "Swift" to (40 until 85).toSet(), "Rust" to ((52 until 66) + (80 until 100)).toSet()))
}
```
