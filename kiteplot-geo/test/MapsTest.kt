/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextRun
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
            Projection.equirectangular(10.3), Projection.mercator(), Projection.equalEarth(150.0), Projection.naturalEarth(), Projection.robinson(), Projection.albers(-96.0, 23.0, 29.5, 45.5),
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

    @Test
    fun hexagonsCountThePlacesNearTheirCenter() {
        val rnd = Random(5)
        val places = List(2000) { rnd.nextDouble(-180.0, 180.0) to rnd.nextDouble(-90.0, 90.0) }
        val lattice = HexLattice(0.2)
        for ((x, y) in places) {
            val (cx, cy) = lattice.center(lattice.cellOf(x / 60, y / 60))
            // No point of a hexagon is further from its center than a corner, and the next center is a width away.
            assertTrue(hypot(x / 60 - cx, y / 60 - cy) <= 0.2 / sqrt(3.0) + 1e-12)
        }
        val pipeline = PlotPipeline()
        pipeline.scene(plot { geoMap { hexbins(places, { it.first }, { it.second }, across = 20) } }, 400f, 250f)
        val texts = pipeline.last!!.marks.map { it.text }
        assertTrue(texts.size in 200..400, "${texts.size} hexagons")
        assertEquals(2000, texts.sumOf { it.substringAfterLast(' ').toInt() }, texts.take(3).toString())
    }

    private fun tiles(center: Double, view: SceneRect, size: Double = 1024.0) = tilesIn(0.0, 0.0, size, view, center, 256f, 19)

    @Test
    fun tilesCoverTheViewWithoutGaps() {
        val whole = tiles(0.0, SceneRect(0f, 0f, 1024f, 1024f))
        assertEquals(16, whole.size)
        assertEquals("2/0/0", whole.first().tile.toString())
        assertEquals("SceneRect(256.0, 0.0, 512.0, 256.0)", whole[1].place.toString())
        assertEquals(listOf(MapTile(2, 1, 1)), tiles(0.0, SceneRect(300f, 300f, 400f, 400f)).map { it.tile })
        // With the date line in the middle, the map starts in the middle of the world, and the columns go on after the last one.
        assertEquals(listOf(2, 3, 0, 1), tiles(180.0, SceneRect(0f, 0f, 1024f, 100f)).map { it.tile.column })
        // The map starts within a tile, which then shows at both ends.
        val split = tiles(45.0, SceneRect(0f, 0f, 1024f, 100f))
        assertEquals(listOf(0, 1, 2, 3, 0), split.map { it.tile.column })
        assertEquals(-128f, split[0].place.left)
        assertEquals(0, tiles(0.0, SceneRect(2000f, 0f, 2100f, 100f)).size)
        assertTrue(tilesIn(0.0, 0.0, 1e9, SceneRect(5e8f, 5e8f, 5e8f + 800, 5e8f + 600), 0.0, 256f, 19).size in 1..60)
    }

    @Test
    fun aMapDrawsTheTilesThatItsAppHas() {
        val asked = HashSet<MapTile>()
        val scene = PlotPipeline().scene(plot {
            geoMap(Projection.mercator()) {
                sphere()
                tiles("© someone", tileSize = 64f) { tile -> asked += tile; if (tile.column == 0) MapTilePicture(IntArray(4) { -1 }, 2, 2) else null }
            }
        }, 300f, 300f)
        assertEquals(16, asked.size, asked.toString())
        val pictures = scene.layers.first { it.id == "behind" }.items.filterIsInstance<RasterImage>()
        assertEquals(4, pictures.size)
        assertEquals(pictures[0].destination.bottom, pictures[1].destination.top)
        assertTrue(scene.layers.first { it.id == "above" }.items.any { it is TextRun && it.text == "© someone" })
        assertFailsWith<IllegalArgumentException> { plot { geoMap { tiles { null } } } }
    }
}
