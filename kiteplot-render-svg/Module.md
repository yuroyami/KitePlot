# Module kiteplot-render-svg

Writes a plot as an SVG document. The screen and a PNG file draw the same scene, so all three show the same plot.

```kotlin
val svg: String = spec.toSvg(640f, 400f)
```

What the SVG holds:

- Point markers as one `<symbol>` each, placed with `<use>`.
- Path data in relative commands with two decimals.
- Text as `<text>` elements. All strings are escaped for XML.
- `role="img"`, a `<title>` and a `<desc>`, for screen readers.

A line with more than 50,000 sorted points keeps only the points that can change a pixel, so the file stays small.

# Package io.github.yuroyami.kiteplot.render.svg

`toSvg`, and `SvgRenderer` for a scene.
