/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import io.github.yuroyami.kiteplot.geo.fixtures.projPlaces
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compares the projections with PROJ, for a globe with a radius of 1. */
class ProjectionFixtureTest {
    // In the order of tools/fixtures/projections.py.
    private val projections = mapOf(
        "eqc" to Projection.equirectangular(10.0, 30.0), "merc" to Projection.mercator(-100.0), "eqearth" to Projection.equalEarth(150.0),
        "natearth" to Projection.naturalEarth(), "robin" to Projection.robinson(20.0), "aea" to Projection.albers(-96.0, 23.0, 29.5, 45.5),
        "lcc" to Projection.lambertConformal(134.0, -25.0, -18.0, -36.0), "ortho" to Projection.orthographic(-100.0, 40.0),
        "stere" to Projection.stereographic(20.0, 50.0), "aeqd" to Projection.azimuthalEquidistant(20.0, -50.0),
    )

    @Test
    fun aThousandPlacesLieWhereProjPutsThem() {
        val out = DoubleArray(2)
        var shown = 0
        for ((k, row) in projPlaces.lines().withIndex()) {
            val words = row.split(' ')
            val p = projections.getValue(words[0])
            var s = k + 1L
            fun next(): Double { s = (s * 1103515245 + 12345) % (1L shl 31); return s.toDouble() / (1L shl 31) }
            assertEquals(101, words.size)
            for (word in words.drop(1)) {
                val lon = next() * 360 - 180
                val lat = next() * 180 - 90
                // KitePlot ends some maps earlier: Mercator at 85 degrees, and a globe before its far side.
                if (!p.project(lon, lat, out)) continue
                assertTrue(word != "-", "$p shows $lon, $lat, and PROJ does not")
                val (x, y) = word.split(',').map { it.toDouble() }
                assertTrue(hypot(out[0] - x, out[1] - y) <= 1e-9 * maxOf(1.0, hypot(x, y)), "$p at $lon, $lat: ${out.toList()} is not $x, $y")
                assertTrue(p.invert(x, y, out) && abs(Projection.wrap(out[0] - lon)) < 1e-6 && abs(out[1] - lat) < 1e-6, "$p back from $lon, $lat: ${out.toList()}")
                shown++
            }
        }
        assertTrue(shown > 800, "$shown places")
    }
}
