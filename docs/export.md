# Files and animations

```kotlin
--8<-- "samples/src/Guides.kt:export"
```

- **SVG** comes from `kiteplot-render-svg`. It holds the plot title and a summary for screen readers.
- **PNG** comes from `kiteplot-render-raster`. `pixelScale = 2f` gives two pixels for each unit. PNG output has no text yet.
- **GIF, APNG and WebP** come from `PlotAnimation`. `between` changes one plot into the next. `PlotAnimation(durationMillis) { millis -> scene }` draws anything that depends on time.

The same plot gives the same bytes on every run, so a file works as a test snapshot.
