# Module kiteplot-hierarchy

Charts for data in a tree, such as folders on a disk or a budget with its parts. Also clusters and sets.

```kotlin
val tree = treeOf(rootFolder, children = { it.folders }, value = { it.ownBytes.toDouble() })

plot {
    treemapChart(tree, name = { it.name })
}
```

- `treeOf` builds the tree and adds up the values from the bottom to the top.
- `treemapChart` shows each leaf as a rectangle. `sunburstChart` shows each level as a ring, and `icicleChart` as a row.
  `circlePackingChart` puts circles inside circles.
- `cluster` joins similar rows step by step, and `dendrogram` draws the tree of the joins.
- `vennDiagram` and `eulerDiagram` show what sets have in common.
- `treemap`, `icicle` and `circlePacking` give the places alone, for a chart of your own.

# Package io.github.yuroyami.kiteplot.hierarchy

Trees, clusters and sets, their layouts and their charts.
