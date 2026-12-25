<h1 align="center">KitePlot</h1>

<p align="center">2D and 3D plots for Kotlin Multiplatform and Compose.</p>

<p align="center">
  <a href="docs/get-started.md">Get started</a> ·
  <a href="docs/gallery.md">Gallery</a> ·
  <a href="docs/index.md">Guide</a>
</p>

<p align="center">
  <a href="docs/3d.md"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/waves-dark.svg"><img src="docs/readme/waves.svg" width="880" alt="Two round waves that meet, drawn as a 3D surface from violet to yellow"></picture></a>
</p>

<p align="center">
  <a href="docs/gallery/maps.md#globe"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/globe-dark.svg"><img src="docs/readme/globe.svg" width="32%" alt="A globe with one color for each continent"></picture></a>
  <a href="docs/gallery/trends.md#candlestick"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/candlestickChart-dark.svg"><img src="docs/readme/candlestickChart.svg" width="32%" alt="Daily prices as candles with their mean of 9 days"></picture></a>
  <a href="docs/gallery/trees-and-networks.md#sankey"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/sankeyDiagram-dark.svg"><img src="docs/readme/sankeyDiagram.svg" width="32%" alt="The flow of energy from its sources to its uses"></picture></a>
</p>

<p align="center">
  <a href="docs/gallery/distributions.md#ridgeline-plot"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/ridgelinePlot-dark.svg"><img src="docs/readme/ridgelinePlot.svg" width="32%" alt="The spread of the temperature in six months"></picture></a>
  <a href="docs/gallery/relations.md#scatter-with-fit"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/scatterWithFit-dark.svg"><img src="docs/readme/scatterWithFit.svg" width="32%" alt="Body mass against flipper length of penguins, with a fit line for each species"></picture></a>
  <a href="docs/gallery/trees-and-networks.md#sunburst"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/sunburst-dark.svg"><img src="docs/readme/sunburst.svg" width="32%" alt="The files on a disk as rings around its center"></picture></a>
</p>

<p align="center">Each picture leads to its code.</p>

## Draw a plot

```kotlin
import androidx.compose.runtime.Composable
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.compose.Plot
import io.github.yuroyami.kiteplot.plot

val week = listOf(
    "Mon" to 6200, "Tue" to 8100, "Wed" to 7400, "Thu" to 11300,
    "Fri" to 9800, "Sat" to 12500, "Sun" to 4300,
)

val steps = plot {
    title = "Steps per day"
    bar(week, x = { it.first }, y = { it.second })
}

@Composable
fun StepsPlot() {
    Plot(steps)
}
```

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/steps-dark.svg"><img src="docs/readme/steps.svg" width="640" alt="Seven bars with the steps of each day of a week"></picture>

People can zoom, pan and read each value in a tooltip. The keyboard and screen readers work too.

## Save it to a file

```kotlin
import io.github.yuroyami.kiteplot.render.raster.toPng
import io.github.yuroyami.kiteplot.render.svg.toSvg

val svg: String = steps.toSvg(640f, 320f)
val png: ByteArray = steps.toPng(640f, 320f)
```

This needs no user interface, so it also runs on a server. The text of a PNG [needs a font file](docs/export.md#text-in-a-png). There is no PDF output.

## Add it to your project

Gradle:

```kotlin
implementation("io.github.yuroyami:kiteplot-compose:0.1.0")
```

Kotlin Toolchain, in `module.yaml`:

```yaml
dependencies:
  - io.github.yuroyami:kiteplot-compose:0.1.0
```

KitePlot needs Kotlin 2.5.0 or later with Gradle, or Kotlin Toolchain 0.15.0 or later.

`toSvg` is in `kiteplot-render-svg` and `toPng` is in `kiteplot-render-raster`. Maps, finance and other charts have [modules of their own](docs/modules.md).

The Compose modules run on Android, iOS, macOS, the JVM and the web. Files also work on Linux, Windows, tvOS and watchOS.

## Where to go next

- [Get started](docs/get-started.md): from your data to a plot in an app.
- [Choosing a chart](docs/choosing.md): from a question to a chart.
- [Gallery](docs/gallery.md): every chart with its code.

<br>

[Apache-2.0](LICENSE). AI tools write much of the code, tests and documentation in this project, under the direction and review of its author.

Related: [KiteCanvas](https://github.com/yuroyami/KiteCanvas) puts pixels and drawings on the screen of every platform.
