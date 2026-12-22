/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeoJsonTest {
    private val good = """{"type":"FeatureCollection","features":[
        {"type":"Feature","id":7,"properties":{"name":"A \"b\" \u00e9","pop":1.5e3,"on":true,"none":null,"deep":{"x":1}},
         "geometry":{"type":"Polygon","coordinates":[[[0,0],[10,0],[10,10],[0,0]],[[1,1],[2,1],[2,2],[1,1]]]}},
        {"type":"Feature","properties":null,"geometry":{"type":"GeometryCollection","geometries":[
            {"type":"Point","coordinates":[1.5,-2,99]},{"type":"MultiPoint","coordinates":[[3,4],[5,6]]},
            {"type":"LineString","coordinates":[[0,0],[1,1]]},{"type":"MultiPolygon","coordinates":[[[[0,0],[1,0],[1,1]]],[[[5,5],[6,5],[6,6]]]]}]}},
        {"type":"Feature","properties":{},"geometry":null}]}"""

    @Test
    fun aCollectionGivesItsShapesAndProperties() {
        val r = GeoJson.parse(good)
        assertEquals(emptyList(), r.problems)
        val (a, b, c) = r.features
        assertEquals("7", a.id)
        assertEquals(mapOf("name" to "A \"b\" \u00e9", "pop" to 1500.0, "on" to true, "none" to null), a.properties)
        assertEquals(2, a.geometry.polygons.single().size, "the outline and one hole")
        assertContentEquals(doubleArrayOf(0.0, 0.0, 10.0, 0.0, 10.0, 10.0, 0.0, 0.0), a.geometry.polygons[0][0])
        assertContentEquals(doubleArrayOf(1.5, -2.0, 3.0, 4.0, 5.0, 6.0), b.geometry.points, "a height is left out")
        assertEquals(1, b.geometry.lines.size)
        assertEquals(2, b.geometry.polygons.size)
        assertTrue(c.geometry.isEmpty)
        assertContentEquals(doubleArrayOf(1.0, 2.0), GeoJson.parse("""{"type":"Point","coordinates":[1,2]}""").features.single().geometry.points)
    }

    @Test
    fun aBadFeatureLeavesTheGoodOnes() {
        fun feature(geometry: String) = """{"type":"Feature","properties":{},"geometry":$geometry}"""
        val bad = listOf(
            """{"type":"Point","coordinates":[1]}""", """{"type":"Point","coordinates":["a","b"]}""", """{"type":"Point","coordinates":[0,91]}""",
            """{"type":"Blob","coordinates":[]}""", """{"type":"Polygon","coordinates":[]}""", """{"type":"LineString","coordinates":[[0,0]]}""", "5",
        )
        val all = (bad + """{"type":"Point","coordinates":[1,2]}""").joinToString(",") { feature(it) }
        val r = GeoJson.parse("""{"type":"FeatureCollection","features":[$all]}""")
        assertEquals(1, r.features.size)
        assertEquals(bad.size, r.problems.size)
        assertTrue(r.problems[0].startsWith("feature 0: "), r.problems[0])
    }

    @Test
    fun badTextGivesAProblemAndNeverThrows() {
        val texts = listOf("", "{", "[1,]", "{\"a\" 1}", "nul", "01", "1.", "1e999", "\"\\x\"", "\"\\u12", "\"a", "{}{}", "null", "[]", "{\"type\":\"FeatureCollection\"}", "[".repeat(100_000))
        for (t in texts) {
            val r = GeoJson.parse(t)
            assertEquals(0, r.features.size, t.take(20))
            assertTrue(r.problems.isNotEmpty(), t.take(20))
        }
        val rnd = Random(5)
        repeat(3000) {
            val s = StringBuilder(good)
            repeat(rnd.nextInt(1, 4)) {
                if (s.isEmpty()) return@repeat
                val i = rnd.nextInt(s.length)
                when (rnd.nextInt(3)) {
                    0 -> s.deleteAt(i)
                    1 -> s.insert(i, "{}[],:\"\\-e0".random(rnd))
                    else -> s.setLength(maxOf(1, i))
                }
            }
            GeoJson.parse(s.toString())
        }
    }

    @Test
    fun aHugeFileStopsAtTheLimit() {
        val points = List(50) { "[$it,0]" }.joinToString(",")
        val f = """{"type":"Feature","properties":{},"geometry":{"type":"MultiPoint","coordinates":[$points]}}"""
        val r = GeoJson.parse("""{"type":"FeatureCollection","features":[$f,$f,$f]}""", maxPositions = 120)
        assertEquals(2, r.features.size)
        assertEquals(1, r.problems.size)
    }
}
