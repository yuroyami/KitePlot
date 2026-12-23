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

## Nights and weekends

A trading calendar takes the closed hours out of the time axis, so the candles have no gaps:

```kotlin
xAxis { calendar(TradingCalendar(open = LocalTime(9, 30), close = LocalTime(16, 0))) }
```
