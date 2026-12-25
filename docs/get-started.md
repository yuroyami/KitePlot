# Get started

## Add KitePlot

A Compose app needs one line. It brings `Plot` and all 2D marks.

=== "Gradle"

    ```kotlin title="build.gradle.kts"
    implementation("io.github.yuroyami:kiteplot-compose:0.1.0")
    ```

=== "Kotlin Toolchain"

    ```yaml title="module.yaml"
    dependencies:
      - io.github.yuroyami:kiteplot-compose:0.1.0
    ```

KitePlot needs Kotlin 2.5.0 or later with Gradle, or Kotlin Toolchain 0.15.0 or later.

For files, maps, finance and 3D there are [more modules](modules.md).

## Bring your data

A plot reads your own objects. There is no special data type to learn:

```kotlin
--8<-- "samples/src/GetStarted.kt:data"
```

## Describe a plot

`line` draws one line through the rows. `x` and `y` say which value of a row goes on which axis:

```kotlin
--8<-- "samples/src/GetStarted.kt:first"
```

![A line of steps for seven days](images/first.svg)

The type of the value picks the axis. A `LocalDate` or an `Instant` gives a time axis, a number gives a number axis, and text or an enum gives categories.

A mark such as `line` is a function with an import of its own: `io.github.yuroyami.kiteplot.line`.

## Show it

`Plot` is the composable. It fills the space that it gets:

```kotlin
val steps = remember { firstPlot() }
Plot(steps, Modifier.fillMaxWidth().height(320.dp))
```

- A pinch or the mouse wheel zooms, and a drag moves a zoomed plot. A double tap goes back.
- A tap or the mouse shows a tooltip.
- A tap on a legend entry hides its series.
- The arrow keys move from point to point, and a screen reader reads each one.

[Plots in Compose](compose.md) shows how to change this and how to control a plot from your code.

## Add layers

Each mark is a layer. Layers draw in the order you write them, and share the axes:

```kotlin
--8<-- "samples/src/GetStarted.kt:layers"
```

![The same line with a point for each day, over a shaded goal range](images/layers.svg)

`name` is the text of the layer in the legend. Two layers can not have the same name.

## Save it to a file

`toSvg` from the module `kiteplot-render-svg` needs no Compose and no screen:

```kotlin
val svg: String = firstPlot().toSvg(640f, 320f)
```

[Files and animations](export.md) shows PNG, WebP, GIF and video.

## What next

- [Concepts](concepts.md): the few ideas behind every plot.
- [Choosing a chart](choosing.md): from a question to a chart.
- [Gallery](gallery.md): every chart with its code.
