/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.scene.PathItem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapsTest {
    private class City(val name: String, val lon: Double, val lat: Double)

    private val cities = listOf(City("Paris", 2.35, 48.86), City("Lima", -77.04, -12.05), City("Tokyo", 139.69, 35.68))
    private val box = GeoFeature(
        GeoGeometry(polygons = listOf(listOf(doubleArrayOf(150.0, -30.0, -160.0, -30.0, -160.0, 30.0, 150.0, 30.0)))), mapOf("name" to "Box", "v" to 3.0),
    )

    @Test
    fun aMapFindsRegionsAndSymbolsByTheirPlace() {
        val pipeline = PlotPipeline()
        pipeline.scene(plot {
            geoMap(Projection.equirectangular()) {
                sphere()
                graticule()
                regions(listOf(box)) { name = "regions"; colorBy { it.properties["v"] as Double } }
                symbols(cities, longitude = { it.lon }, latitude = { it.lat }) { name = "cities"; describe { it.name } }
            }
        }, 720f, 400f)
        val frame = pipeline.last!!
        val panel = frame.markBounds.first()
        assertEquals(listOf("Paris", "Lima", "Tokyo"), frame.marks.filter { it.series == "cities" }.map { it.text })
        val tokyo = frame.marks.single { it.text == "Tokyo" }
        val lima = frame.marks.single { it.text == "Lima" }
        // The whole globe is 360 degrees wide and has the same scale in both directions.
        val perDegree = (tokyo.x - lima.x) / (139.69 + 77.04)
        assertEquals(perDegree, (lima.y - tokyo.y) / (35.68 + 12.05), 1e-3)
        val x160 = (tokyo.x + (160 - 139.69) * perDegree).toFloat()
        val y0 = (tokyo.y + 35.68 * perDegree).toFloat()
        assertTrue("Box" in assertNotNull(frame.nearest(x160, y0)).text)
        assertNotNull(frame.nearest((x160 - 330 * perDegree).toFloat(), y0), "the other side of the edge")
        assertNull(frame.nearest((x160 - 160 * perDegree).toFloat(), y0), "the open sea")
        assertTrue(panel.width > 300 * perDegree, "a region on both sides of the edge is as wide as the map")
    }

    @Test
    fun aSymbolBehindTheGlobeIsNotDrawn() {
        val pipeline = PlotPipeline()
        pipeline.scene(plot { geoMap(Projection.orthographic(0.0, 40.0)) { sphere(); symbols(cities, { it.lon }, { it.lat }) } }, 300f, 300f)
        val texts = pipeline.last!!.marks.map { it.text }
        assertTrue("48.86°N, 2.35°E" in texts, texts.toString())
        assertTrue(texts.none { "139" in it }, texts.toString())
    }

    @Test
    fun aRouteTakesTheShortestWay() {
        val path = greatCirclePath(-73.78, 40.64, 139.78, 35.55)
        var length = 0.0
        for (i in 2 until path.size step 2) length += greatCircle(path[i - 2], path[i - 1], path[i], path[i + 1])
        assertEquals(greatCircle(-73.78, 40.64, 139.78, 35.55), length, 1e-9)
        assertTrue((1 until path.size step 2).maxOf { path[it] } > 65, "New York to Tokyo passes Alaska")
        val half = greatCirclePath(0.0, 0.0, 180.0, 0.0)
        assertTrue(half.all { it.isFinite() })
        assertEquals(4, greatCirclePath(5.0, 5.0, 5.0, 5.0).size)
        val scene = PlotPipeline().scene(plot { geoMap { sphere(); routes(listOf(path), { it }) } }, 400f, 250f)
        val drawn = scene.layers.first { it.id == "marks" }.items.filterIsInstance<PathItem>().single()
        assertTrue(drawn.fill == null && drawn.stroke != null)
    }

    @Test
    fun everyProjectionDrawsAWholeMap() {
        val all = listOf(
            Projection.equirectangular(10.3), Projection.mercator(), Projection.equalEarth(150.0), Projection.naturalEarth(), Projection.albers(-96.0, 23.0, 29.5, 45.5),
            Projection.lambertConformal(134.0, -25.0, -18.0, -36.0), Projection.orthographic(20.0, 30.0), Projection.stereographic(), Projection.azimuthalEquidistant(),
        )
        for (p in all) {
            val scene = PlotPipeline().scene(plot { geoMap(p) { sphere(); graticule(); regions(listOf(box)) } }, 400f, 300f)
            assertTrue(scene.layers.first { it.id == "behind" }.items.size > 10, "$p")
        }
        assertTrue(abs(MapCutter(Projection.mercator()).outline().max() - PI) < 1e-9)
    }

    @Test
    fun aPlaceReadsAsCoordinates() {
        assertEquals("48.86°N, 2.35°E", placeText(2.35, 48.86))
        assertEquals("12.05°S, 77°W", placeText(-77.0, -12.05))
        assertEquals("0°, 0°", placeText(0.001, -0.001))
    }
}
