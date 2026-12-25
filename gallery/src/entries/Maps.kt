/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.geo.Projection
import io.github.yuroyami.kiteplot.geo.data.NaturalEarth
import io.github.yuroyami.kiteplot.geo.geoMap
import io.github.yuroyami.kiteplot.geo.greatCirclePath
import io.github.yuroyami.kiteplot.plot

fun choropleth(): PlotSpec = plot {
    title = "Rain on invented islands (cm)"
    geoMap(Projection.equalEarth()) {
        sphere()
        graticule()
        regions(islands) { colorBy { it.properties["rain"] as Double } }
    }
}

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

fun globe(): PlotSpec = plot {
    title = "Continents"
    geoMap(Projection.orthographic(20.0, 25.0)) {
        sphere()
        graticule(15.0)
        regions(NaturalEarth.countries) { colorBy { it.properties["continent"] as String }; showInLegend = false }
    }
}

fun worldMap(): PlotSpec = plot {
    title = "Letters in the name of each country"
    colormap = Colormap.Batlow
    geoMap(Projection.robinson()) {
        sphere()
        graticule()
        regions(NaturalEarth.countries) { colorBy { country -> (country.properties["name"] as String).count { it.isLetter() } } }
    }
}
