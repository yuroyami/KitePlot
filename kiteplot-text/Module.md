# Module kiteplot-text

Draws the text of a plot from a font file, with no user interface. A PNG, WebP or JPEG file needs it, because
`kiteplot-render-raster` has no font of its own.

```kotlin
val fonts = PlotFonts(PlotFontFace(KiteFont.parse(fontFile)))
val scene = spec.toScene(640f, 400f, shaper = fonts)
val png: ByteArray = RasterRenderer.renderToPng(fonts.outline(scene), pixelScale = 2f)
```

- `shaper = fonts` measures the labels with your font, so the layout fits them.
- `outline` turns each text into a shape. An SVG of that scene needs no installed font.

KiteFont, a font library in plain Kotlin, reads the font and places the letters.

# Package io.github.yuroyami.kiteplot.text.font

`PlotFonts` and `PlotFontFace`.
