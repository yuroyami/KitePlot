# Module kiteplot-compose

Shows KitePlot plots in Compose Multiplatform. A plot is a spec from `kiteplot-core`. This module draws it and handles the input.

```kotlin
val spec = remember(days) { plot { line(days, x = { it.date }, y = { it.steps }) } }
Plot(spec, Modifier.fillMaxWidth().height(240.dp))
```

| To | Use |
|---|---|
| Show one plot | `Plot` |
| Show several plots in one grid | `Figure` |
| Read or change the zoom, the selection and the hidden series | `PlotState` |
| Join the zoom and the selection of several plots | `PlotLink` |
| Place the legend or a table of the data yourself | `PlotLegend`, `PlotDataTable` |
| Set the theme, the language or the time zone of all plots | `LocalPlotTheme`, `LocalPlotLocale`, `LocalPlotTimeZone` |

One unit of a scene is one dp. Text sizes are in sp, so they follow the font size of the system.

The [guide](https://github.com/yuroyami/KitePlot/blob/main/docs/compose.md) lists every gesture and key.

# Package io.github.yuroyami.kiteplot.compose

`Plot` and `Figure`, their state, and the code that draws a scene.
