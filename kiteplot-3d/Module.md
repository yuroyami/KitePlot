# Module kiteplot-3d

3D plots: surfaces, meshes, points and lines in an axis box that you can see from any side.

`plot3D { }` builds a spec, and `toScene` draws it into the same scene as a 2D plot. So the SVG, PNG and Compose
renderers of KitePlot all draw it.

```kotlin
val spec = plot3D {
    title = "Ripple"
    zAxis { title = "Height" }
    surface(ValueGrid.of(60, 60) { c, r -> sin(c / 6.0) * cos(r / 6.0) })
}
val svg = SvgRenderer.render(spec.toScene(640f, 480f, View3D(azimuth = -60.0, elevation = 30.0)))
```

A `name` gives a mark a legend entry. `colorBy { }` colors points by a category or by a number, and a number gets a
colorbar. `hitAt` finds the mark at a place of the picture.

The marks are sorted from far to near. Two surfaces that cross each other can not be sorted, so the crossing line is
not exact yet.

# Package io.github.yuroyami.kiteplot.three

The spec, the view and the marks of 3D plots.
