# Time and live data

## Durations

A `Duration` gets a number axis with ticks on whole seconds, minutes, hours or days. This plot also has a callout, and a colorbar whose
pointed end stands for the values above `colorRange`:

```kotlin
--8<-- "samples/src/Guides.kt:durations"
```

![Times of ten kilometers in minutes and seconds, colored by pulse](images/durations.svg)

- `NumberFormat.duration(DurationUnit.MILLISECONDS)` writes plain numbers as durations.
- With a `format` or a `unit` of your own, the axis counts in seconds.

## Time zones and formats

An `Instant` shows at the local time of the axis zone. Without a `timeZone` on the axis, a plot in Compose uses the zone of the device, and a file uses UTC. Ticks sit on whole local hours and days, also across a change to daylight saving time.

```kotlin
--8<-- "samples/src/Guides.kt:time"
```

![Server load over two days, in percent](images/time.svg)

!!! note "On the web"
    A browser gives Kotlin no named time zones, so `TimeZoneContext.System.get("Europe/Paris")` fails there. Add the artifact `org.jetbrains.kotlinx:kotlinx-datetime-zoneinfo`, which holds the data, and use `TimeZoneContext.Bundled.get("Europe/Paris")`. It adds about 1 MB. UTC, fixed offsets and the zone of the browser work without it.

- `LocalPlotTimeZone` sets one zone for all plots of a screen, for example in a screenshot test.
- `spec.inTimeZone(zone)` does the same for a plot that goes into a file.
- An axis with a trading calendar stays in UTC until you set its zone, because its hours are the ones of a market.

A format changes the ticks, the tooltip and the screen reader text together.

## Live data

`stream` draws the newest samples of a `TimeSeriesRing`. The ring has a fixed size and drops its oldest samples. One thread can append while the plot reads.

```kotlin
--8<-- "samples/src/Guides.kt:stream"
```

![Two live waves](images/stream.svg)

`window` is how much time the plot shows, in the time unit of the ring. In Compose, a sideways drag goes back in the history.

### A waterfall of spectra

`streamRaster` draws a ring as a live grid of colors. Each sample is one column, and each channel is one row:

```kotlin
--8<-- "samples/src/Guides.kt:waterfall"
```

![A spectrum over time, as colors](images/waterfall.svg)

- `values` sets the values at the ends of the colors. They stay fixed while the plot moves.
- `xAxis { reverse() }` puts the newest spectrum on the left. `flip()` lets the time run along the y axis.
- KitePlot does not compute the spectra. Fill the ring from your own FFT.
- The images of old samples stay as they are, so a frame draws only the newest columns.

For data that is large but does not change, see [Large data](big-data.md).
