# Modules

Take only what you use. The group of every module is `io.github.yuroyami`, and all of them have the same version. A module brings the modules that it needs.

## Show plots in an app

| Module | What it adds |
|---|---|
| `kiteplot-compose` | `Plot` and `Figure`, with zoom, tooltips, keyboard, animation and screen reader support |
| `kiteplot-compose-3d` | `Plot3D`, a 3D plot that people can turn |
| `kiteplot-compose-material3` | `MaterialPlotTheme`, the colors of the Material 3 theme of your app |
| `kiteplot-compose-sound` | `PlotSounds`, which plays a plot as tones |
| `kiteplot-gpu` | `gpuRenderer()` for 3D plots in the browser |

## Write files

| Module | What it adds |
|---|---|
| `kiteplot-render-svg` | `toSvg` |
| `kiteplot-render-raster` | `toPng`, `toWebp`, `toJpeg`, and `PlotAnimation` for GIF, APNG and WebP |
| `kiteplot-text` | `PlotFonts`, the text in PNG, WebP and JPEG files |
| `kiteplot-export-video` | `writeMp4`, through FFmpeg under the LGPL |

## Draw more charts

| Module | What it adds |
|---|---|
| `kiteplot-3d` | surfaces, meshes, points, lines and volumes in 3D |
| `kiteplot-geo` | maps in ten projections, map tiles and a GeoJSON reader |
| `kiteplot-geo-data` | the countries of the world for these maps |
| `kiteplot-finance` | indicators, and Renko, Kagi, point and figure, volume profile and depth charts |
| `kiteplot-hierarchy` | treemap, sunburst, icicle, circle packing, dendrogram and Venn diagram |
| `kiteplot-network` | Sankey, chord, alluvial and arc diagrams, and networks |

## Work with data and tests

| Module | What it adds |
|---|---|
| `kiteplot-core` | the plots themselves, with all 2D marks. Every other module brings it. |
| `kiteplot-locale-cldr` | numbers and dates in 76 languages, the same on every platform |
| `kiteplot-sonify` | a plot as tones and samples, with no audio device |
| `kiteplot-dataframe` | Kotlin DataFrame as plot data |
| `kiteplot-notebook` | plots in Kotlin Notebook and Jupyter |
| `kiteplot-test` | golden images and a scene inspector for your tests |

## Platforms

| Modules | Run on |
|---|---|
| `kiteplot-compose` and the modules that start with it, `kiteplot-gpu` | Android 7 and later, iOS, macOS, JVM, JS and Wasm in the browser |
| `kiteplot-dataframe`, `kiteplot-notebook` | JVM |
| `kiteplot-export-video` | Android, iOS, macOS, tvOS, Linux, Windows, JVM |
| All others | Android 5 and later, iOS, macOS, tvOS, watchOS, Linux, Windows, JVM, JS, Wasm in the browser and WASI |

The JVM modules need Java 11 or later. On a Mac, native code needs Apple silicon. An Intel Mac runs the JVM modules.

## One version for all

With Gradle, the BOM `kiteplot-bom` gives every module the same version:

```kotlin
implementation(platform("io.github.yuroyami:kiteplot-bom:0.1.0"))
implementation("io.github.yuroyami:kiteplot-compose")
implementation("io.github.yuroyami:kiteplot-render-svg")
```
