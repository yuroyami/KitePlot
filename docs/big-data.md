# Large data

KitePlot draws a large line without a change to your code:

```kotlin
--8<-- "samples/src/Topics.kt:million"
```

![A million samples of a slow wave with fast ripples on it](images/million.svg)

A line with more than 50,000 points in x order draws only the points that can change a pixel. It keeps the lowest and the highest value of each pixel column, so a short peak never disappears. Zoom in, and the full detail comes back.

## Samples at even steps

Audio, vibration and sensor logs have one value after each step. A `Signal` holds them as a `FloatArray` and needs no x. It works for hundreds of millions of samples:

```kotlin
--8<-- "samples/src/Topics.kt:signal"
```

![A vibration of a million samples as a line, and as an image that shows where the samples are](images/signal.svg)

- `signal` draws the lowest and the highest sample of each pixel. The tooltip shows that range, and the one value when you zoom in.
- With `density`, a wide view draws as an image of how many samples share each spot. The line above is a solid band there. The image shows where the samples are. A zoom turns it back into the line.
- `Signal(samples, start = instant, step = 1.milliseconds)` puts the samples on a time axis.

500 million samples take 2.2 GB of memory with everything the plot adds, and 1.6 seconds to read once. After that, one frame of a pan at 3,200 pixels takes 5 to 60 ms, and the first picture with `density` takes 1.7 seconds. That was measured on a small cloud machine.

## What helps

- Keep the numbers in a `DoubleArray` and wrap it in a `DoubleColumn`, as above. A list of a million objects needs much more memory.
- Sort the rows by x. Rows in another order draw every point.
- Build the spec once for each change of the data, not on every recomposition. In Compose, use `remember(data) { plot { ... } }`.
- A scatter with more than 200,000 points in view draws as an image of their counts (50,000 on a phone), and a zoom brings the points back. `density(ColorNorm.EqualHistogram)` inside `point` picks other colors.
- To count points in larger cells: `hexbin`, `bin2d` or `density2d`. See [Hexbin](gallery/relations.md#hexbin).
- For data that never stops, use `stream`. See [Time and live data](time.md).

In Compose, a plot with more than 20,000 rows is computed on a background thread, except on the web, which has one thread. The last picture stays on screen until the next one is ready.

[Performance](performance.md) has the numbers.
