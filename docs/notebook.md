# Notebooks

## Kotlin Notebook and Jupyter

Add `kiteplot-notebook` in the first cell. A plot then shows as the result of a cell, and the functions of KitePlot need no import:

```kotlin
@file:DependsOn("io.github.yuroyami:kiteplot-notebook:<version>")
```

```kotlin
plot { line(listOf(1, 2, 3, 4), x = { it }, y = { it * it }) }
```

`PlotOutput.width`, `PlotOutput.height` and `PlotOutput.dark` set the look of the cells that run after them.

## Kotlin DataFrame

`kiteplot-dataframe` turns a frame into a table:

```kotlin
val table = DataFrame.readCsv("sales.csv").toDataTable()
plot { line(table, x = "date", y = "total") }
```

A column inside a column group has its path as name, for example `"price/open"`.
