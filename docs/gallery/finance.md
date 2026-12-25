# Finance

The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).

## Bollinger bands

![Bollinger bands](bollingerBands.svg)

```kotlin
fun bollingerBands(): PlotSpec {
    val bands = Indicators.bollinger(prices)
    val days = prices.indices.toList()
    return plot {
        title = "Price with Bollinger bands"
        area(days, x = { day(it) }, y = { bands.upper[it] }) { yMin { bands.lower[it] }; name = "Two deviations"; alpha(0.3f) }
        line(days, x = { day(it) }, y = { bands.middle[it] }) { name = "Mean of 20 days"; sharesColor() }
        line(days, x = { day(it) }, y = { prices[it] }) { name = "Price" }
        yAxis { includeZero = false }
    }
}
```

## Renko

![Renko](renkoBricks.svg)

```kotlin
fun renkoBricks(): PlotSpec = plot {
    title = "Renko, one brick for each 3 points"
    renkoChart(prices, size = 3.0)
}
```

## Kagi

![Kagi](kagiLines.svg)

```kotlin
fun kagiLines(): PlotSpec = plot {
    title = "Kagi, a turn after 5 points"
    kagiChart(prices, reversal = 5.0)
}
```

## Point and figure

![Point and figure](pointAndFigurePlot.svg)

```kotlin
fun pointAndFigurePlot(): PlotSpec = plot {
    title = "Point and figure"
    pointAndFigureChart(prices, box = 1.5)
}
```

## Volume profile

![Volume profile](volumeAtPrice.svg)

```kotlin
fun volumeAtPrice(): PlotSpec {
    val random = Random(12)
    return plot {
        title = "Volume at each price"
        volumeProfileChart(prices, DoubleArray(prices.size) { random.nextDouble(10.0, 100.0) })
    }
}
```

## Market depth

![Market depth](orderBook.svg)

```kotlin
fun orderBook(): PlotSpec {
    val random = Random(4)
    val bids = List(40) { Order(price = 100 - 0.1 * (it + 1), size = random.nextDouble(1.0, 9.0)) }
    val asks = List(40) { Order(price = 100 + 0.1 * (it + 1), size = random.nextDouble(1.0, 9.0)) }
    return plot {
        title = "Order book"
        depthChart(bids, asks)
    }
}
```
