# Shares and cycles

The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).

## Donut

![Donut](donutChart.svg)

```kotlin
fun donutChart(): PlotSpec = polarPlot {
    title = "Budget of one month"
    innerRadius = 0.55
    pie(budget, value = { it.second }, category = { it.first }, labels = PieLabels.Outside)
}
```

## Waffle

![Waffle](waffleChart.svg)

```kotlin
fun waffleChart(): PlotSpec = plot {
    title = "Budget, one square for each percent"
    waffle(budget, value = { it.second }, category = { it.first })
}
```

## Pictogram

![Pictogram](pictogramChart.svg)

```kotlin
fun pictogramChart(): PlotSpec {
    val commuters = listOf("Bus" to 62.0, "Bike" to 38.0, "Walk" to 25.0)
    return plot {
        title = "Way to work, one icon for 10 people"
        pictogram(commuters, value = { it.second }, category = { it.first }, unit = 10.0)
    }
}
```

## Gauge

![Gauge](gaugeChart.svg)

```kotlin
fun gaugeChart(): PlotSpec = plot {
    title = "Battery"
    gauge(68.0, label = "68%")
}
```

## Radar

![Radar](radarChart.svg)

```kotlin
fun radarChart(): PlotSpec {
    val skills = listOf("Speed" to 7, "Power" to 5, "Range" to 8, "Safety" to 9, "Comfort" to 6, "Price" to 4)
    return polarPlot {
        title = "Profile of a car"
        line(skills, x = { it.first }, y = { it.second })
        point(skills, x = { it.first }, y = { it.second })
    }
}
```

## Wind rose

![Wind rose](windRose.svg)

```kotlin
fun windRose(): PlotSpec {
    class Wind(val direction: String, val strength: String, val hours: Double)

    val random = Random(61)
    val winds = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW").flatMapIndexed { i, direction ->
        listOf("Calm", "Breeze", "Gale").map { Wind(direction, it, (if (i in 4..6) 9.0 else 3.0) + random.nextDouble(0.0, 4.0)) }
    }
    return polarPlot {
        title = "Hours of wind by direction"
        rose(winds, direction = { it.direction }, value = { it.hours }, group = { it.strength })
    }
}
```

## Heatmap

![Heatmap](heatmap.svg)

```kotlin
fun heatmap(): PlotSpec {
    class Visits(val day: String, val hour: String, val count: Int)

    val random = Random(29)
    val visits = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").flatMapIndexed { d, day ->
        listOf("0-4", "4-8", "8-12", "12-16", "16-20", "20-24").mapIndexed { h, hour ->
            Visits(day, hour, 10 + (if (d < 5) 40 - 12 * kotlin.math.abs(h - 3) else 15 + 5 * h) + random.nextInt(12))
        }
    }
    return plot {
        title = "Visits by day and hour"
        tile(visits, x = { it.day }, y = { it.hour }, value = { it.count })
    }
}
```

## Calendar heatmap

![Calendar heatmap](calendar.svg)

```kotlin
fun calendar(): PlotSpec {
    val random = Random(5)
    val commits = List(182) { Reading(day(it), if (it % 7 >= 5) random.nextDouble(0.0, 3.0) else random.nextDouble(2.0, 12.0)) }
    return plot {
        title = "Commits per day"
        calendarHeatmap(commits, date = { it.date }, value = { it.value })
    }
}
```
