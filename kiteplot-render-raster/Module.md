# Module kiteplot-render-raster

Draws a KitePlot scene into pixels and into PNG, WebP and JPEG files with no UI. A server, a test or a report can make plot
images with nothing outside Kotlin.

The drawing comes from KiteCanvas, which fills and strokes paths in plain Kotlin, so the pixels are the same on
every target. The encoders come from ImageKodec.

```kotlin
val png: ByteArray = RasterRenderer.renderToPng(scene, pixelScale = 2f)
```

`PlotAnimation` writes a moving plot as a GIF, APNG or WebP file. `between` changes one plot into the next:

```kotlin
val gif = PlotAnimation.between(listOf(before, after), width = 640f, height = 400f).toGif()
```

Text is not drawn yet. Headless text needs the shared Kite font library.

# Package io.github.yuroyami.kiteplot.render.raster

The raster renderer.
