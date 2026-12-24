# Files and animations

```kotlin
--8<-- "samples/src/Guides.kt:export"
```

- **SVG** comes from `kiteplot-render-svg`. It holds the plot title and a summary for screen readers.
    - An SVG with 100,000 points is large and slow to open. `rasterized` turns heavy marks into an image at a set resolution, and axes and text stay sharp at every zoom: `SvgRenderer.render(spec.toScene(640f, 320f).rasterized(dpi = 300f))`.
- **PNG, WebP and JPEG** come from `kiteplot-render-raster`. `pixelScale = 2f` gives two pixels for each unit. These files have no text yet.
    - A WebP file is lossless, and smaller and lossy with a `quality` from 0 to 100.
    - A JPEG file is lossy and leaves faint marks around thin lines. Use it only where nothing else works.
- **GIF, APNG and WebP** come from `PlotAnimation`. `between` changes one plot into the next. `PlotAnimation(durationMillis) { millis -> scene }` draws anything that depends on time.

A file shows the plot in full. To save what a person sees, with the zoom, the hidden series and the drawings, pass the view: `spec.toSvg(640f, 320f, view = state.view)`.

The theme paints the background. For a file with transparent pixels, use a theme with a transparent one: `Theme.KiteLight.copy(background = PlotColor.Transparent)`.

The same plot gives the same bytes on every run, so a file works as a test snapshot.
