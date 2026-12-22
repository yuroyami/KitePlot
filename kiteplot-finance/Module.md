# Module kiteplot-finance

Indicators and price series for KitePlot. Every indicator takes prices in time order and returns one value for each price.
A value is NaN until there are enough prices for it, so a line starts where the indicator starts.

```kotlin
val close = days.map { it.close }.toDoubleArray()
val bands = Indicators.bollinger(close)

plot {
    candlestick(days, x = { it.date }, open = { it.open }, high = { it.high }, low = { it.low }, close = { it.close })
    line(days.indices.toList(), x = { days[it].date }, y = { bands.middle[it] }) { name = "20 day mean" }
}
```

- `Indicators` has the simple and the exponential moving average, Bollinger bands, RSI, MACD, the average true range and the
  Ichimoku cloud. The numbers follow TA-Lib.
- `heikinAshi` averages candles.
- `renkoChart`, `kagiChart` and `pointAndFigureChart` show the moves of a price without time. `volumeProfileChart` shows the
  volume at each price, and `depthChart` shows an order book. `renko`, `kagi`, `pointAndFigure`, `volumeProfile` and `depth`
  give the numbers behind them.

# Package io.github.yuroyami.kiteplot.finance

Indicators and price series.
