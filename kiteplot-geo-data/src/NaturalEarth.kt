/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo.data

import io.github.yuroyami.kiteplot.geo.GeoFeature
import io.github.yuroyami.kiteplot.geo.GeoGeometry

/** The world of [Natural Earth](https://www.naturalearthdata.com), a public domain map, for a scale of 1:110 million. */
public object NaturalEarth {
    /**
     * The 177 countries, in the order of their names. At this scale, small countries such as Malta and Singapore are left out.
     *
     * The `id` of a country is its code of three letters (ISO 3166-1), such as `PRT`. Its properties are:
     * - `name`: its English name
     * - `iso2`: its code of two letters, or null
     * - `continent`: the English name of its continent
     *
     * Places are exact to a hundredth of a degree. The borders are the ones of Natural Earth, which shows who controls a place
     * and not who claims it. For the view of another country, or for more detail, read a file with `GeoJson.parse`.
     *
     * Northern Cyprus, Somaliland and Kosovo have no ISO code. Their ids are the ones of Natural Earth: `CYN`, `SOL` and `KOS`.
     */
    public val countries: List<GeoFeature> by lazy { TABLE.map(::read) }

    private val byCode by lazy { countries.associateBy { it.id } }

    /** The country with the code [iso3] of three letters, or null. */
    public fun country(iso3: String): GeoFeature? = byCode[iso3.uppercase()]
}

private fun read(line: String): GeoFeature {
    val (name, three, two, continent, shape) = line.split('|')
    val polygons = shape.split(';').map { polygon -> polygon.split(',').map(::ring) }
    return GeoFeature(GeoGeometry(polygons = polygons), mapOf("name" to name, "iso2" to two.ifEmpty { null }, "continent" to continent), three)
}

// The script tools/geo_data.py describes the numbers.
private fun ring(text: String): DoubleArray {
    val out = DoubleArray(text.count { it in LAST } + 2)
    var size = 0
    val at = IntArray(2)
    var number = 0
    var shift = 0
    for (c in text) {
        val last = LAST.indexOf(c)
        number += (if (last >= 0) last else c.digitToInt(32)) shl shift
        shift += 5
        if (last < 0) continue
        val axis = size % 2
        at[axis] += if (number % 2 == 0) number / 2 else -(number + 1) / 2
        out[size++] = at[axis] / 100.0
        number = 0
        shift = 0
    }
    // A ring ends where it starts.
    out[size] = out[0]
    out[size + 1] = out[1]
    return out
}

private const val LAST = "WXYZ!#%&()ABCDEFGHIJKLMNOPQRSTUV"
