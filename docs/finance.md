# Finance

`candlestick` and `ohlc` are in `kiteplot-core`. The module `kiteplot-finance` adds the indicators and the charts that have no time axis.

```kotlin
--8<-- "samples/src/Topics.kt:finance"
```

![Candles with their mean above, and the RSI below](images/finance.svg)

`Indicators` has `sma`, `ema`, `bollinger`, `rsi`, `macd`, `atr` and `ichimoku`. Each one returns an array as long as its input. The first places are NaN until the indicator has enough values, and a line starts after them.

## Charts

| Chart | Call |
|---|---|
| Renko | `renkoChart(close, size)` |
| Kagi | `kagiChart(close, reversal)` |
| Point and figure | `pointAndFigureChart(close, box)` |
| Volume at each price | `volumeProfileChart(price, volume)` |
| Market depth | `depthChart(bids, asks)` |

## Drawing on a plot

A reader can draw trend lines, price levels and Fibonacci levels on any plot with straight axes. Set a tool, and a drag draws:

```kotlin
val state = rememberPlotState()
Button(onClick = { state.tool = DrawingTool.TrendLine }) { Text("Trend line") }
Plot(candles, state = state)
```

- A drag from an end of a drawing moves that end, and a drag from its line moves all of it.
- A tap places a `HorizontalLine`. A tap with the `Eraser` takes a drawing away, and so does the Delete key for the last one.
- Two fingers still zoom. `state.tool = null` gives the normal gestures back.

The drawings are values in `state.view.drawings`. They hold data values, so they stay on their prices in a zoom. Code can make them too, and a file shows them:

```kotlin
--8<-- "samples/src/Topics.kt:drawings"
```

![Candles with a trend line and Fibonacci levels](images/drawings.svg)

## Nights and weekends

A trading calendar takes the closed hours out of the time axis, so the candles have no gaps:

```kotlin
xAxis { calendar(TradingCalendar(open = LocalTime(9, 30), close = LocalTime(16, 0))) }
```
