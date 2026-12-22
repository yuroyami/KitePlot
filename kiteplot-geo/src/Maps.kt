/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.KitePlotDsl
import io.github.yuroyami.kiteplot.PlotShape
import io.github.yuroyami.kiteplot.PointScope
import io.github.yuroyami.kiteplot.ShapeScope
import io.github.yuroyami.kiteplot.TextScope
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.shape
import io.github.yuroyami.kiteplot.text
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/**
 * Draws a map: every mark in [block] takes longitudes and latitudes in degrees, and [projection] places them. The plot
 * hides its axes and keeps the map in its own proportions.
 *
 * ```kotlin
 * plot {
 *     geoMap(Projection.equalEarth()) {
 *         sphere()
 *         graticule()
 *         regions(world) { colorBy { it.properties["income"] as? Double } }
 *         symbols(cities, longitude = { it.lon }, latitude = { it.lat }) { describe { it.name } }
 *     }
 * }
 * ```
 */
public fun CartesianScope.geoMap(projection: Projection = Projection.equalEarth(), block: GeoMapScope.() -> Unit) {
    equalAspect()
    xAxis { hide() }
    yAxis { hide() }
    GeoMapScope(this, projection).block()
}

/** The scope of [geoMap]. */
@KitePlotDsl
public class GeoMapScope internal constructor(private val plot: CartesianScope, public val projection: Projection) {
    private val cutter = MapCutter(projection)

    /**
     * The regions and the lines of each row, such as countries. Color them with `colorBy` for a choropleth: a map whose colors
     * show a value. Use a projection that keeps areas for it, such as [Projection.equalEarth].
     */
    public fun <T> regions(data: List<T>, geometry: (T) -> GeoGeometry, style: ShapeScope<T>.() -> Unit = {}) {
        plot.shape(data, { row -> geometry(row).let { g -> PlotShape(cutter.polygons(g.polygons), g.lines.flatMap { cutter.line(it) }) } }, style)
    }

    /** The regions and the lines of [features]. The label of each one is its `name` property, or its id. */
    public fun regions(features: List<GeoFeature>, style: ShapeScope<GeoFeature>.() -> Unit = {}) {
        regions(features, { it.geometry }) {
            label { f -> f.properties["name"] ?: f.properties["NAME"] ?: f.id }
            style()
        }
    }

    /** A symbol at each place. With `sizeBy` it is a bubble map. A place that the map does not show gets no symbol. */
    public fun <T> symbols(data: List<T>, longitude: (T) -> Double, latitude: (T) -> Double, style: PointScope<T>.() -> Unit = {}) {
        plot.point(data, x = { x(longitude(it), latitude(it)) }, y = { y(longitude(it), latitude(it)) }) {
            describe { placeText(longitude(it), latitude(it)) }
            style()
        }
    }

    /** A text at each place, such as the name of a city. */
    public fun <T> labels(data: List<T>, longitude: (T) -> Double, latitude: (T) -> Double, style: TextScope<T>.() -> Unit) {
        plot.text(data, x = { x(longitude(it), latitude(it)) }, y = { y(longitude(it), latitude(it)) }, style)
    }

    /**
     * A line for each row. [path] gives its places as longitude, latitude pairs. [greatCirclePath] gives the shortest way
     * between two places, for flights and flows.
     */
    public fun <T> routes(data: List<T>, path: (T) -> DoubleArray, style: ShapeScope<T>.() -> Unit = {}) {
        plot.shape(data, { PlotShape(emptyList(), cutter.line(path(it))) }, style)
    }

    /**
     * Fills the whole globe behind the map, for the sea, and makes room for all of it. Without a [fill] the color fits the
     * theme. Call it before [graticule].
     */
    public fun sphere(fill: PlotColor? = null) {
        val outline = cutter.outline()
        var x0 = Double.POSITIVE_INFINITY
        var x1 = Double.NEGATIVE_INFINITY
        var y0 = Double.POSITIVE_INFINITY
        var y1 = Double.NEGATIVE_INFINITY
        for (i in outline.indices step 2) {
            x0 = minOf(x0, outline[i]); x1 = maxOf(x1, outline[i])
            y0 = minOf(y0, outline[i + 1]); y1 = maxOf(y1, outline[i + 1])
        }
        plot.xAxis { limits(x0, x1) }
        plot.yAxis { limits(y0, y1) }
        plot.drawBehindPanel {
            val b = ScenePath.Builder()
            for (i in outline.indices step 2) at(outline[i], outline[i + 1])?.let { if (i == 0) b.moveTo(it.x, it.y) else b.lineTo(it.x, it.y) }
            path(b.close().build(), fill = fill ?: PlotColor(if (theme.isDark) 0xFF1C2A36.toInt() else 0xFFE4EDF4.toInt()), stroke = null)
        }
    }

    /** Lines of equal longitude and latitude behind the map, every [step] degrees. */
    public fun graticule(step: Double = 30.0, color: PlotColor? = null) {
        require(step in 1.0..90.0) { "the step of a graticule must be from 1 to 90 degrees, got $step" }
        val lines = ArrayList<DoubleArray>()
        for (k in 0 until ceil(360 / step - 1e-9).toInt()) lines += cutter.line(doubleArrayOf(-180 + k * step, -90.0, -180 + k * step, 90.0))
        val top = ceil(90 / step - 1e-9).toInt() - 1
        // The ends stay on the two sides of the edge of the map. Three steps, because a line takes the short way around.
        val c = projection.centerLongitude
        for (k in -top..top) lines += cutter.line(doubleArrayOf(c - 180, k * step, c - 60, k * step, c + 60, k * step, c + 180, k * step))
        plot.drawBehindPanel {
            for (line in lines) {
                val points = FloatArray(line.size)
                for (i in line.indices step 2) {
                    val p = at(line[i], line[i + 1]) ?: continue
                    points[i] = p.x
                    points[i + 1] = p.y
                }
                polyline(points, color ?: PlotColor(if (theme.isDark) 0x38FFFFFF else 0x30000000), 0.6f)
            }
        }
    }

    private val out = DoubleArray(2)
    private fun x(lon: Double, lat: Double): Double = if (projection.project(lon, lat, out)) out[0] else Double.NaN
    private fun y(lon: Double, lat: Double): Double = if (projection.project(lon, lat, out)) out[1] else Double.NaN
}

/** A place in words, such as "48.86°N, 2.35°E". */
internal fun placeText(longitude: Double, latitude: Double): String {
    fun degrees(v: Double, plus: Char, minus: Char): String {
        val hundredths = round(abs(v) * 100).toLong()
        val rest = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
        return "${hundredths / 100}${if (rest.isEmpty()) "" else ".$rest"}°${if (hundredths == 0L) "" else if (v < 0) minus else plus}"
    }
    return if (!longitude.isFinite() || !latitude.isFinite()) "missing" else "${degrees(latitude, 'N', 'S')}, ${degrees(longitude, 'E', 'W')}"
}

/**
 * The shortest way over the globe between two places, as longitude, latitude pairs in steps of 2 degrees. For two places
 * on opposite sides of the globe, every way is as short, and it takes one of them.
 */
public fun greatCirclePath(fromLongitude: Double, fromLatitude: Double, toLongitude: Double, toLatitude: Double): DoubleArray {
    fun vector(lon: Double, lat: Double): DoubleArray {
        val a = lon * Projection.RAD
        val b = lat * Projection.RAD
        return doubleArrayOf(cos(b) * cos(a), cos(b) * sin(a), sin(b))
    }
    val from = vector(fromLongitude, fromLatitude)
    val to = vector(toLongitude, toLatitude)
    val dot = from[0] * to[0] + from[1] * to[1] + from[2] * to[2]
    // The direction at the start that leads to the end.
    var side = DoubleArray(3) { to[it] - dot * from[it] }
    var length = hypot(hypot(side[0], side[1]), side[2])
    val angle = atan2(length, dot)
    if (length < 1e-12) {
        if (dot > 0) return doubleArrayOf(fromLongitude, fromLatitude, toLongitude, toLatitude)
        side = vector(fromLongitude, if (fromLatitude > 0) fromLatitude - 90 else fromLatitude + 90)
        length = 1.0
    }
    val n = maxOf(1, ceil(angle / (PI / 90)).toInt())
    val path = DoubleArray(2 * n + 2)
    for (k in 0..n) {
        val a = angle * k / n
        val p = DoubleArray(3) { cos(a) * from[it] + sin(a) * side[it] / length }
        path[2 * k] = atan2(p[1], p[0]) / Projection.RAD
        path[2 * k + 1] = atan2(p[2], hypot(p[0], p[1])) / Projection.RAD
    }
    // The ends exactly as given.
    path[0] = fromLongitude; path[1] = fromLatitude
    path[2 * n] = toLongitude; path[2 * n + 1] = toLatitude
    return path
}
