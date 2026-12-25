# Plots in Compose

`Plot` draws a spec and handles the input. It fills the space that it gets. In a scrolling column it is 240 dp high, unless you set a height.

## What people can do

| With touch or a mouse | What happens |
|---|---|
| A pinch, or the mouse wheel | The plot zooms. |
| A drag | A zoomed plot moves. In the full view, the page around it scrolls. |
| A double tap | The plot shows everything again. |
| A tap, or the mouse over a mark | A tooltip shows the values. |
| A tap on a legend entry | Its series hides or comes back. A long press shows only that series. |
| A drag with Shift, or after a long press | The plot zooms to the box. |

| With the keyboard | What happens |
|---|---|
| Left and right | The focus moves along a series. |
| Up and down | The focus moves to another series. |
| Home, End, Page Up, Page Down | The focus jumps. |
| Enter | The mark is selected. |
| Escape | The focus and the selection clear. With neither of them, the plot shows everything. |
| Shift with an arrow | The plot moves. |
| Plus, minus, 0 | The plot zooms in, zooms out, or shows everything. |

`interactive = false` turns all of it off, for a plot that is only a picture.

## Change what a gesture does

- `hover = HoverMode.SharedX` shows one mark of each series at the same x in the tooltip.
- `brush = BrushMode.Select` selects the marks in the box, and `BrushMode.Lasso` the ones in a free outline.
- `wheelZoom = WheelZoom.WithModifier` zooms only while Ctrl or Cmd is held, so the wheel scrolls a page.
- `tooltip = { hits -> ... }` shows a tooltip of your own, and `null` shows none.

## Control the plot from your code

`PlotState` holds what a person chose: the zoom, the selection and the hidden series. It survives a rotation of the screen:

```kotlin
--8<-- "gallery/src/docs/ComposeSamples.kt:state"
```

- `zoomTo` takes data values, for example `ViewRange(monday, friday)` with two `Instant` values. `animateTo` moves there smoothly.
- `select` and `hide` change the selection and the shown series.
- `streamPausedAt` pauses live data at a time.
- Two plots with one state zoom together. For a dashboard, use a [`PlotLink`](dashboards.md).

## New data

Pass a new spec, and the plot animates from the old one to the new one. `animate = false` turns this off, and so does the setting for reduced motion of the system.

`Plot` also takes the plot as a block. A state that you read in the block builds the plot again:

```kotlin
--8<-- "gallery/src/docs/ComposeSamples.kt:block"
```

- `loading = { PlotLoading() }` covers the plot while the data is on its way.
- `empty` is what a plot with no rows shows. The default is the text "No data".

## A wrong spec

A spec that can not be built throws a `PlotSpecException`, for example when two layers need different kinds of x axis. A release build on Android, iOS and macOS shows the message in place of the plot. `LocalPlotErrors` picks one of the two for every build.
