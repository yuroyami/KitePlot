# Module kiteplot-render-raster

Draws a plot into a PNG, WebP or JPEG file with no user interface, for example on a server.

The drawing comes from KiteCanvas, which fills and strokes paths in plain Kotlin, so the pixels are the same on
every target. The encoders come from ImageKodec.

```kotlin
val png: ByteArray = spec.toPng(640f, 400f, pixelScale = 2f)
```

`PlotAnimation` writes a moving plot as a GIF, APNG or WebP file. `between` changes one plot into the next:

```kotlin
val gif = PlotAnimation.between(listOf(before, after), width = 640f, height = 400f).toGif()
```

The files hold no text, because this module has no font. `PlotFonts` in the module `kiteplot-text` draws the text from a font file.

# Package io.github.yuroyami.kiteplot.render.raster

`toPng`, `toWebp` and `toJpeg`, `RasterRenderer` for a scene, and `PlotAnimation`.
