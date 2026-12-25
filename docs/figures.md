# Many plots at once

`facetWrap` draws one panel for each value. The panels share their axes and one legend:

```kotlin
--8<-- "samples/src/Guides.kt:facets"
```

![Three panels of bars, one for each region](images/facets.svg)

- The plot areas of a row line up, and so do the ones of a column.
- `facetGrid` makes one panel for each pair of two values.
- `figure(rows, columns) { panel(row, column) { ... } }` builds a grid by hand, with spans, relative sizes and insets.
- In Compose, `Figure(spec)` draws the result. A tooltip shows the mark under the mouse or under a tap.
- Zoom and pan work in each panel as in a `Plot`. Panels that share an axis zoom along on that axis, and a double tap
  resets the panel. `rememberFigureState()` gives you the zoom and the selection of each panel.
- A click on a legend entry hides that series in every panel. A long press shows it alone.
- Panels that color by a number share one color scale, so one colorbar is right for all of them.
- `legend = FigureLegend.PerPanel` gives each panel its own legend and its own colors, for panels that show different things.
- The arrow keys move between points. The up and down arrows step from the last series of a panel to the next panel.

## The same rows in every panel

With `shareSelection = true`, a selection in one panel shows the same rows in all of them. `pairPlot` does this from the start:

```kotlin
Figure(pairPlot(birds, variables), brush = BrushMode.Select)
```

Rows belong together when their layers have the same `key { }`, or when they have the same number in layers without one. A bar of a
histogram, a box or a cell of a 2D histogram stands for all rows in it. So a brush over one bar shows where its rows are in every other panel.

## Tags for the panels

`panelTags()` puts (a), (b) and so on before the title of each panel, so a text can name one. Give it a function for other tags: `panelTags { "${it + 1}." }`.
