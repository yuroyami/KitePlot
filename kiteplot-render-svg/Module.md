# Module kiteplot-render-svg

Writes a KitePlot scene as an SVG document. The SVG comes from the same scene that the screen and PNG output
use, so all three show the same plot.

```kotlin
val svg: String = SvgRenderer.render(scene, SvgOptions(title = "Steps per day", description = summary))
```

What the SVG holds:
- Point markers as one `<symbol>` each, placed with `<use>`.
- Path data in relative commands with two decimals.
- Text as `<text>` elements. All strings are escaped for XML.
- `role="img"`, a `<title>` and a `<desc>`, for screen readers.

A line of more than 50,000 sorted points is reduced before it reaches the SVG (see `PlotPipeline`), so a line of
one million points stays small.

# Package io.github.yuroyami.kiteplot.render.svg

The SVG writer.
