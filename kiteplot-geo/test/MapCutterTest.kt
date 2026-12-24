/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapCutterTest {
    private val projections = listOf(
        Projection.equirectangular(), Projection.equirectangular(150.0), Projection.mercator(-100.0), Projection.equalEarth(), Projection.equalEarth(170.0),
        Projection.naturalEarth(-60.0), Projection.albers(-96.0, 23.0, 29.5, 45.5), Projection.lambertConformal(134.0, -25.0, -18.0, -36.0),
        Projection.orthographic(), Projection.orthographic(180.0, 10.0), Projection.orthographic(20.0, 90.0), Projection.orthographic(-100.0, -40.0),
        Projection.stereographic(20.0, 50.0), Projection.azimuthalEquidistant(20.0, -50.0), Projection.azimuthalEquidistant(),
    )

    /** A region and the rule that says which places it holds. */
    private class Region(val name: String, val rings: List<DoubleArray>, val holds: (lon: Double, lat: Double) -> Boolean)

    private fun box(west: Double, south: Double, east: Double, north: Double) = doubleArrayOf(west, south, east, south, east, north, west, north, west, south)

    private val parallel70 = DoubleArray(72) { if (it % 2 == 0) -180.0 + it * 5 else 70.0 }

    private val regions = listOf(
        Region("a box", listOf(box(-20.0, -30.0, 40.0, 50.0))) { lon, lat -> lon in -20.0..40.0 && lat in -30.0..50.0 },
        Region("a box over the antimeridian", listOf(box(150.0, -30.0, -160.0, 60.0))) { lon, lat -> (lon > 150 || lon < -160) && lat in -30.0..60.0 },
        Region("a box with a hole over the antimeridian", listOf(box(140.0, -40.0, -140.0, 40.0), box(170.0, -10.0, -170.0, 10.0))) { lon, lat ->
            (lon > 140 || lon < -140) && abs(lat) < 40 && !((lon > 170 || lon < -170) && abs(lat) < 10)
        },
        Region("a very wide box", listOf(doubleArrayOf(-150.0, -60.0, 0.0, -60.0, 150.0, -60.0, 150.0, 60.0, 0.0, 60.0, -150.0, 60.0))) { lon, lat ->
            abs(lon) < 150 && abs(lat) < 60
        },
        Region("a cap around the north pole", listOf(parallel70)) { _, lat -> lat > 70 },
        Region("a cap that ends in the edge of a flat map", listOf(doubleArrayOf(-180.0, -90.0, 180.0, -90.0, 180.0, -65.0, 60.0, -65.0, -60.0, -65.0, -180.0, -65.0))) { _, lat ->
            lat < -65
        },
        Region("a band around the globe", listOf(box(-180.0, -20.0, 180.0, 20.0))) { _, lat -> abs(lat) < 20 },
    )

    // Whether the nonzero rule fills a point, once the holes run against their outlines, as the shape mark draws them.
    private fun fills(part: List<DoubleArray>, x: Double, y: Double): Boolean {
        fun inside(r: DoubleArray): Boolean {
            var inside = false
            var a = r.size - 2
            for (b in r.indices step 2) {
                if ((r[a + 1] > y) != (r[b + 1] > y) && x < (r[b] - r[a]) * (y - r[a + 1]) / (r[b + 1] - r[a + 1]) + r[a]) inside = !inside
                a = b
            }
            return inside
        }
        return inside(part[0]) && part.drop(1).none { inside(it) }
    }

    @Test
    fun theMapFillsExactlyThePlacesOfTheRegion() {
        val out = DoubleArray(2)
        for (p in projections) for (region in regions) {
            val parts = MapCutter(p).polygons(listOf(region.rings))
            val rnd = Random(3)
            var wrong = 0
            var seen = 0
            var example = ""
            repeat(3000) {
                val lon = rnd.nextDouble(-180.0, 180.0)
                val lat = asin(rnd.nextDouble(-1.0, 1.0)) * 180 / PI
                if (lat !in p.latitudes || !p.project(lon, lat, out)) return@repeat
                // The rim is drawn with short straight lines, so a place right at the horizon proves nothing.
                val horizon = p.horizon
                if (horizon != null && greatCircle(p.centerLongitude, p.centerLatitude, lon, lat) > horizon - 0.03) return@repeat
                seen++
                val count = parts.count { fills(it, out[0], out[1]) }
                if ((count > 0) != region.holds(lon, lat) || count > 1) { wrong++; example = "$lon, $lat is in $count parts" }
            }
            assertTrue(seen > 1000, "$p shows $seen places")
            // Edges bend in steps of 2 degrees, so a place right at a border can fall on the other side.
            assertTrue(wrong <= seen / 200, "$p, ${region.name}: $wrong of $seen places are wrong, such as $example")
        }
    }

    @Test
    fun aRegionBehindTheGlobeGivesNothing() {
        val back = MapCutter(Projection.orthographic(0.0, 0.0)).polygons(listOf(listOf(box(170.0, -5.0, -170.0, 5.0))))
        assertEquals(0, back.size)
        assertEquals(0, MapCutter(Projection.orthographic(0.0, -90.0)).polygons(listOf(listOf(parallel70))).size)
        assertEquals(0, MapCutter(Projection.equalEarth()).polygons(listOf(listOf(DoubleArray(0)))).size)
    }

    @Test
    fun aRegionAroundAPoleHasNoBorderInsideTheMap() {
        // The second ring is closed along the edge of a flat map, as in most files with Antarctica.
        val edged = doubleArrayOf(-180.0, -90.0, 180.0, -90.0, 180.0, -65.0, 60.0, -65.0, -60.0, -65.0, -180.0, -65.0)
        val south = DoubleArray(72) { if (it % 2 == 0) -170.0 + it * 5 else -65.0 }
        for (ring in listOf(edged, south)) {
            for (p in listOf(Projection.equalEarth(50.0), Projection.mercator(170.0))) assertEquals(1, MapCutter(p).polygons(listOf(listOf(ring))).size, "$p")
            val globe = MapCutter(Projection.orthographic(30.0, -90.0)).polygons(listOf(listOf(ring))).single().single()
            for (i in globe.indices step 2) assertTrue(hypot(globe[i], globe[i + 1]) > 0.42, "a point of the border lies inside the region")
        }
    }

    @Test
    fun aRegionKeepsItsAreaOnAnEqualAreaMap() {
        fun area(parts: List<List<DoubleArray>>) = parts.sumOf { part ->
            val r = part[0]
            abs((r.indices step 2).sumOf { val j = (it + 2) % r.size; r[it] * r[j + 1] - r[j] * r[it + 1] } / 2)
        }
        for (center in listOf(0.0, 90.0, 179.0)) {
            val cap = area(MapCutter(Projection.equalEarth(center)).polygons(listOf(listOf(parallel70))))
            assertEquals(2 * PI * (1 - sin(70 * PI / 180)), cap, 1e-3)
        }
    }

    @Test
    fun aRouteOverTheAntimeridianGivesTwoLinesThatEndAtTheEdges() {
        val pieces = MapCutter(Projection.equirectangular()).line(doubleArrayOf(170.0, 0.0, -170.0, 20.0))
        assertEquals(2, pieces.size)
        val (a, b) = pieces
        assertEquals(PI, a[a.size - 2], 1e-9)
        assertEquals(-PI, b[0], 1e-9)
        assertEquals(10 * PI / 180, a.last(), 1e-9)
        assertEquals(a.last(), b[1], 1e-9)
        for (p in projections) for (piece in pieces(p)) for (i in 2 until piece.size step 2) {
            assertTrue(hypot(piece[i] - piece[i - 2], piece[i + 1] - piece[i - 1]) < 0.7, "$p has a jump")
        }
    }

    private fun pieces(p: Projection) = MapCutter(p).line(doubleArrayOf(100.0, 10.0, -170.0, 40.0, -60.0, -20.0, 30.0, 50.0, 140.0, -30.0))

    @Test
    fun aRouteBehindTheGlobeStopsAtTheRim() {
        val pieces = MapCutter(Projection.orthographic()).line(doubleArrayOf(0.0, 0.0, 120.0, 0.0))
        assertEquals(1, pieces.size)
        assertEquals(1.0, pieces[0][pieces[0].size - 2], 1e-9)
    }

    // A region that its file cuts at 180 degrees, as most files do.
    private class Halves(val name: String, val whole: List<DoubleArray>, val cut: List<List<DoubleArray>>)

    private val halves = listOf(
        Halves("a box", listOf(box(150.0, -30.0, -160.0, 60.0)), listOf(listOf(box(150.0, -30.0, 180.0, 60.0)), listOf(box(-180.0, -30.0, -160.0, 60.0)))),
        // One half has a stop more on the cut, and runs the other way around.
        Halves(
            "a box with a stop", listOf(box(150.0, -30.0, -160.0, 60.0)),
            listOf(listOf(doubleArrayOf(150.0, -30.0, 150.0, 60.0, 180.0, 60.0, 180.0, 10.0, 180.0, -30.0)), listOf(box(-180.0, -30.0, -160.0, 60.0))),
        ),
        // The two halves are open to each other above and below a hole.
        Halves(
            "a frame", listOf(box(140.0, -40.0, -140.0, 40.0), box(170.0, -10.0, -170.0, 10.0)),
            listOf(
                listOf(doubleArrayOf(140.0, -40.0, 180.0, -40.0, 180.0, -10.0, 170.0, -10.0, 170.0, 10.0, 180.0, 10.0, 180.0, 40.0, 140.0, 40.0)),
                listOf(doubleArrayOf(-140.0, -40.0, -140.0, 40.0, -180.0, 40.0, -180.0, 10.0, -170.0, 10.0, -170.0, -10.0, -180.0, -10.0, -180.0, -40.0)),
            ),
        ),
        Halves(
            "a box with a hole in one half", listOf(box(140.0, -40.0, -140.0, 40.0), box(150.0, -10.0, 170.0, 10.0)),
            listOf(listOf(box(140.0, -40.0, 180.0, 40.0), box(150.0, -10.0, 170.0, 10.0)), listOf(box(-180.0, -40.0, -140.0, 40.0))),
        ),
    )

    private fun area(part: List<DoubleArray>): Double {
        fun of(r: DoubleArray) = abs((r.indices step 2).sumOf { val j = (it + 2) % r.size; r[it] * r[j + 1] - r[j] * r[it + 1] } / 2)
        return of(part[0]) - part.drop(1).sumOf { of(it) }
    }

    @Test
    fun aRegionThatItsFileCutsAt180DegreesIsWholeAgain() {
        for (p in listOf(Projection.orthographic(180.0, 10.0), Projection.azimuthalEquidistant(170.0, 20.0), Projection.equalEarth(180.0), Projection.albers(180.0, 0.0, 10.0, 40.0))) {
            for (h in halves) {
                val whole = MapCutter(p).polygons(listOf(h.whole))
                val joined = MapCutter(p).polygons(h.cut)
                assertEquals(whole.map { it.size }, joined.map { it.size }, "$p, ${h.name}: rings")
                assertEquals(area(whole[0]), area(joined[0]), 1e-3, "$p, ${h.name}: area")
            }
        }
        // On a map that ends at 180 degrees both halves stay.
        assertEquals(2, MapCutter(Projection.equalEarth()).polygons(halves[0].cut).size)
    }

    @Test
    fun halvesThatDoNotFitKeepTheirArea() {
        val parts = listOf(listOf(box(150.0, -30.0, 180.0, 40.0)), listOf(box(-180.0, -10.0, -160.0, 60.0)), listOf(box(0.0, 0.0, 10.0, 10.0)))
        val p = Projection.equalEarth(170.0)
        val joined = MapCutter(p).polygons(parts)
        assertEquals(2, joined.size, "the joined region and the box far from the cut")
        assertEquals(parts.sumOf { area(MapCutter(p).polygons(listOf(it)).single()) }, joined.sumOf { area(it) }, 1e-3)
    }
}
