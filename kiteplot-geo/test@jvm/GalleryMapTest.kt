/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.test.GoldenImages
import io.github.yuroyami.kiteplot.test.fromEnvironment
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test

class GalleryMapTest {
    private val goldens = GoldenImages.fromEnvironment("goldens")

    // Invented islands with wavy coasts. Some cross the antimeridian, and the last one holds the south pole.
    private fun island(id: Int, lon: Double, lat: Double, width: Double, height: Double): GeoFeature {
        val ring = DoubleArray(160)
        for (k in 0 until 80) {
            val a = k * PI / 40
            val wave = 1 + 0.12 * sin(5 * a + id) + 0.06 * sin(11 * a + 2 * id)
            ring[2 * k] = Projection.wrap(lon + width * wave * cos(a))
            ring[2 * k + 1] = lat + height * wave * sin(a)
        }
        return GeoFeature(GeoGeometry(polygons = listOf(listOf(ring))), mapOf("name" to "Island $id", "value" to id * 1.0))
    }

    private val world = listOf(
        island(1, -100.0, 45.0, 32.0, 20.0), island(2, -60.0, -15.0, 18.0, 28.0), island(3, 20.0, 5.0, 22.0, 30.0), island(4, 60.0, 52.0, 50.0, 16.0),
        island(5, 135.0, -25.0, 18.0, 12.0), island(6, 178.0, 55.0, 16.0, 9.0),
        GeoFeature(GeoGeometry(polygons = listOf(listOf(DoubleArray(144) { if (it % 2 == 0) -180.0 + it * 2.5 else -72.0 + 4 * sin(it * 5 * PI / 72) }))), mapOf("value" to 7.0)),
    )
    private val places = listOf(-95.0 to 40.0, 15.0 to 10.0, 75.0 to 50.0, 135.0 to -25.0)

    private fun save(name: String, projection: Projection, dark: Boolean = false, extra: GeoMapScope.() -> Unit = {}) {
        val spec = plot {
            geoMap(projection) {
                sphere()
                graticule()
                regions(world) { colorBy { it.properties["value"] as Double } }
                extra()
            }
        }
        goldens.assertMatches(name, spec.toScene(480f, 280f, dark = dark))
    }

    @Test
    fun writeTheGallery() {
        save("map-equal-earth", Projection.equalEarth())
        save("map-mercator-pacific", Projection.mercator(170.0))
        save("map-globe", Projection.orthographic(30.0, 25.0), dark = true)
        save("map-polar", Projection.azimuthalEquidistant(0.0, -90.0))
        save("map-routes", Projection.naturalEarth()) {
            routes(places.drop(1), { greatCirclePath(places[0].first, places[0].second, it.first, it.second) }) { color(PlotColor(0xFFC62828.toInt())) }
            symbols(places, { it.first }, { it.second }) { color(PlotColor(0xFFC62828.toInt())) }
        }
        // Island 6 as a file for flat maps has it: cut at 180 degrees. No line shows there.
        val halves = MapCutter(Projection.equirectangular()).polygons(world[5].geometry.polygons).map { part -> part.map { r -> DoubleArray(r.size) { r[it] * 180 / PI } } }
        val cut = listOf(GeoFeature(GeoGeometry(polygons = halves), mapOf("name" to "Cut")))
        goldens.assertMatches("map-cut-region", plot { geoMap(Projection.orthographic(180.0, 40.0)) { sphere(); graticule(); regions(cut) } }.toScene(280f, 280f))
        val random = Random(4)
        val quakes = List(4000) { k -> random.nextDouble(-25.0, 25.0) + listOf(-100, 20, 135)[k % 3] to random.nextDouble(-20.0, 20.0) + random.nextDouble(-20.0, 20.0) }
        goldens.assertMatches("map-hexbins", plot { geoMap(Projection.robinson()) { sphere(); graticule(); hexbins(quakes, { it.first }, { it.second }) } }.toScene(480f, 280f))
        goldens.assertMatches("map-tiles", plot {
            geoMap(Projection.mercator(100.0)) {
                sphere()
                tiles("© nobody", tileSize = 128f) { t -> MapTilePicture(IntArray(64) { if ((it / 8 + it % 8) % 2 == 0) 0xFFCFE3F0.toInt() + t.row * 0x050500 else 0xFFBBD0A8.toInt() + t.column * 5 }, 8, 8) }
                regions(world.take(2))
            }
        }.toScene(300f, 280f))
    }
}
