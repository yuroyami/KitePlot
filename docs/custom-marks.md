# Custom marks

A mark of your own draws one row. KitePlot still places the rows, fits the scales, and adds the legend entry, the hit test and the screen reader text:

```kotlin
--8<-- "samples/src/Guides.kt:mark"
```

![A grid of short wind lines, each at its own angle](images/mark.svg)

`drawBehindPanel { }` and `drawAbovePanel { }` draw once for the whole plot. Inside them, `at(x, y)` gives the place of a data value.
