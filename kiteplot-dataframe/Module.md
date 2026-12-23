# Module kiteplot-dataframe

Reads the columns of a [Kotlin DataFrame](https://github.com/Kotlin/dataframe) as plot data. JVM only.

```kotlin
val table = DataFrame.readCsv("sales.csv").toDataTable()
plot { line(table, x = "date", y = "total") }
```

A frame with typed columns, as a notebook makes it, also works row by row:

```kotlin
plot { line(sales.rows().toList(), x = { it.date }, y = { it.total }) }
```

# Package io.github.yuroyami.kiteplot.dataframe

The conversion of a frame and of one column.
