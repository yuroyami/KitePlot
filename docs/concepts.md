# Concepts

A plot has four parts:

- **Data**: a list of your objects, or a table with named columns.
- **Marks**: what draws each row, such as `line`, `point`, `bar` or `area`. A mark with a computation in it, such as `histogram`, `smooth` or `boxplot`, computes its values from your rows first.
- **Channels**: which value of a row a mark reads. `x` and `y` are channels. `colorBy`, `shapeBy` and `sizeBy` are more of them.
- **Scales**: how a value becomes a place or a color. KitePlot fits each scale to all layers. `xAxis { }` and `yAxis { }` change it.

## Color by a value

`colorBy` gives each level its own color, splits the layer by that level, and adds a legend. `color` sets a fixed color and adds nothing.

```kotlin
--8<-- "samples/src/Guides.kt:histogram"
```

![A histogram of flipper lengths with one color for each species](images/histogram.svg)

`categoryColors(mapOf("Error" to red))` gives a category a color of your own.

## Looks that do not need color

`shapeBy` gives points a shape for each category, and `dashBy` gives lines, segments and arrows a dash. Together with `colorBy` they keep a chart readable in print:

```kotlin
--8<-- "samples/src/Guides.kt:dashes"
```

![Three lines of sales with one dash and one color each](images/dashes.svg)

`alpha { row -> ... }` sets the opacity of each row.

## Colors in steps

A number goes through a smooth colormap. `colorSteps` shows flat colors in its place, so a reader can tell the class of a value:

```kotlin
--8<-- "samples/src/Guides.kt:steps"
```

![A heatmap of fine dust in four flat colors](images/steps.svg)

- `colorSteps(5)` picks about five steps with round values between them.
- `colorQuantiles(5)` gives each color the same number of values, for data with a few very large ones.
- `colorRange` sets the ends of a scale. A pointed end of the colorbar stands for values beyond them.

## Data in columns

Each mark also reads a `DataTable` by column name. The names become the axis titles:

```kotlin
--8<-- "samples/src/GetStarted.kt:table"
```

![Bars of the total for three regions](images/table.svg)

A column wraps its array and does not copy it, so do not change the array while a plot uses it.

## Units

`unit` names the unit of an axis. With `prefix = true`, the axis also picks the SI multiple that fits the values, so your data stays in meters while the axis counts in kilometers:

```kotlin
--8<-- "samples/src/Topics.kt:units"
```

![A line of the distance in kilometers over the time in hours](images/units.svg)

- Tooltips and screen readers name the unit too: `6.2 km`.
- An axis with no title shows the unit in its place. A plot that is too small for axis titles puts the unit after each number.
- A column can bring its unit: `table.withUnit("distance", "m", prefix = true)`.
- `colorUnit` and `sizeUnit` do the same for the color bar, the size legend and the tooltips of `colorBy` and `sizeBy`.
- Units with a power or a quotient, such as `m²` and `km/h`, and `kg` take no prefix.

```kotlin
--8<-- "samples/src/Topics.kt:peaks"
```

![Points colored by height, with a color bar in kilometers](images/peaks.svg)

## The order of categories

- Enums keep the order of their declaration. Numbers and dates are sorted. Texts keep the order of their first rows.
- `xAxis { naturalOrder() }` sorts texts with the numbers in them in order, so "item 9" comes before "item 10".
- `xAxis { order(listOf("low", "mid", "high")) }` sets the order. Other categories come after these.

## Reference lines

`hline` and `vline` mark a value, and `hband` and `vband` mark a range. `abline` draws `y = slope * x + intercept` and does not change the axes. `nudge` moves a text away from its point:

```kotlin
--8<-- "samples/src/Guides.kt:reference"
```

![Predicted against measured values with the line where both are equal](images/reference.svg)

`callout` writes one text about a place, with a line that leads to it. `leader()` draws the same line for each text of a `text` mark.

## Stacks

`stack()` puts the groups of bars or areas on each other, and `stack(normalize = true)` shows shares. With `centered = true`, the middle of each stack is at zero, which makes a stream graph:

```kotlin
--8<-- "samples/src/Guides.kt:streamgraph"
```

![A stream graph of the plays of four genres](images/streamgraph.svg)

## Large values with a small range

`yAxis { offset() }` shortens labels such as 1,000.001 and 1,000.002: the title says "Pressure (+1,000)", and the labels count from there.

## Missing values

A `null` or a `NaN` is a missing value. A line has a gap there. The screen reader summary says how many values are missing.

## Math in labels

Titles, legends and text marks take TeX math:

```kotlin
--8<-- "samples/src/Guides.kt:math"
```

![An exponential decay with a formula in its title](images/math.svg)
