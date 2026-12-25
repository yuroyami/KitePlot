# Maps

The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).

## Choropleth

![Choropleth](choropleth.svg)

```kotlin
fun choropleth(): PlotSpec = plot {
    title = "Rain on invented islands (cm)"
    geoMap(Projection.equalEarth()) {
        sphere()
        graticule()
        regions(islands) { colorBy { it.properties["rain"] as Double } }
    }
}
```

## Routes

![Routes](flightRoutes.svg)

```kotlin
fun flightRoutes(): PlotSpec = plot {
    title = "Flights from Port Ada"
    val red = PlotColor.rgb(0xC62828)
    val home = ports.first()
    geoMap(Projection.naturalEarth()) {
        sphere()
        regions(islands) { color(PlotColor.rgb(0xB8C4B0)) }
        routes(ports.drop(1), path = { greatCirclePath(home.longitude, home.latitude, it.longitude, it.latitude) }) { color(red) }
        symbols(ports, longitude = { it.longitude }, latitude = { it.latitude }) { sizeBy { it.flights }; color(red) }
    }
}
```

## Globe

![Globe](globe.svg)

```kotlin
fun globe(): PlotSpec = plot {
    title = "Continents"
    geoMap(Projection.orthographic(20.0, 25.0)) {
        sphere()
        graticule(15.0)
        regions(NaturalEarth.countries) { colorBy { it.properties["continent"] as String }; showInLegend = false }
    }
}
```

## Countries

![Countries](worldMap.svg)

```kotlin
fun worldMap(): PlotSpec = plot {
    title = "Letters in the name of each country"
    colormap = Colormap.Batlow
    geoMap(Projection.robinson()) {
        sphere()
        graticule()
        regions(NaturalEarth.countries) { colorBy { country -> (country.properties["name"] as String).count { it.isLetter() } } }
    }
}
```
