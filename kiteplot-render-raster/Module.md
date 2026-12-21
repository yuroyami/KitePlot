# Module kiteplot-render-raster

Draws a KitePlot scene into pixels and PNG files with no UI. A server, a test or a report can make plot
images with nothing outside Kotlin.

The drawing comes from KiteCanvas, which fills and strokes paths in plain Kotlin, so the pixels are the same on
every target. PNG encoding comes from ImageKodec.

```kotlin
val png: ByteArray = RasterRenderer.renderToPng(scene, pixelScale = 2f)
```

Text is not drawn yet. Headless text needs the shared Kite font library.

# Package io.github.yuroyami.kiteplot.render.raster

The raster renderer.
