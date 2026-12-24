# Maps

The module `kiteplot-geo` draws maps. `geoMap` takes a projection, and every mark inside of it takes longitudes and latitudes in degrees.

```kotlin
--8<-- "samples/src/Topics.kt:map"
```

![Routes from Lisbon to six cities on a map of the globe](images/map.svg)

## Regions

The module `kiteplot-geo-data` has the countries of the world, from the public domain map Natural Earth:

```kotlin
--8<-- "samples/src/Topics.kt:countries"
```

![The countries of the world, colored by their continent](images/countries.svg)

The `id` of a country is its ISO code of three letters, so `colorBy { income[it.id] }` colors it by your own data. The map is for a scale of 1:110 million, so very small countries are not on it. Its borders show who controls a place, and not who claims it.

For other regions, more detail or other borders, read a GeoJSON file:

```kotlin
val world = GeoJson.parse(text)
world.problems.forEach(::println)

plot {
    geoMap(Projection.equalEarth()) {
        sphere()
        regions(world.features) { colorBy { it.properties["income"] as? Double } }
    }
}
```

`GeoJson.parse` does not throw for a bad file. It returns the good features and a list of problems. A region that the file cuts at 180 degrees is whole again on a map that goes on there.

## Projections

| Use | Projection |
|---|---|
| Regions of the world, filled by a value | `equalEarth()` |
| The world, for looking up places | `robinson()`, `naturalEarth()` |
| A country that is wide from east to west | `albers(...)`, `lambertConformal(...)` |
| The globe from far away | `orthographic(...)` |
| Distances from one place | `azimuthalEquidistant(...)` |
| Around a pole | `stereographic(...)` |
| Map tiles | `mercator()` |

`equalEarth` and `albers` keep areas, so take one of them for filled regions. `mercator` makes places near the poles far too large. All projections agree with PROJ, the library that most map software uses, for a globe that is a sphere.

## Many places

`hexbins` counts places in hexagons, for data with too many places to draw:

```kotlin
--8<-- "samples/src/Topics.kt:hexmap"
```

![Six thousand places counted in hexagons](images/hexmap.svg)

## Map tiles

`tiles` puts the pictures of a tile server under the map. KitePlot loads nothing itself. Your app gives the pictures that it has, and starts to load the others:

```kotlin
--8<-- "samples/src/Topics.kt:tiles"
```

- `load` can run many times for the same tile, so remember the tiles that are on their way.
- In Compose, keep the pictures in a `mutableStateMapOf`. The plot draws again when one arrives.
- Follow the rules of the tile server, such as its text for `attribution`.
