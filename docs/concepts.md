# Concepts

A plot has four parts:

- **Data**: a list of your objects, or a table with named columns.
- **Marks**: what draws each row, such as `line`, `point`, `bar` or `area`. A mark with a computation in it, such as `histogram`, `smooth` or `boxplot`, computes its values from your rows first.
- **Channels**: which value of a row a mark reads. `x` and `y` are channels. `colorBy`, `shapeBy` and `sizeBy` are more of them.
- **Scales**: how a value becomes a place or a color. KitePlot fits each scale to all layers. [Axes](axes.md) and [Color](color.md) show how to change them.

`plot { }` puts these parts into a value, the spec. `Plot` shows a spec, and `toSvg` writes it to a file. A spec never changes, so for new data you make a new one.

## Data in columns

Each mark also reads a `DataTable` by column name. The names become the axis titles:

```kotlin
--8<-- "samples/src/GetStarted.kt:table"
```

![Bars of the total for three regions](images/table.svg)

A column wraps its array and does not copy it, so do not change the array while a plot uses it.

## Stacks

`stack()` puts the groups of bars or areas on each other, and `stack(normalize = true)` shows shares. With `centered = true`, the middle of each stack is at zero, which makes a stream graph:

```kotlin
--8<-- "samples/src/Guides.kt:streamgraph"
```

![A stream graph of the plays of four genres](images/streamgraph.svg)

`dodge()` puts the groups of bars side by side.

## Missing values

A `null` or a `NaN` is a missing value. A line has a gap there. The screen reader summary says how many values are missing.

## Small plots

Every label, title and legend stays inside the plot. A long title wraps, and a legend with no room left counts the entries that it leaves out. A small plot drops its texts one after another, so the marks keep their room.
