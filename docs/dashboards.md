# Dashboards

A `PlotLink` joins several plots. A zoom in one plot zooms the others, a selection shows in all of them, and a line marks the place of the pointer:

```kotlin
--8<-- "gallery/src/docs/ComposeSamples.kt:linked"
```

The plots need the same kind of x values. `rememberLinkedPlotState` has a parameter for each part that they share: `x`, `y`, `hover` and `selection`.

Rows of two plots belong together when their layers give them the same `key { }`. A bar of a histogram stands for all rows in it.

## A legend and a table of your own

`PlotLegend` and `PlotDataTable` show the legend and the data of a plot anywhere on the screen. Give the plot and the legend the same `state` and `readout`, and set `legend = LegendPosition.None` in the spec so the plot draws no legend of its own.

## Scrolling pages

Pass `wheelZoom = WheelZoom.WithModifier`. The mouse wheel then scrolls the page, and it zooms only while Ctrl or Cmd is held.

## One picture instead

`figure` puts several plots in one spec, with one legend and lined up axes. It also works in files. See [Many plots at once](figures.md).
