# Module kiteplot-core

The core of KitePlot, a 2D and 3D plotting library for Kotlin Multiplatform. It is plain Kotlin with no
Compose dependency, so it runs on every target and on servers.

A plot starts with `plot { }`, `polarPlot { }` or `figure { }`. The other modules draw what they return.

# Package io.github.yuroyami.kiteplot

The shared declarations of KitePlot, such as the `ExperimentalKitePlotApi` marker.

# Package io.github.yuroyami.kiteplot.data

Columns of data. A column reads an array in place, with no copy, and caches its statistics. `PlotData` holds
data that changes over time.

# Package io.github.yuroyami.kiteplot.scale

Scales map data values to positions from 0 to 1: continuous scales with transforms (log, symlog and others),
band scales for categories and time scales. `Ticks` and `TimeTickGenerator` pick the tick values.

# Package io.github.yuroyami.kiteplot.format

Labels for ticks. `Decimal` is an exact decimal number, so a label never shows float noise. `NumberFormat` and
`TimeFormat` write the labels.

# Package io.github.yuroyami.kiteplot.color

Colors, palettes, colormaps and norms. `PlotColor` is the color type of the core. The default palette, Kite10,
stays readable for people with color vision deficiency.

# Package io.github.yuroyami.kiteplot.scene

The scene: what a plot draws, as layers of items. Every output draws from the same scene. The scene is
experimental.

# Package io.github.yuroyami.kiteplot.text

Text measuring. Layout measures every label through one `TextShaper`.

# Package io.github.yuroyami.kiteplot.json

Plots as JSON. `PlotJson` writes and reads a plot that names its data by column.
