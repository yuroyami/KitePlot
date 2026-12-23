# Module kiteplot-notebook

Shows a plot as the result of a cell in Kotlin Notebook and in Jupyter with the Kotlin kernel. JVM only.

```kotlin
@file:DependsOn("io.github.yuroyami:kiteplot-notebook:<version>")
```

```kotlin
plot { line(listOf(3, 5, 4, 8), x = { it }, y = { it * it }) }
```

The cell shows an SVG. `PlotOutput` sets its size and its theme:

```kotlin
PlotOutput.width = 900f
PlotOutput.dark = true
```

# Package io.github.yuroyami.kiteplot.notebook

The notebook integration.
