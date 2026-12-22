/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

/**
 * The shape of one feature. Every array holds longitude, latitude pairs in degrees. A polygon is a list of rings: the
 * outline first, then its holes.
 */
public class GeoGeometry(
    public val points: DoubleArray = DoubleArray(0),
    public val lines: List<DoubleArray> = emptyList(),
    public val polygons: List<List<DoubleArray>> = emptyList(),
) {
    init {
        require(points.size % 2 == 0 && lines.all { it.size % 2 == 0 } && polygons.all { p -> p.all { it.size % 2 == 0 } }) {
            "every array must hold longitude, latitude pairs"
        }
    }

    public val isEmpty: Boolean get() = points.isEmpty() && lines.isEmpty() && polygons.isEmpty()
}

/** One region, route or place. [properties] holds String, Double, Boolean and null values. Nested values are left out. */
public class GeoFeature(public val geometry: GeoGeometry, public val properties: Map<String, Any?> = emptyMap(), public val id: String? = null) {
    override fun toString(): String = "GeoFeature(${id ?: properties["name"] ?: "no id"})"
}

/** What [GeoJson.parse] read. [problems] names what it could not read, in plain words. It is empty for a good file. */
public class GeoJsonResult(public val features: List<GeoFeature>, public val problems: List<String>)

/**
 * Reads GeoJSON (RFC 7946). The text can come from anywhere: a bad file never throws and never runs without end. It gives
 * the features that are fine and a list of problems.
 */
public object GeoJson {
    /**
     * Reads [text]: a feature collection, a feature or a bare geometry.
     *
     * @param maxPositions the most positions to read. A file with more gives a problem and no features after the limit.
     */
    public fun parse(text: String, maxPositions: Int = 5_000_000): GeoJsonResult {
        val problems = ArrayList<String>()
        val root = try {
            JsonReader(text).document()
        } catch (e: JsonProblem) {
            return GeoJsonResult(emptyList(), listOf(e.message!!))
        }
        val features = ArrayList<GeoFeature>()
        val reader = Shapes(maxPositions)
        fun add(value: Any?, where: String) {
            if (problems.size >= MAX_PROBLEMS) return
            try {
                features += reader.feature(value)
            } catch (e: JsonProblem) {
                problems += "$where: ${e.message}"
                if (problems.size == MAX_PROBLEMS) problems += "more problems are not listed"
            }
        }
        if (root is Map<*, *> && root["type"] == "FeatureCollection") {
            val list = root["features"]
            if (list is List<*>) for ((i, f) in list.withIndex()) { if (reader.isFull) break; add(f, "feature $i") }
            else problems += "the feature collection has no list of features"
        } else {
            add(root, "the document")
        }
        return GeoJsonResult(features, problems)
    }

    private const val MAX_PROBLEMS = 100
}

/** Stops the reading of one feature or of the whole text. */
private class JsonProblem(message: String) : Exception(message)

/** Turns parsed JSON into features and counts their positions. */
private class Shapes(private val maxPositions: Int) {
    private var positions = 0
    var isFull = false
        private set

    fun feature(value: Any?): GeoFeature {
        val o = value as? Map<*, *> ?: throw JsonProblem("not an object")
        if (o["type"] != "Feature") return GeoFeature(geometry(o))
        val properties = LinkedHashMap<String, Any?>()
        (o["properties"] as? Map<*, *>)?.forEach { (k, v) -> if (v !is Map<*, *> && v !is List<*>) properties[k as String] = v }
        val id = when (val raw = o["id"]) {
            is Double -> if (raw % 1.0 == 0.0 && raw in -9e15..9e15) raw.toLong().toString() else raw.toString()
            is String -> raw
            else -> null
        }
        // RFC 7946 allows a feature with no place.
        return GeoFeature(if (o["geometry"] == null) GeoGeometry() else geometry(o["geometry"]), properties, id)
    }

    private fun geometry(value: Any?): GeoGeometry {
        val points = ArrayList<DoubleArray>()
        val lines = ArrayList<DoubleArray>()
        val polygons = ArrayList<List<DoubleArray>>()
        fun read(v: Any?) {
            val o = v as? Map<*, *> ?: throw JsonProblem("the geometry is not an object")
            val c = o["coordinates"]
            when (val type = o["type"]) {
                "Point" -> points += positions(listOf(c))
                "MultiPoint" -> points += positions(c)
                "LineString" -> lines += line(c)
                "MultiLineString" -> list(c).forEach { lines += line(it) }
                "Polygon" -> polygons += rings(c)
                "MultiPolygon" -> list(c).forEach { polygons += rings(it) }
                "GeometryCollection" -> list(o["geometries"]).forEach { read(it) }
                else -> throw JsonProblem(if (type is String) "unknown geometry type \"${type.take(40)}\"" else "the geometry has no type")
            }
        }
        read(value)
        val all = DoubleArray(points.sumOf { it.size })
        var at = 0
        for (p in points) { p.copyInto(all, at); at += p.size }
        return GeoGeometry(all, lines, polygons)
    }

    private fun list(value: Any?): List<*> = value as? List<*> ?: throw JsonProblem("the coordinates are not a list")

    private fun line(value: Any?): DoubleArray = positions(value).also { if (it.size < 4) throw JsonProblem("a line needs two positions") }

    private fun rings(value: Any?): List<DoubleArray> = list(value).map { ring ->
        positions(ring).also { if (it.size < 6) throw JsonProblem("a ring needs three positions") }
    }.also { if (it.isEmpty()) throw JsonProblem("a polygon needs a ring") }

    private fun positions(value: Any?): DoubleArray {
        val list = list(value)
        positions += list.size
        if (positions > maxPositions) {
            isFull = true
            throw JsonProblem("the file has more than $maxPositions positions")
        }
        val out = DoubleArray(list.size * 2)
        for ((i, p) in list.withIndex()) {
            val lon = (p as? List<*>)?.getOrNull(0) as? Double
            val lat = p?.let { (it as? List<*>)?.getOrNull(1) } as? Double
            if (lon == null || lat == null) throw JsonProblem("a position needs a longitude and a latitude")
            if (lat !in -90.0..90.0 || lon !in -540.0..540.0) throw JsonProblem("the position $lon, $lat is not on the globe")
            out[i * 2] = lon
            out[i * 2 + 1] = lat
        }
        return out
    }
}

/** A small JSON reader (RFC 8259). Objects become maps, lists stay lists, and every number is a Double. */
private class JsonReader(private val text: String) {
    private var at = 0

    fun document(): Any? {
        if (text.startsWith('\uFEFF')) at = 1
        val value = value(0)
        space()
        if (at < text.length) fail("text after the end of the document")
        return value
    }

    private fun fail(what: String): Nothing = throw JsonProblem("$what at character $at")

    private fun space() {
        while (at < text.length && (text[at] == ' ' || text[at] == '\n' || text[at] == '\r' || text[at] == '\t')) at++
    }

    private fun take(c: Char): Boolean {
        space()
        if (at >= text.length || text[at] != c) return false
        at++
        return true
    }

    private fun value(depth: Int): Any? {
        // Coordinates nest four deep. The limit keeps a hostile file from filling the stack.
        if (depth > 64) fail("lists nest too deep")
        space()
        if (at >= text.length) fail("the text ends too early")
        return when (text[at]) {
            '{' -> {
                at++
                val map = LinkedHashMap<String, Any?>()
                if (take('}')) return map
                do {
                    space()
                    if (at >= text.length || text[at] != '"') fail("expected a name")
                    val name = string()
                    if (!take(':')) fail("expected ':'")
                    map[name] = value(depth + 1)
                } while (take(','))
                if (!take('}')) fail("expected ',' or '}'")
                map
            }
            '[' -> {
                at++
                val list = ArrayList<Any?>()
                if (take(']')) return list
                do list += value(depth + 1) while (take(','))
                if (!take(']')) fail("expected ',' or ']'")
                list
            }
            '"' -> string()
            't' -> word("true", true)
            'f' -> word("false", false)
            'n' -> word("null", null)
            else -> number()
        }
    }

    private fun word(word: String, value: Any?): Any? {
        if (!text.startsWith(word, at)) fail("unknown word")
        at += word.length
        return value
    }

    private fun number(): Double {
        val from = at
        fun digits(): Boolean {
            val start = at
            while (at < text.length && text[at] in '0'..'9') at++
            return at > start
        }
        if (text[at] == '-') at++
        val first = at
        if (!digits()) fail("expected a value")
        if (text[first] == '0' && at > first + 1) fail("a number must not start with 0")
        if (at < text.length && text[at] == '.') { at++; if (!digits()) fail("expected a digit") }
        if (at < text.length && (text[at] == 'e' || text[at] == 'E')) {
            at++
            if (at < text.length && (text[at] == '+' || text[at] == '-')) at++
            if (!digits()) fail("expected a digit")
        }
        val value = text.substring(from, at).toDouble()
        if (!value.isFinite()) fail("a number is too large")
        return value
    }

    private fun string(): String {
        at++
        val start = at
        while (at < text.length && text[at] != '"' && text[at] != '\\' && text[at] >= ' ') at++
        if (at < text.length && text[at] == '"') return text.substring(start, at++)
        val out = StringBuilder().append(text, start, at)
        while (true) {
            if (at >= text.length) fail("a string has no end")
            val c = text[at++]
            when {
                c == '"' -> return out.toString()
                c < ' ' -> fail("a control character in a string")
                c != '\\' -> out.append(c)
                else -> {
                    if (at >= text.length) fail("a string has no end")
                    when (val e = text[at++]) {
                        '"', '\\', '/' -> out.append(e)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            var code = 0
                            repeat(4) {
                                val d = if (at < text.length) text[at].digitToIntOrNull(16) else null
                                code = code * 16 + (d ?: fail("a bad \\u code"))
                                at++
                            }
                            out.append(code.toChar())
                        }
                        else -> fail("a bad escape")
                    }
                }
            }
        }
    }
}
