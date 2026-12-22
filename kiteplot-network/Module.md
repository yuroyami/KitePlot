# Module kiteplot-network

Charts for links between things, such as flows of money or messages between people. Every chart takes a list of `Link`.

```kotlin
plot {
    sankeyChart(listOf(Link("Solar", "Grid", 30.0), Link("Wind", "Grid", 45.0), Link("Grid", "Homes", 75.0)))
}
```

- `sankeyChart` shows flows from left to right. The links must not form a circle.
- `chordChart` puts the nodes around a circle, and `arcDiagram` puts them on a line.
- `networkGraph` moves linked nodes close to each other.
- `sankey`, `chord` and `forceLayout` give the places alone, for a chart of your own.

# Package io.github.yuroyami.kiteplot.network

Links, their layouts and their charts.
