# Module kiteplot-geo-data

The countries of the world for maps with `kiteplot-geo`, on every platform and with no download. The data is from Natural Earth
at a scale of 1:110 million and is in the public domain.

```kotlin
plot {
    geoMap(Projection.equalEarth()) {
        sphere()
        regions(NaturalEarth.countries) { colorBy { income[it.id] } }
    }
}
```

- `NaturalEarth.countries` lists the countries with their name, their codes and their continent.
- `NaturalEarth.country("PRT")` gives one of them.
- The borders show who controls a place, and not who claims it. Read your own file with `GeoJson.parse` for another view.

# Package io.github.yuroyami.kiteplot.geo.data

`NaturalEarth`, the countries of the world.
