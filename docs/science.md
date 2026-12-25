# Scientific figures

## Common tasks

| Task | How |
|---|---|
| A logarithmic axis | `xAxis { log() }`, or `log(2.0)` for base 2 |
| Error bars from your own bounds | `errorbar(rows, x, y, low, high)`: [Error bars](gallery/science.md#error-bars) |
| The mean of each group with its interval | `summary(rows, x, y)` |
| A fit line with a confidence band | `smooth(rows, x, y)`: [Scatter with fit](gallery/relations.md#scatter-with-fit) |
| A function | `function(0.0, 12.0) { x -> sin(x) }`: [Functions](gallery/science.md#functions) |
| A field z = f(x, y) | `contour` or `raster` on a `ValueGrid`: [Filled contours](gallery/science.md#filled-contours) |
| The same unit on both axes | `equalAspect()` |
| Arrows of a vector field | `vector(rows, x, y, dx, dy)`: [Vector field](gallery/science.md#vector-field) |
| A heatmap of categories | `tile(rows, x, y, value)`: [Heatmap](gallery/shares-and-cycles.md#heatmap) |
| A large grid with even steps, such as a spectrogram | `raster(grid)`, which draws one image |
| A formula in a title or a legend | `labelOf("Speed ", math("m\\,s^{-1}"))`: [Write math](labels.md#write-math) |
| Several panels with one legend | `figure` or `facetWrap`: [Many plots at once](figures.md) |

## Histograms

`histogram` picks its bins, or takes them from you:

```kotlin
--8<-- "samples/src/Guides.kt:histogram"
```

![A histogram of flipper lengths with one color for each species](images/histogram.svg)

- `binWidth(5.0)` makes every bin 5 wide.
- `edges(listOf(0.0, 1.0, 5.0, 20.0))` sets bins of different widths.
- `rule` picks the number of bins by a rule from statistics.
- `cumulative()` counts all values up to each bin.

## Charts of one field

- Chemistry and soil science: [Ternary plot](gallery/science.md#ternary-plot).
- Radio engineering: [Smith chart](gallery/science.md#smith-chart).
- Control engineering: [Bode diagram](gallery/science.md#bode-diagram), and `nyquist` and `nichols`.

For print, export the figure as SVG. It stays sharp at every size. See [Files and animations](export.md).
