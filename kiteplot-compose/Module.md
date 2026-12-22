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
- With focus, the arrow keys move between marks (left and right in a series, up and down between series), and
  each move is announced to screen readers. Home, End, Page Up and Page Down jump. Enter selects, Escape clears.
  Shift with an arrow pans, plus and minus zoom, and 0 resets. A focus ring shows the plot and the mark.
- `hover = HoverMode.SharedX` shows one mark per series at the same x in the tooltip.
- A brush (Shift and drag with a mouse, or a long press and drag on touch) zooms to a box, or selects the marks
  in it with `brush = BrushMode.Select`.
- `wheelZoom = WheelZoom.WithModifier` lets the wheel scroll a page and zoom only with Ctrl or Cmd.
- Screen readers get custom actions: reset the view, and hide or show each series.
- `PlotLegend(state, readout)` places the legend anywhere. `PlotDataTable(readout)` lists the shown marks as text.
- The tooltip shows in a popup, so it can go past the edges of the plot. After a touch it sits above the finger.
- `loading = { PlotLoading() }` shows a loading state over the plot. It hides the empty state.
- A scatter with more points in view than a limit draws as a density image, and its legend entry says
  "density". The limit is 50,000 on Android and iOS and 200,000 elsewhere. Hover still finds single points.
- A plot with a `stream` layer draws again on each frame. A press holds the stream still while the ring keeps
  filling, and the release goes back to live. `PlotState.streamPausedAt` pauses it at a time, to scrub
  through the history the ring still holds.
- A new spec animates from the last one, in data space. Reduced motion in the system turns this off.
- Screen readers read a summary of the data, or the description of the spec, then one item per visible mark
  (up to 200).
- A spec with no rows shows the `empty` slot, "No data" by default.
- The scene is recorded into a graphics layer, so a hover or a tooltip does not draw the scene again.

The DSL form builds the plot in place. A state read in the block builds it again:

```kotlin
Plot(Modifier.height(200.dp)) {
    val shown = days.value
    line(shown, x = { it.date }, y = { it.steps })
}
```

`PlotState` holds what a person chose: the zoom, the selection and the hidden series. It survives recreation
through `rememberPlotState`. Change it with `dispatch`, `zoomTo`, `animateTo`, `select` or `hide`. The zoom is in
data values, so a saved zoom shows the same dates after the data grows:

```kotlin
state.zoomTo(x = ViewRange(monday, friday))
```

Plots that share one state zoom together. `PlotReadout` holds what one plot shows now: its legend, its marks and
the marks of the tooltip. Pass one from `rememberPlotReadout` to read it.

`LocalPlotTheme` sets the theme of plots whose spec has none.

One scene unit is one dp. Text sizes are in sp, so the font scale of the system applies.

# Package io.github.yuroyami.kiteplot.compose

The `Plot` composable, its state and the scene drawing code.
