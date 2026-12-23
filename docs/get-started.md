# Get started

A plot starts from your own objects. There is no special data type to learn:

```kotlin
--8<-- "samples/src/GetStarted.kt:data"
```

`plot { }` describes a plot. `line` draws one line through the rows. `x` and `y` say which value of a row goes on which axis:

```kotlin
--8<-- "samples/src/GetStarted.kt:first"
```

![A line of steps for seven days](images/first.svg)

The type of the value picks the axis. A `LocalDate` or an `Instant` gives a time axis, a number gives a number axis, and text or an enum gives categories.

## Show it

In Compose, `Plot` draws the plot with zoom, pan and a tooltip:

```kotlin
Plot(firstPlot(), Modifier.fillMaxWidth().height(320.dp))
```

With no user interface, `toSvg` and `toPng` make a file. See [Files and animations](export.md).

## Add layers

Each mark is a layer. Layers draw in the order you write them, and share the axes:

```kotlin
--8<-- "samples/src/GetStarted.kt:layers"
```

![The same line with a point for each day, over a shaded goal range](images/layers.svg)

`name` is the text of the layer in the legend. Two layers can not have the same name.
