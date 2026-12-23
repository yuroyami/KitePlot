# Large data

KitePlot draws a large line without a change to your code:

```kotlin
--8<-- "samples/src/Topics.kt:million"
```

![A million samples of a slow wave with fast ripples on it](images/million.svg)

A line with more than 50,000 points in x order draws only the points that can change a pixel. It keeps the lowest and the highest value of each pixel column, so a short peak never disappears. Zoom in, and the full detail comes back.

## What helps

- Keep the numbers in a `DoubleArray` and wrap it in a `DoubleColumn`, as above. A list of a million objects needs much more memory.
- Sort the rows by x. Rows in another order draw every point.
- Build the spec once for each change of the data, not on every recomposition. In Compose, use `remember(data) { plot { ... } }`.
- For a scatter with too many points to tell apart, count them: `hexbin`, `bin2d` or `density2d`. See [Hexbin](gallery.md#hexbin).
- For data that never stops, use `stream`. See [Time and live data](time.md).

In Compose, a plot with more than 20,000 rows is computed on a background thread, except on the web, which has one thread. The last picture stays on screen until the next one is ready.

[Performance](performance.md) has the numbers.
