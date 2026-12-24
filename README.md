# KitePlot

A 2D and 3D plotting library for Kotlin Multiplatform.

<sub>AI tools write much of the code, tests and documentation in this project, under the
direction and review of its author.</sub>

[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Status](https://img.shields.io/badge/status-early%20development-lightgrey)](https://github.com/yuroyami/KitePlot/issues)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

## State

KitePlot is in early development. The numeric core (data, scales, ticks, labels and color), the plot grammar, the
scene model, PNG output, SVG output and the Compose host are written. Text in PNG output waits for a font library.
Nothing is published to Maven Central yet.

```kotlin
val spec = plot {
    title = "Steps per day"
    line(days, x = { it.date }, y = { it.steps })
}
val png = spec.toPng(640f, 400f)
```

The marks are point, line, area, bar, histogram, density, 2D density, ECDF, Q-Q, box plot, violin, summary with error bars, contour lines and filled contours, 2D histogram, hexagon histogram, polygon, trail, segment, link, image, vector field, candlestick, OHLC, fit line with a confidence band, polynomial fit, LOESS curve, rolling mean, time resample, running total, rebased index, text, function, reference lines and bands, pie and radar. Recipes build common charts from these marks: lollipop, dumbbell, slope, bump, strip, waterfall, funnel, Gantt, slope field, parametric curve, implicit curve, error ellipse, calendar heatmap, ridgeline, raincloud, bullet, gauge and rose. Heatmaps come in
two forms: `tile` for category grids, and `raster` for large continuous grids such as a spectrogram, drawn as one
image. `stream` draws live data from a `TimeSeriesRing`, a lock-free ring buffer, in scroll or sweep mode.

A figure puts several plots on one grid. The plot areas of a row line up, and so do those of a column. Panels
can share x or y, and a shared axis picks the same ticks in every panel. The figure draws one legend, and a
level keeps its color in every panel.

```kotlin
val byRegion = facetWrap(sales, by = { it.region }) { rows ->
    line(rows, x = { it.month }, y = { it.total })
}
val svg = byRegion.toSvg(800f, 600f)
```

`figure(rows, columns) { panel(row, column) { ... } }` builds a grid by hand, with spans, relative widths and
heights, and insets. `facetGrid` makes one panel per pair of two levels. In Compose, `Figure(spec)` draws one. The
panels that share an axis zoom together.

`secondaryY { ... }` draws its layers against a second y scale, with its axis on the right.

An axis picks tick labels that show each tick exactly, so no two ticks read the same. To write them your own way,
give the axis a format. The tooltip and the screen reader text use it too:

```kotlin
plot {
    line(sales, x = { it.at }, y = { it.share })
    xAxis { timeZone(TimeZoneContext.System.get("Europe/Paris")) }
    yAxis { format(NumberFormat.percent()) }
}
```

`tickCount(4)` asks an axis for fewer or more ticks. `ticks(listOf(0, 50, 100), listOf("low", "mid", "high"))` puts
them where you want, with your own labels. `hline`, `vline`, `hband` and `vband` mark a value or a range, and
`abline(slope, intercept)` draws a sloped line:

```kotlin
plot {
    hband(60.0, 100.0) { name = "Normal" }
    line(pulse, x = { it.at }, y = { it.bpm })
    vline(surgery)
}
```

`callout(x, y, "Steep hill")` writes a text about one place, with a line that leads to it.

A `Duration` gets an axis with ticks on whole seconds, minutes and hours, such as `1h 30m`.

A histogram picks its bins, or takes them from you: `histogram(rows, x = { it.age }) { binWidth(5.0) }`. Its block also
has `edges`, `rule` and `cumulative`.

Every label, title and legend stays inside the plot. A long title wraps, and a legend with no room left counts the
entries it leaves out. A small plot drops its texts one after another, so the marks keep their room.

`colorBy`, `shapeBy` and `sizeBy` map a value of each point to its look, each with a legend. When `colorBy` and
`shapeBy` read the same categories, one legend shows both, so a reader who cannot tell two colors apart still can
tell two series apart.

`colorSteps(5)` and `colorQuantiles(5)` show a color scale in flat steps, and `categoryColors` gives a category your own color.

In Compose, a plot with more than 20,000 rows is computed on a background thread, except on the web, which has one
thread. The last picture stays on screen until the next one is ready.

`area(...) { fade() }` lets the fill fade out toward its lower edge. Two different SVG plots in one web page never share an id,
and `SvgOptions(idPrefix = "sales")` sets a prefix of your own.

Titles, legend labels and text marks take TeX math: `title = labelOf("Speed (", math("m\\,s^{-1}"), ")")`. It covers
scripts, fractions, radicals, growing delimiters, Greek letters, symbols, large operators, accents and math fonts.

A mark of your own draws each row with your code. KitePlot still places the rows, trains the scales, and gives
each row a color, a legend key, a hit test and screen reader text. `drawBehindPanel { }` and `drawAbovePanel { }`
draw at data positions through `at(x, y)`. Both show on screen and in every export.

```kotlin
val barb = markOf<Wind>("wind barb") {
    draw { wind, x, y -> line(x, y, x + 12f * cos(wind.angle), y - 12f * sin(wind.angle)) }
    describe { "wind ${it.speed} kn" }
}
val spec = plot { mark(barb, winds, x = { it.lon }, y = { it.lat }) }
```

A 3D plot has its own builder. `Plot3D` shows it, and a drag turns it:

```kotlin
val hill = plot3D {
    zAxis { title = "Height" }
    surface(ValueGrid.of(60, 60) { c, r -> sin(c / 6.0) * cos(r / 6.0) })
}
Plot3D(hill, Modifier.fillMaxWidth().height(320.dp))
```

With `renderer = gpuRenderer()` from `kiteplot-gpu`, a browser draws it on the GPU.

The [gallery](docs/gallery.md) shows every chart with its code. `./kotlin run -m gallery-desktop` opens it in a window. The same app is in `gallery-web`, `gallery-android` and `gallery-ios`.

[BENCHMARKS.md](BENCHMARKS.md) has the time and the memory of one frame. The specification and the plan are in the [issues](https://github.com/yuroyami/KitePlot/issues).

## Modules

| Module | What it does | Targets |
|---|---|---|
| `kiteplot-core` | The core in plain Kotlin: data, scales, ticks, labels, color, the plot grammar, the scene and text measuring. | 17: JVM, Android, iOS, macOS, tvOS, watchOS, Linux, Windows, JS, wasmJs, wasmWasi |
| `kiteplot-3d` | Draws 3D surfaces, meshes, points, lines and volumes in an axis box, from any side, into the same scene as a 2D plot. | the same 17 |
| `kiteplot-gpu` | Draws the marks of a 3D plot on the GPU. For now in the browser, through WebGL 2. Elsewhere the plot draws in plain Kotlin. | 7: JVM, Android, iOS, macOS, JS, wasmJs |
| `kiteplot-geo` | Maps: regions, symbols, routes, hexagons, map tiles and a graticule in ten projections, and a GeoJSON reader. | the same 17 |
| `kiteplot-geo-data` | The countries of the world for these maps, from Natural Earth at 1:110 million. It needs no download. | the same 17 |
| `kiteplot-finance` | Finance indicators such as RSI and MACD, and Renko, Kagi, point and figure, volume profile and depth charts. | the same 17 |
| `kiteplot-hierarchy` | Charts for trees: treemap, icicle, sunburst and circle packing. Clustering with a dendrogram. Venn and Euler diagrams for sets. | the same 17 |
| `kiteplot-network` | Charts for links: Sankey, chord, arc diagram and force-directed graph. | the same 17 |
| `kiteplot-sonify` | Turns a plot into tones and samples, for people who do not see it. It opens no audio device. | the same 17 |
| `kiteplot-locale-cldr` | Number marks, month names and date orders of 76 languages, the same on every platform. | the same 17 |
| `kiteplot-render-raster` | Draws a scene into pixels, PNG, WebP and JPEG files and animated GIF, APNG and WebP files with no UI, through KiteCanvas and ImageKodec. | the same 17 |
| `kiteplot-export-video` | Writes a moving plot as an MP4 file through KiteFFmpeg, which brings FFmpeg under the LGPL. | 11: JVM, Android, iOS, macOS, tvOS, Linux, Windows |
| `kiteplot-render-svg` | Writes a scene as an SVG document, with escaped text and a summary for screen readers. | the same 17 |
| `kiteplot-test` | Test tools: scene snapshots, golden images with diff images, and a scene inspector. | the same 17 |
| `kiteplot-dataframe` | Reads the columns of a Kotlin DataFrame as plot data. | JVM |
| `kiteplot-notebook` | Shows a plot as the result of a cell in Kotlin Notebook and Jupyter. | JVM |
| `kiteplot-compose` | The `Plot` composable: drawing, zoom, pan, tooltips, legend toggles, keyboard input, animation and a screen reader summary. | 7: JVM, Android, iOS, macOS, JS, wasmJs |
| `kiteplot-compose-3d` | The `Plot3D` composable: turn, zoom and move a 3D plot with fingers, a mouse or the keyboard. | the same 7 |
| `kiteplot-compose-material3` | `MaterialPlotTheme`: plots take the colors of the Material3 color scheme. | the same 7 |
| `kiteplot-compose-sound` | `PlotSounds`: plays a plot as sound from the keyboard or a screen reader, through KiteAudio. | the same 7 |

## Build

KitePlot builds with the Kotlin Toolchain. The `kotlin` script in the repository downloads it on the first run.

```sh
./kotlin build -p jvm
./kotlin check abi
```

[CONTRIBUTING.md](CONTRIBUTING.md) holds the rules for a change.

## License

Apache-2.0. See [LICENSE](LICENSE).

Related: [KiteCanvas](https://github.com/yuroyami/KiteCanvas) puts pixels and drawings on the screen of every platform.
