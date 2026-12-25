# Files and animations

```kotlin
--8<-- "samples/src/Guides.kt:export"
```

- **SVG** comes from `kiteplot-render-svg`. It holds the plot title and a summary for screen readers.
    - Two different plots in one web page never share an id. `SvgOptions(idPrefix = "sales")` sets a prefix of your own.
    - An SVG with 100,000 points is large and slow to open. `rasterized` turns heavy marks into an image at a set resolution, and axes and text stay sharp at every zoom: `SvgRenderer.render(spec.toScene(640f, 320f).rasterized(dpi = 300f))`.
- **PNG, WebP and JPEG** come from `kiteplot-render-raster`. `pixelScale = 2f` gives two pixels for each unit. They need a font for their text, see [Text in a PNG](#text-in-a-png).
    - A WebP file is lossless, and smaller and lossy with a `quality` from 0 to 100.
    - A JPEG file is lossy and leaves faint marks around thin lines. Use it only where nothing else works.
- **GIF, APNG and WebP** come from `PlotAnimation`. `between` changes one plot into the next. `PlotAnimation(durationMillis) { millis -> scene }` draws anything that depends on time.

## Text in a PNG

An SVG names its font, and the program that shows it draws the text. A PNG holds only pixels, and `toPng` has no font to draw with, so it leaves the text out. The module `kiteplot-text` draws the text from the bytes of a font file, such as a `.ttf`:

```kotlin
@OptIn(ExperimentalKitePlotApi::class)
fun pngWithText(spec: PlotSpec, fontFile: ByteArray): ByteArray {
    val fonts = PlotFonts(PlotFontFace(KiteFont.parse(fontFile)))
    val scene = spec.toScene(640f, 400f, shaper = fonts)
    return RasterRenderer.renderToPng(fonts.outline(scene), pixelScale = 2f)
}
```

- `shaper = fonts` measures the labels with your font, so the layout fits them.
- `outline` turns each text into a shape. It works for an SVG too, which then needs no font.
- With more than one `PlotFontFace`, a character that the first font lacks comes from the next one that has it.
- `renderToWebp` and `renderToJpeg` work in the same way.

## Video

`kiteplot-export-video` writes an animation as an MP4 file. It holds one frame in memory at a time, so a long animation is fine:

```kotlin
--8<-- "samples/src/Guides.kt:video"
```

| Format | Plays in | Encoder |
|---|---|---|
| `VideoFormat.H264` | everything | of the system or the graphics card |
| `VideoFormat.Vp9` | browsers and most players, but not QuickTime | in the library on macOS, Linux and Windows |
| `VideoFormat.Mpeg4` | desktop players, but not browsers | in the library everywhere |

With no format, the first one that works on the machine is taken. `VideoFormat.H264.isAvailable` tells you before you start. The module has no web targets.

## The whole plot or the view

A file shows the plot in full. To save what a person sees, with the zoom, the hidden series and the drawings, pass the view: `spec.toSvg(640f, 320f, view = state.view)`.

The theme paints the background. For a file with transparent pixels, use a theme with a transparent one: `Theme.KiteLight.copy(background = PlotColor.Transparent)`.

The same plot gives the same bytes on every run, so a file works as a test snapshot.
