# Trends

The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).

## Line

![Line](lineChart.svg)

```kotlin
fun lineChart(): PlotSpec {
    val random = Random(1)
    val steps = List(28) { Reading(day(it), 8200 + 2600 * sin(it / 3.0) + random.normal(0.0, 700.0)) }
    return plot {
        title = "Steps per day"
        hband(8000.0, 12000.0) { name = "Goal" }
        line(steps, x = { it.date }, y = { it.value }) { name = "Steps"; curve(Curve.Monotone) }
    }
}
```

## Rolling mean

![Rolling mean](rollingMean.svg)

```kotlin
fun rollingMean(): PlotSpec {
    val random = Random(5)
    val visits = List(120) { Reading(day(it), 400 + it * 2.2 + 70 * sin(it / 1.1) + random.normal(0.0, 45.0)) }
    return plot {
        title = "Visits, with a mean of 7 days"
        point(visits, x = { it.date }, y = { it.value }) { name = "One day"; alpha(0.35f); size(4f) }
        rolling(visits, x = { it.date }, y = { it.value }, window = 7) { name = "Mean"; lineWidth(2.5f) }
    }
}
```

## Forecast with a band

![Forecast with a band](forecast.svg)

```kotlin
fun forecast(): PlotSpec {
    class Month(val date: kotlinx.datetime.LocalDate, val low: Double, val value: Double, val high: Double)

    val today = 60
    val months = List(100) {
        val value = 50 + it * 0.3 + 8 * sin(it / 9.0)
        val spread = maxOf(0, it - today) * 0.35
        Month(day(it), value - spread, value, value + spread)
    }
    return plot {
        title = "Demand and its forecast"
        area(months.drop(today), x = { it.date }, y = { it.high }) { yMin { it.low }; name = "Likely range"; alpha(0.5f) }
        line(months, x = { it.date }, y = { it.value }) { name = "Demand"; sharesColor() }
        vline(day(today)) { name = "Today"; dash(4f, 4f) }
        yAxis { includeZero = false }
    }
}
```

## Stacked areas

![Stacked areas](stackedArea.svg)

```kotlin
fun stackedArea(): PlotSpec {
    class Power(val hour: Int, val source: String, val gigawatts: Double)

    val mix = (0..24).flatMap { hour ->
        val sun = maxOf(0.0, sin((hour - 6) / 12.0 * kotlin.math.PI))
        listOf(Power(hour, "Wind", 14 + 4 * sin(hour / 4.0)), Power(hour, "Solar", 26 * sun), Power(hour, "Gas", 30 - 17 * sun))
    }
    return plot {
        title = "Power over one day"
        area(mix, x = { it.hour }, y = { it.gigawatts }) { colorBy { it.source }; stack() }
        xAxis { title = "Hour"; ticks(listOf(0, 6, 12, 18, 24)) }
        yAxis { title = "GW" }
    }
}
```

## Two y axes

![Two y axes](twoAxes.svg)

```kotlin
fun twoAxes(): PlotSpec {
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val rain = months.zip(listOf(80, 60, 55, 45, 50, 30, 20, 25, 45, 70, 90, 95))
    val warmth = months.zip(listOf(4, 5, 9, 13, 17, 21, 24, 23, 19, 14, 9, 5))
    return plot {
        title = "Climate"
        bar(rain, x = { it.first }, y = { it.second }) { name = "Rain"; alpha(0.6f) }
        yAxis { title = "Rain (mm)" }
        secondaryY({ title = "Temperature (°C)" }) {
            line(warmth, x = { it.first }, y = { it.second }) { name = "Temperature" }
        }
    }
}
```

## Candlestick

![Candlestick](candlestickChart.svg)

```kotlin
fun candlestickChart(): PlotSpec = plot {
    title = "Price per day"
    candlestick(candles, x = { it.date }, open = { it.open }, high = { it.high }, low = { it.low }, close = { it.close })
    rolling(candles, x = { it.date }, y = { it.close }, window = 9) { name = "Mean of 9 days" }
}
```

## Slope

![Slope](slopeChart.svg)

```kotlin
fun slopeChart(): PlotSpec {
    class Share(val year: String, val region: String, val percent: Int)

    val shares = listOf(
        Share("2015", "North", 32), Share("2025", "North", 41), Share("2015", "South", 28), Share("2025", "South", 22),
        Share("2015", "East", 25), Share("2025", "East", 27), Share("2015", "West", 15), Share("2025", "West", 10),
    )
    return plot {
        title = "Share of sales (%)"
        slope(shares, x = { it.year }, y = { it.percent }, series = { it.region })
    }
}
```

## Bump

![Bump](bumpChart.svg)

```kotlin
fun bumpChart(): PlotSpec {
    class Place(val week: Int, val rank: Int, val team: String)

    val weeks = listOf("ABCD", "BACD", "BCAD", "DCAB", "DACB")
    val names = mapOf('A' to "Ash", 'B' to "Birch", 'C' to "Cedar", 'D' to "Elm")
    val places = weeks.flatMapIndexed { w, order -> order.mapIndexed { r, team -> Place(w + 1, r + 1, names.getValue(team)) } }
    return plot {
        title = "Place in the league"
        bump(places, x = { it.week }, rank = { it.rank }, series = { it.team })
        xAxis { title = "Week" }
    }
}
```

## Live stream

![Live stream](liveSignal.svg)

```kotlin
fun liveSignal(): PlotSpec {
    val ring = TimeSeriesRing(capacity = 20_000, channels = 2)
    for (t in 0L until 12_000L) ring.append(t, floatArrayOf(sin(t / 400f), 0.5f * sin(t / 170f)), 0)
    return plot {
        title = "Two channels of a sensor"
        stream(ring, window = 6_000, channel = 0) { name = "Left" }
        stream(ring, window = 6_000, channel = 1) { name = "Right" }
    }
}
```
