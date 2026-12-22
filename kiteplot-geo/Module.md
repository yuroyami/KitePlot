# Module kiteplot-geo

Map projections and a GeoJSON reader for KitePlot. A projection turns a longitude and a latitude into a place on a flat
map. The marks that draw maps are not here yet.

```kotlin
val map = Projection.equalEarth()
val out = DoubleArray(2)
if (map.project(longitude = 2.35, latitude = 48.86, out)) println("${out[0]}, ${out[1]}")

val world = GeoJson.parse(text)
world.problems.forEach(::println)
```

- For filled regions, take a projection that keeps areas: `equalEarth` for the world and `albers` for a country.
- `mercator` matches web map tiles. Do not use it to compare areas.
- The globe is a sphere, not an ellipsoid. The difference is too small to see in a chart.
- `GeoJson.parse` never throws for a bad file. It returns the good features and a list of problems.

# Package io.github.yuroyami.kiteplot.geo

Projections, features and the GeoJSON reader.
