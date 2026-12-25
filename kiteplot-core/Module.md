# Module kiteplot-core

The core of KitePlot, a 2D and 3D plotting library for Kotlin Multiplatform. It is plain Kotlin with no Compose
dependency, so it also runs on a server.

A plot starts with `plot { }`, `polarPlot { }` or `figure { }`. Each of them returns a spec, a value that never changes.
The other modules draw it.

```kotlin
val spec = plot {
    title = "Steps per day"
    line(days, x = { it.date }, y = { it.steps })
}
```

# Package io.github.yuroyami.kiteplot

Start here. It has `plot`, `polarPlot`, `figure` and `facetWrap`, every 2D mark such as `line`, `bar` and `histogram`,
and the blocks for axes, colors and legends.

# Package io.github.yuroyami.kiteplot.data

Tables and columns. A column reads an array in place, with no copy.

# Package io.github.yuroyami.kiteplot.data.stream

`TimeSeriesRing`, a ring buffer of fixed size for live data.

# Package io.github.yuroyami.kiteplot.scale

Scales map data values to positions from 0 to 1: numbers with transforms such as log and symlog, categories, and time.
`Ticks` and `TimeTickGenerator` pick the tick values.

# Package io.github.yuroyami.kiteplot.format

Labels for ticks. `NumberFormat` and `TimeFormat` write them. `Decimal` is an exact decimal number, so a label shows no
rounding error.

# Package io.github.yuroyami.kiteplot.color

Colors, palettes, colormaps and norms. A norm maps a number to its place in a colormap.

# Package io.github.yuroyami.kiteplot.theme

`Theme` holds every color, text style and line of a plot. `ThemeValidator` checks its contrast.

# Package io.github.yuroyami.kiteplot.interact

What a person can change in a plot: the zoom, the selection, the hidden series and the drawings.

# Package io.github.yuroyami.kiteplot.stat

The statistics behind the marks: bins, density, box plots, fit lines and contours. They also work alone.

# Package io.github.yuroyami.kiteplot.coord

Coordinate systems: `Cartesian`, `Polar`, and the `Coordinates` type for your own.

# Package io.github.yuroyami.kiteplot.pipeline

Turns a spec into a scene. `PlotPipeline` is for a host of your own, outside of Compose.

# Package io.github.yuroyami.kiteplot.scene

The scene: what a plot draws, as layers of items. Every output draws the same scene. The scene is experimental.

# Package io.github.yuroyami.kiteplot.lod

Picks the points of large data that can change a pixel.

# Package io.github.yuroyami.kiteplot.text

Text measuring. The layout measures every label through one `TextShaper`.

# Package io.github.yuroyami.kiteplot.json

Plots as JSON. `PlotJson` writes and reads a plot that names its data by column.
