# Scientific figures

## Labels with math

`math` writes TeX in a title, a legend or a text mark. `labelOf` joins it with plain text:

```kotlin
--8<-- "samples/src/Guides.kt:math"
```

![A falling curve with an exponent in its title](images/math.svg)

## Common tasks

| Task | How |
|---|---|
| A logarithmic axis | `xAxis { log() }`, or `log(2.0)` for base 2 |
| Error bars from your own bounds | `errorbar(rows, x, y, low, high)`: [Error bars](gallery.md#error-bars) |
| The mean of each group with its interval | `summary(rows, x, y)` |
| A fit line with a confidence band | `smooth(rows, x, y)`: [Scatter with fit](gallery.md#scatter-with-fit) |
| A function | `function(0.0, 12.0) { x -> sin(x) }`: [Functions](gallery.md#functions) |
| A field z = f(x, y) | `contour` or `raster` on a `ValueGrid`: [Filled contours](gallery.md#filled-contours) |
| The same unit on both axes | `equalAspect()` |
| Arrows of a vector field | `vector(rows, x, y, dx, dy)`: [Vector field](gallery.md#vector-field) |
| Several panels with one legend | `figure` or `facetWrap`: [Many plots at once](figures.md) |

## Charts of one field

- Chemistry and soil science: [Ternary plot](gallery.md#ternary-plot).
- Radio engineering: [Smith chart](gallery.md#smith-chart).
- Control engineering: [Bode diagram](gallery.md#bode-diagram), and `nyquist` and `nichols`.

For print, export the figure as SVG. It stays sharp at every size. See [Files and animations](export.md).
