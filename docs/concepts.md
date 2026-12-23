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

## Missing values

A `null` or a `NaN` is a missing value. A line has a gap there. The screen reader summary says how many values are missing.

## Math in labels

Titles, legends and text marks take TeX math:

```kotlin
--8<-- "samples/src/Guides.kt:math"
```

![An exponential decay with a formula in its title](images/math.svg)
