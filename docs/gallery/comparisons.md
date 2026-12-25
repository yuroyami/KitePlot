# Comparisons

The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).

## Bars

![Bars](barChart.svg)

```kotlin
fun barChart(): PlotSpec {
    val languages = listOf("Kotlin" to 48, "Swift" to 35, "Rust" to 31, "Go" to 27, "Dart" to 12)
    return plot {
        title = "Projects by language"
        bar(languages, x = { it.first }, y = { it.second }) { cornerRadius(4f) }
        flip()
        xAxis { reverse() }
    }
}
```

## Grouped bars

![Grouped bars](groupedBars.svg)

```kotlin
fun groupedBars(): PlotSpec = plot {
    title = "Sales by region"
    bar(sales, x = { it.month }, y = { it.amount }) { colorBy { it.region }; dodge(); cornerRadius(2f) }
    yAxis { title = "Thousand euros" }
}
```

## Stacked bars

![Stacked bars](stackedBars.svg)

```kotlin
fun stackedBars(): PlotSpec = plot {
    title = "Sales in total"
    bar(sales, x = { it.month }, y = { it.amount }) { colorBy { it.region }; stack() }
    yAxis { title = "Thousand euros" }
}
```

## Lollipop

![Lollipop](lollipopChart.svg)

```kotlin
fun lollipopChart(): PlotSpec {
    val scores = listOf("Ada" to 7.5, "Bo" to 4.2, "Cy" to 9.1, "Di" to 6.0, "Ed" to 3.3, "Flo" to 8.4)
    return plot {
        title = "Test scores"
        lollipop(scores.sortedByDescending { it.second }, x = { it.first }, y = { it.second })
    }
}
```

## Dumbbell

![Dumbbell](dumbbellChart.svg)

```kotlin
fun dumbbellChart(): PlotSpec {
    class Country(val name: String, val before: Double, val after: Double)

    val countries = listOf(Country("Chile", 77.1, 80.7), Country("Ghana", 58.9, 64.1), Country("India", 63.4, 70.8), Country("Japan", 81.1, 84.5), Country("Peru", 71.6, 76.7))
    return plot {
        title = "Life expectancy"
        dumbbell(countries, x = { it.name }, from = { it.before }, to = { it.after }, fromLabel = "2000", toLabel = "2020")
        flip()
        yAxis { title = "Years"; includeZero = false }
    }
}
```

## Waterfall

![Waterfall](waterfallChart.svg)

```kotlin
fun waterfallChart(): PlotSpec {
    val steps = listOf("Revenue" to 420, "Costs" to -180, "Wages" to -95, "Grants" to 30, "Tax" to -40)
    return plot {
        title = "From revenue to profit"
        waterfall(steps, x = { it.first }, delta = { it.second }, total = "Profit")
    }
}
```

## Funnel

![Funnel](funnelChart.svg)

```kotlin
fun funnelChart(): PlotSpec {
    val stages = listOf("Visit" to 1000, "Sign up" to 420, "Trial" to 260, "Paid" to 90)
    return plot {
        title = "From visit to purchase"
        funnel(stages, stage = { it.first }, value = { it.second })
    }
}
```

## Bullet

![Bullet](bulletChart.svg)

```kotlin
fun bulletChart(): PlotSpec {
    class Measure(val name: String, val value: Double, val target: Double)

    val measures = listOf(Measure("Revenue", 270.0, 250.0), Measure("Profit", 220.0, 260.0), Measure("Orders", 160.0, 200.0))
    return plot {
        title = "Results against targets"
        bullet(measures, measure = { it.name }, value = { it.value }, target = { it.target }, ranges = { listOf(150, 225, 300) })
    }
}
```

## Gantt

![Gantt](ganttChart.svg)

```kotlin
fun ganttChart(): PlotSpec {
    class Task(val name: String, val start: LocalDate, val end: LocalDate)

    val plan = listOf(
        Task("Research", day(0), day(9)), Task("Design", day(7), day(18)), Task("Build", day(14), day(40)),
        Task("Test", day(30), day(45)), Task("Launch", day(44), day(48)),
    )
    return plot {
        title = "Project plan"
        gantt(plan, task = { it.name }, start = { it.start }, end = { it.end })
    }
}
```
