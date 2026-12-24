# Module kiteplot-geo

Maps for KitePlot: regions, symbols, routes, hexagons, map tiles and labels in ten map projections, and a GeoJSON reader. A projection turns a
longitude and a latitude into a place on a flat map.

```kotlin
val world = GeoJson.parse(text)
world.problems.forEach(::println)

plot {
    geoMap(Projection.equalEarth()) {
        sphere()
        graticule()
        regions(world.features) { colorBy { it.properties["income"] as? Double } }
        symbols(cities, longitude = { it.lon }, latitude = { it.lat }) { describe { it.name } }
        routes(flights, path = { greatCirclePath(it.from.lon, it.from.lat, it.to.lon, it.to.lat) })
    }
}
```

- For filled regions, take a projection that keeps areas: `equalEarth` for the world and `albers` for a country.
- `mercator` matches web map tiles, and `tiles` draws them. Your app loads the pictures. Do not use it to compare areas.
- `orthographic` shows the globe from far away. Regions end at its horizon.
- A region that crosses the edge of the map is cut there, so it does not draw a stripe over the map.
- The globe is a sphere, not an ellipsoid. The difference is too small to see in a chart.
- `GeoJson.parse` never throws for a bad file. It returns the good features and a list of problems.

# Package io.github.yuroyami.kiteplot.geo

The map marks, projections, features and the GeoJSON reader.
