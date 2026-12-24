/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo.data

import io.github.yuroyami.kiteplot.geo.GeoFeature
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NaturalEarthTest {
    /** True when the place is inside an odd number of rings. */
    private fun GeoFeature.contains(longitude: Double, latitude: Double): Boolean {
        var inside = false
        for (r in geometry.polygons.flatten()) for (i in 0 until r.size - 2 step 2) {
            val (x0, y0) = r[i] to r[i + 1]
            val (x1, y1) = r[i + 2] to r[i + 3]
            if ((y0 > latitude) != (y1 > latitude) && longitude < x0 + (latitude - y0) * (x1 - x0) / (y1 - y0)) inside = !inside
        }
        return inside
    }

    @Test
    fun everyCityIsInItsCountryOnly() {
        val cities = mapOf(
            "PRT" to (-8.0 to 39.5), "FRA" to (2.35 to 48.85), "BRA" to (-47.9 to -15.8), "AUS" to (134.0 to -25.0), "JPN" to (138.5 to 36.2),
            "ZAF" to (28.0 to -26.2), "LSO" to (28.2 to -29.5), "USA" to (-98.0 to 39.0), "CAN" to (-106.0 to 52.0), "KEN" to (36.8 to -1.3), "RUS" to (37.6 to 55.7),
        )
        for ((code, place) in cities) {
            val found = NaturalEarth.countries.filter { it.contains(place.first, place.second) }.map { it.id }
            assertEquals(listOf<String?>(code), found)
        }
        assertTrue(NaturalEarth.countries.none { it.contains(-30.0, 30.0) }, "the Atlantic")
    }

    @Test
    fun theAreasAreRight() {
        // In millions of square kilometers, on a sphere.
        fun area(code: String) = NaturalEarth.country(code)!!.geometry.polygons.sumOf { rings ->
            rings.withIndex().sumOf { (n, r) ->
                // The strips between each border and the southernmost latitude of the ring, which are exact on a sphere.
                val south = sin((1 until r.size step 2).minOf { r[it] } * PI / 180)
                val sum = (0 until r.size - 2 step 2).sumOf { (r[it + 2] - r[it]) * PI / 180 * (sin((r[it + 1] + r[it + 3]) / 2 * PI / 180) - south) }
                abs(sum) * (if (n == 0) 1 else -1)
            }
        } * 6371.0 * 6371.0 / 1e6
        assertEquals(8.5, area("BRA"), 0.2)
        // With French Guiana.
        assertEquals(0.64, area("FRA"), 0.03)
        // Without the land of Lesotho.
        assertEquals(1.22, area("ZAF"), 0.05)
    }

    @Test
    fun everyCountryIsWhole() {
        val all = NaturalEarth.countries
        assertEquals(177, all.size)
        assertEquals(177, all.map { it.id }.toSet().size)
        assertEquals(all.map { it.properties["name"] as String }, all.map { it.properties["name"] as String }.sorted())
        assertEquals(setOf("Africa", "Antarctica", "Asia", "Europe", "North America", "Oceania", "Seven seas (open ocean)", "South America"), all.map { it.properties["continent"] }.toSet())
        for (c in all) for (r in c.geometry.polygons.flatten()) {
            assertTrue(r.size >= 8 && r[0] == r[r.size - 2] && r[1] == r[r.size - 1], "$c")
            for (i in r.indices step 2) assertTrue(r[i] in -180.0..180.0 && r[i + 1] in -90.0..90.0, "$c ${r[i]} ${r[i + 1]}")
        }
        assertEquals("PT", NaturalEarth.country("prt")?.properties?.get("iso2"))
        assertNull(assertNotNull(NaturalEarth.country("KOS")).properties["iso3"])
        assertNull(NaturalEarth.country("XXX"))
    }
}
