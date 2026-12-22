# Module kiteplot-compose-3d

Shows a 3D plot from `kiteplot-3d` in Compose Multiplatform. People can turn it, zoom it and move it.

```kotlin
val spec = plot3D { surface(ValueGrid.of(60, 60) { c, r -> sin(c / 6.0) * cos(r / 6.0) }) }
Plot3D(spec, Modifier.fillMaxWidth().height(320.dp))
```

- A drag turns the plot. A turn that ends close to an axis stops exactly at that axis.
- A pinch or the mouse wheel zooms. Two fingers, or a drag with Shift held, move the plot.
- A double tap goes back to the first view.
- A tap or the mouse shows a tooltip for a point, or for the place on a surface. Pass your own `tooltip`, or null for none.
- With focus, the arrow keys turn the plot and Shift with an arrow moves it. Plus and minus zoom, and 0 resets.
- Screen readers read the title, the marks and the range of each axis. They get actions to turn and reset the plot.

`Plot3DState` holds the view. Read it or set it from outside, for example `state.view = View3D.Top`.

# Package io.github.yuroyami.kiteplot.compose.three

The `Plot3D` composable and its state.
