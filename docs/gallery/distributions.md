# Distributions

The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).

## Histogram

![Histogram](histogramChart.svg)

```kotlin
fun histogramChart(): PlotSpec = plot {
    title = "Flipper length of penguins"
    histogram(penguins, x = { it.flipper }) { colorBy { it.species }; binWidth(5.0) }
    xAxis { title = "Millimeters" }
    yAxis { title = "Penguins" }
}
```

## Density

![Density](densityChart.svg)

```kotlin
fun densityChart(): PlotSpec = plot {
    title = "Flipper length of penguins"
    density(penguins, x = { it.flipper }) { colorBy { it.species } }
    xAxis { title = "Millimeters" }
}
```

## Box plot

![Box plot](boxPlot.svg)

```kotlin
fun boxPlot(): PlotSpec = plot {
    title = "Body mass by species and island"
    boxplot(penguins, x = { it.species }, y = { it.mass }) { colorBy { it.island } }
    yAxis { title = "Grams"; includeZero = false }
}
```

## Violin plot

![Violin plot](violinPlot.svg)

```kotlin
fun violinPlot(): PlotSpec = plot {
    title = "Body mass by species"
    violin(penguins, x = { it.species }, y = { it.mass })
    yAxis { title = "Grams"; includeZero = false }
}
```

## Beeswarm

![Beeswarm](beeswarm.svg)

```kotlin
fun beeswarm(): PlotSpec = plot {
    title = "Every penguin once"
    point(penguins, x = { it.species }, y = { it.mass }) { colorBy { it.species }; swarm(); size(5f) }
    yAxis { title = "Grams"; includeZero = false }
}
```

## Raincloud plot

![Raincloud plot](raincloudPlot.svg)

```kotlin
fun raincloudPlot(): PlotSpec = plot {
    title = "Bill length by species"
    raincloud(penguins, group = { it.species }, value = { it.bill })
}
```

## Ridgeline plot

![Ridgeline plot](ridgelinePlot.svg)

```kotlin
fun ridgelinePlot(): PlotSpec {
    val random = Random(53)
    val temperatures = listOf("Jan", "Mar", "May", "Jul", "Sep", "Nov").flatMapIndexed { m, month ->
        List(90) { month to 4 + 18 * sin(PI * m / 5.0) + random.normal(0.0, 3.5) }
    }
    return plot {
        title = "Temperature by month (°C)"
        ridgeline(temperatures, group = { it.first }, value = { it.second })
    }
}
```

## Cumulative distribution

![Cumulative distribution](cumulativeShare.svg)

```kotlin
fun cumulativeShare(): PlotSpec = plot {
    title = "Share of penguins up to a mass"
    ecdf(penguins, x = { it.mass }) { colorBy { it.species } }
    xAxis { title = "Grams" }
}
```
