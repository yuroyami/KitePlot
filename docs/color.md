# Color

`colorBy` gives each level its own color, splits the layer by that level, and adds a legend. `color` sets a fixed color and adds nothing.

```kotlin
--8<-- "samples/src/GetStarted.kt:color"
```

![Body mass against flipper length for three species, with a fit line for each](images/color.svg)

`categoryColors(mapOf("Error" to red))` gives a category a color of your own.

## Looks that do not need color

`shapeBy` gives points a shape for each category, and `dashBy` gives lines, segments and arrows a dash. Together with `colorBy` they keep a chart readable in print, and one legend shows both:

```kotlin
--8<-- "samples/src/Guides.kt:dashes"
```

![Three lines of sales with one dash and one color each](images/dashes.svg)

- `sizeBy` gives points a size for each value, with a legend.
- `alpha { row -> ... }` sets the opacity of each row.
- `fade()` in an `area` lets the fill fade out toward its lower edge.

## Colors in steps

A number goes through a smooth colormap. `colorSteps` shows flat colors in its place, so a reader can tell the class of a value:

```kotlin
--8<-- "samples/src/Guides.kt:steps"
```

![A heatmap of fine dust in four flat colors](images/steps.svg)

- `colorSteps(5)` picks about five steps with round values between them.
- `colorQuantiles(5)` gives each color the same number of values, for data with a few very large ones.
- `colorRange` sets the ends of a scale. A pointed end of the colorbar stands for values beyond them.

To change the palette or the colormap of all plots, see [Theming](theming.md).
