# Axes

The type of a value picks its axis:

| Values | Axis |
|---|---|
| Numbers and `Duration` | numbers |
| `Instant`, `LocalDate`, `LocalDateTime` | time |
| Text, enums and everything else | categories |

An axis picks round ticks and writes each one exactly, so no two ticks read the same. `xAxis { }` and `yAxis { }` change it:

| To | Write |
|---|---|
| Set the title | `title = "Speed"` |
| Fix the ends | `limits(0.0, 100.0)`. A null end follows the data. |
| Write the numbers your way | `format(NumberFormat.percent())` |
| Get more or fewer ticks | `tickCount(4)` |
| Place the ticks yourself | `ticks(listOf(0, 50, 100), listOf("low", "mid", "high"))` |
| Use a logarithmic scale | `log()` |
| Run from high to low | `reverse()` |
| Hide the axis, or only its grid lines | `hide()`, `hideGrid()` |

A `format` also changes the tooltip and the screen reader text. `flip()` in the plot swaps the two axes, for bars that run sideways.

For durations, time zones and live data, see [Time and live data](time.md).

## Units

`unit` names the unit of an axis. With `prefix = true`, the axis also picks the SI multiple that fits the values, so your data stays in meters while the axis counts in kilometers:

```kotlin
--8<-- "samples/src/Topics.kt:units"
```

![A line of the distance in kilometers over the time in hours](images/units.svg)

- Tooltips and screen readers name the unit too: `6.2 km`.
- An axis with no title shows the unit in its place. A plot that is too small for axis titles puts the unit after each number.
- A column can bring its unit: `table.withUnit("distance", "m", prefix = true)`.
- Units with a power or a quotient, such as `m²` and `km/h`, and `kg` take no prefix.

`colorUnit` and `sizeUnit` do the same for the color bar, the size legend and the tooltips of `colorBy` and `sizeBy`:

```kotlin
--8<-- "samples/src/Topics.kt:peaks"
```

![Points colored by height, with a color bar in kilometers](images/peaks.svg)

## The order of categories

- Enums keep the order of their declaration. Numbers and dates are sorted. Texts keep the order of their first rows.
- `xAxis { naturalOrder() }` sorts texts with the numbers in them in order, so "item 9" comes before "item 10".
- `xAxis { order(listOf("low", "mid", "high")) }` sets the order. Other categories come after these.

## A second y axis

`secondaryY { }` draws its layers against a second scale, with its axis on the right. See [Two y axes](gallery/trends.md#two-y-axes).

Two scales can suggest a link that is not there. Two plots with a shared x axis are safer. See [Dashboards](dashboards.md).

## Large values with a small range

`yAxis { offset() }` shortens labels such as 1,000.001 and 1,000.002: the title says "Pressure (+1,000)", and the labels count from there.
