# Custom marks

A mark of your own draws one row. KitePlot still places the rows, fits the scales, and adds the legend entry, the hit test and the screen reader text:

```kotlin
--8<-- "samples/src/Guides.kt:mark"
```

![A grid of short wind lines, each at its own angle](images/mark.svg)

`drawBehindPanel { }` and `drawAbovePanel { }` draw once for the whole plot. Inside them, `at(x, y)` gives the place of a data value.

## Many rows

`draw` runs once for each row. A mark with a hundred thousand rows or more should use `drawAll`, which runs once for each frame. It asks for the place and the color of a row by its number, and adds shapes to a few batches. The batches keep their memory, so a million rows need almost no new memory in a frame:

```kotlin
--8<-- "samples/src/Guides.kt:batch"
```

![Thin lines from a middle line, close together, that form a wave with knots](images/batch.svg)

`lines()`, `points()` and `rects()` each start a batch. The hit test, the legend entry and the screen reader text work as before. `includeZero()` keeps zero on the y axis, for shapes that grow from there.

## A coordinate system of your own

`coordinates` takes a class that maps two positions from 0 to 1 to a point of the panel, and back. The grid and the marks follow it:

```kotlin
--8<-- "samples/src/Guides.kt:coordinates"
```

![A line on a grid that gets narrower toward the top](images/coordinates.svg)

A box plot, a violin, a heatmap and a mesh need straight axes, so they do not draw in it.

## Types that can grow

A few types are open for your own classes: `Coordinates`, `ScaleTransform`, `NumberFormat`, `Norm`, `TextShaper`, `Projection` and `PlotAudio`. A later version can add a member to them, so a class that extends one asks for `@OptIn(KitePlotExtensionApi::class)`. Code that only uses them does not. `PlotWords` needs no opt-in, because each of its words has an English default.

## Gestures of your own

`PlotState.onAction` sees each zoom, pan, selection and legend click before it changes the plot. Give back another action to do that one, or null to do nothing.
