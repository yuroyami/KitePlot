# Many plots at once

`facetWrap` draws one panel for each value. The panels share their axes and one legend:

```kotlin
--8<-- "samples/src/Guides.kt:facets"
```

![Three panels of bars, one for each region](images/facets.svg)

- `facetGrid` makes one panel for each pair of two values.
- `figure(rows, columns) { panel(row, column) { ... } }` builds a grid by hand, with spans, relative sizes and insets.
- In Compose, `Figure(spec)` draws the result. A tooltip shows the mark under the mouse or under a tap.
- Zoom and pan work in each panel as in a `Plot`. Panels that share an axis zoom along on that axis, and a double tap
  resets the panel. `rememberFigureState()` gives you the zoom and the selection of each panel.
