/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectionTest {
    private val out = DoubleArray(2)
    private val albers = Projection.albers(-96.0, 23.0, 29.5, 45.5)
    private val lambert = Projection.lambertConformal(-96.0, 23.0, 33.0, 45.0)
    private val all = listOf(
        Projection.equirectangular(10.0, 30.0), Projection.mercator(-100.0), Projection.equalEarth(150.0), Projection.naturalEarth(), Projection.robinson(-60.0), albers, lambert,
        Projection.albers(134.0, -25.0, -18.0, -36.0), Projection.lambertConformal(134.0, -25.0, -18.0, -36.0),
        Projection.orthographic(-100.0, 40.0), Projection.stereographic(20.0, 50.0), Projection.azimuthalEquidistant(20.0, -50.0),
    )

    private fun Projection.at(lon: Double, lat: Double): Pair<Double, Double> {
        assertTrue(project(lon, lat, out), "$this shows $lon, $lat")
        return out[0] to out[1]
    }

    private fun check(p: Projection, lon: Double, lat: Double, x: Double, y: Double) {
        val (px, py) = p.at(lon, lat)
        assertEquals(x, px, 6e-8, "$p x")
        assertEquals(y, py, 6e-8, "$p y")
    }

    // The worked examples for the sphere in Snyder, Map Projections: A Working Manual (USGS paper 1395), appendix A.
    @Test
    fun theWorkedExamplesOfSnyderMatch() {
        check(Projection.mercator(-180.0), -75.0, 35.0, 1.8325957, 0.6528366)
        check(albers, -75.0, 35.0, 0.2952720, 0.2416774)
        check(lambert, -75.0, 35.0, 0.2966785, 0.2462112)
        check(Projection.orthographic(-100.0, 40.0), -110.0, 30.0, -0.1503837, -0.1651911)
    }

    @Test
    fun everyProjectionComesBackToTheSamePlace() {
        val rnd = Random(1)
        for (p in all) {
            var seen = 0
            repeat(1000) {
                val lon = rnd.nextDouble(-180.0, 180.0)
                val lat = rnd.nextDouble(-89.0, 89.0)
                if (p.project(lon, lat, out)) {
                    seen++
                    assertTrue(p.invert(out[0], out[1], out), "$p $lon $lat")
                    assertTrue(abs(Projection.wrap(out[0] - lon)) < 1e-6 && abs(out[1] - lat) < 1e-6, "$p: $lon, $lat gives ${out[0]}, ${out[1]}")
                }
            }
            assertTrue(seen > 400, "$p shows $seen places")
        }
    }

    // The map vectors of a tiny step to the east and to the north, for the same length on the globe.
    private fun steps(p: Projection, lon: Double, lat: Double): DoubleArray {
        val d = 1e-4
        val across = d / cos(lat * PI / 180)
        val (x0, y0) = p.at(lon - across, lat)
        val (x1, y1) = p.at(lon + across, lat)
        val (x2, y2) = p.at(lon, lat - d)
        val (x3, y3) = p.at(lon, lat + d)
        val scale = 2 * d * PI / 180
        return doubleArrayOf((x1 - x0) / scale, (y1 - y0) / scale, (x3 - x2) / scale, (y3 - y2) / scale)
    }

    private val places = listOf(-60.0 to 10.0, -120.0 to 55.0, -90.0 to 35.0, -75.0 to -5.0)

    @Test
    fun equalAreaProjectionsKeepAreas() {
        for (p in listOf(Projection.equalEarth(), albers)) for ((lon, lat) in places) {
            val s = steps(p, lon, lat)
            assertEquals(1.0, s[0] * s[3] - s[1] * s[2], 1e-6, "$p at $lon, $lat")
        }
    }

    @Test
    fun conformalProjectionsKeepAngles() {
        for (p in listOf(Projection.mercator(), lambert, Projection.stereographic(-80.0, 30.0))) for ((lon, lat) in places) {
            val s = steps(p, lon, lat)
            assertEquals(1.0, hypot(s[0], s[1]) / hypot(s[2], s[3]), 1e-6, "$p at $lon, $lat")
            assertEquals(0.0, (s[0] * s[2] + s[1] * s[3]) / hypot(s[0], s[1]) / hypot(s[2], s[3]), 1e-6, "$p at $lon, $lat")
        }
    }

    @Test
    fun theEquidistantProjectionKeepsTheDistanceFromItsCenter() {
        val p = Projection.azimuthalEquidistant(-30.0, 40.0)
        for ((lon, lat) in places) {
            val (x, y) = p.at(lon, lat)
            assertEquals(greatCircle(-30.0, 40.0, lon, lat), hypot(x, y), 1e-12)
        }
    }

    @Test
    fun placesOutsideTheMapGiveFalse() {
        assertFalse(Projection.orthographic().project(170.0, 0.0, out), "the far side")
        assertFalse(Projection.mercator().project(0.0, 89.0, out))
        assertFalse(lambert.project(0.0, -90.0, out))
        assertFalse(Projection.orthographic().invert(0.9, 0.9, out))
        assertFalse(Projection.equalEarth().invert(9.0, 0.0, out))
        for (p in all) for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY)) {
            assertFalse(p.project(bad, 0.0, out))
            assertFalse(p.project(0.0, bad, out))
            assertFalse(p.invert(bad, 0.0, out))
        }
        assertFailsWith<IllegalArgumentException> { Projection.albers(0.0, 0.0, 30.0, -30.0) }
        assertFailsWith<IllegalArgumentException> { Projection.orthographic(0.0, 91.0) }
    }

    @Test
    fun theWorldIsASquareInWebMercator() {
        val (x, y) = Projection.mercator().at(180.0, 85.0511287798)
        assertEquals(PI, x, 1e-9)
        assertEquals(PI, y, 1e-9)
    }
}
