# Time and live data

## Time zones and formats

An `Instant` shows at the local time of the axis zone. The default zone is UTC. Ticks sit on whole local hours and days, also across a change to daylight saving time.

```kotlin
--8<-- "samples/src/Guides.kt:time"
```

![Server load over two days, in percent](images/time.svg)

!!! note "On the web"
    A browser gives Kotlin no named time zones, so `TimeZoneContext.System.get("Europe/Paris")` fails there. Add the artifact `org.jetbrains.kotlinx:kotlinx-datetime-zoneinfo`, which holds the data, and use `TimeZoneContext.Bundled.get("Europe/Paris")`. It adds about 1 MB. UTC, fixed offsets and the zone of the browser work without it.

A format changes the ticks, the tooltip and the screen reader text together.

## Live data

`stream` draws the newest samples of a `TimeSeriesRing`. The ring has a fixed size and drops its oldest samples. One thread can append while the plot reads.

```kotlin
--8<-- "samples/src/Guides.kt:stream"
```

![Two live waves](images/stream.svg)

`window` is how much time the plot shows, in the time unit of the ring. In Compose, a sideways drag goes back in the history.

For data that is large but does not change, see [Large data](big-data.md).
