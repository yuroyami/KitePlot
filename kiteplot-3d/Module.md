# Module kiteplot-3d

3D plots: surfaces, meshes, points, lines and volumes in an axis box that you can see from any side.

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

A scene without a renderer sorts its marks from far to near, so an SVG stays sharp at any size. Two surfaces that cross each
other can not be sorted. Give `toScene` a `SoftwareRenderer3D` for them: it draws the marks as an image with a depth buffer.
`Plot3D` in Compose always does. A plot with a volume is always an image.

# Package io.github.yuroyami.kiteplot.three

The spec, the view and the marks of 3D plots.
