# Module kiteplot-compose

Shows KitePlot plots in Compose Multiplatform. The plot is a spec from `kiteplot-core`; this module draws it and
handles input.

```kotlin
val spec = plot { line(days, x = { it.date }, y = { it.steps }) }
Plot(spec, Modifier.fillMaxWidth().height(240.dp))
```

- A pinch or the mouse wheel zooms, and a double tap resets the view.
- A drag pans a zoomed plot. In the full view, a one-finger drag goes to a scrolling parent.
- A tap or the mouse shows a tooltip for the nearest mark. Pass your own `tooltip` content, or null for none.
- A tap on a legend entry hides or shows its series.
- The arrow keys pan, plus and minus zoom, and Escape resets, when the plot has focus.
- A new spec animates from the last one, in data space.
- Screen readers read a summary of the data, or the description of the spec.

`PlotState` holds the view. Read it, change it with `dispatch`, or share one state between two plots so they zoom
together. `LocalPlotTheme` sets the theme of plots whose spec has none.

One scene unit is one dp. Text sizes are in sp, so the font scale of the system applies.

# Package io.github.yuroyami.kiteplot.compose

The `Plot` composable, its state and the scene drawing code.
