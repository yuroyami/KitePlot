/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Turns places on the globe into places on a flat map and back. The globe is a sphere with a radius of 1, so the map
 * has no unit. x grows to the east and y to the north. Make your own by extending this class.
 *
 * @property centerLongitude the longitude, in degrees, in the middle of the map.
 */
@SubclassOptInRequired(KitePlotExtensionApi::class)
public abstract class Projection(public val name: String, public val centerLongitude: Double = 0.0) {
    init {
        require(centerLongitude.isFinite()) { "the center longitude must be finite, got $centerLongitude" }
    }

    /**
     * Writes the map x and y of a place, given in degrees, into [out]. False when the map does not show the place, such as
     * the far side of an orthographic globe. Then [out] holds no result.
     */
    public fun project(longitude: Double, latitude: Double, out: DoubleArray): Boolean {
        if (!longitude.isFinite() || !(abs(latitude) <= 90.0)) return false
        return forward(wrap(longitude - centerLongitude) * RAD, latitude * RAD, out) && out[0].isFinite() && out[1].isFinite()
    }

    /** Writes the longitude and the latitude of the map point ([x], [y]), in degrees, into [out]. False outside the map. */
    public fun invert(x: Double, y: Double, out: DoubleArray): Boolean {
        if (!x.isFinite() || !y.isFinite() || !inverse(x, y, out)) return false
        if (!(abs(out[0]) <= PI + 1e-9) || !(abs(out[1]) <= PI / 2 + 1e-9)) return false
        out[0] = wrap(out[0] / RAD + centerLongitude)
        out[1] = (out[1] / RAD).coerceIn(-90.0, 90.0)
        return true
    }

    /** The latitudes that the map shows, in degrees. Regions are cut there. */
    protected open val shownLatitudes: ClosedFloatingPointRange<Double> get() = -90.0..90.0
    internal val latitudes: ClosedFloatingPointRange<Double> get() = shownLatitudes

    /** For a globe: the angle from the center, in radians, where it ends. Null for a flat map. */
    internal open val horizon: Double? get() = null

    /** For a globe: the latitude of the center in degrees. */
    internal open val centerLatitude: Double get() = 0.0

    /** For a globe: writes the point of the rim in [direction], in radians clockwise from north, into [out]. */
    internal open fun rim(direction: Double, out: DoubleArray): Unit = error("$this has no rim")

    /** As [project], with a [longitude] from the center that keeps its side at -180 and 180. */
    internal fun projectFromCenter(longitude: Double, latitude: Double, out: DoubleArray): Boolean =
        forward(longitude * RAD, latitude * RAD, out) && out[0].isFinite() && out[1].isFinite()

    /** [lambda] is the longitude from the center, from -π to π, and [phi] the latitude, both in radians. */
    protected abstract fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean

    /** Writes the longitude from the center and the latitude, in radians, into [out]. */
    protected abstract fun inverse(x: Double, y: Double, out: DoubleArray): Boolean

    override fun toString(): String = name

    public companion object {
        /** Longitude and latitude as a plain grid. Lengths are right along [standardParallel] and along every meridian. */
        public fun equirectangular(centerLongitude: Double = 0.0, standardParallel: Double = 0.0): Projection =
            Equirectangular(centerLongitude, standardParallel)

        /**
         * Keeps angles, and makes areas near the poles far too large. It is the projection of web map tiles (Web Mercator)
         * and ends at 85.0511 degrees north and south, which makes the world a square. Do not use it to compare areas.
         */
        public fun mercator(centerLongitude: Double = 0.0): Projection = Mercator(centerLongitude)

        /** Keeps areas, so it is a good default for a world map with filled regions (Šavrič, Patterson and Jenny, 2018). */
        public fun equalEarth(centerLongitude: Double = 0.0): Projection = EqualEarth(centerLongitude)

        /** A compromise that looks natural for the whole world (Šavrič, Jenny, Patterson, Petrovič and Hurni, 2011). */
        public fun naturalEarth(centerLongitude: Double = 0.0): Projection = NaturalEarth(centerLongitude)

        /** A compromise for the whole world with poles as lines (Robinson, 1974). It gives the same map as PROJ. */
        public fun robinson(centerLongitude: Double = 0.0): Projection = Robinson(centerLongitude)

        /** Keeps areas. It fits a country that is wide from east to west. The parallels are the two with right lengths. */
        public fun albers(centerLongitude: Double, centerLatitude: Double, parallel1: Double, parallel2: Double): Projection =
            Albers(centerLongitude, centerLatitude, parallel1, parallel2)

        /** Keeps angles. It fits a country that is wide from east to west. The parallels are the two with right lengths. */
        public fun lambertConformal(centerLongitude: Double, centerLatitude: Double, parallel1: Double, parallel2: Double): Projection =
            LambertConformal(centerLongitude, centerLatitude, parallel1, parallel2)

        /** The globe as seen from far away. It shows one half. */
        public fun orthographic(centerLongitude: Double = 0.0, centerLatitude: Double = 0.0): Projection =
            Azimuthal.Orthographic(centerLongitude, centerLatitude)

        /** Keeps angles around a center. It shows everything within 150 degrees of the center. */
        public fun stereographic(centerLongitude: Double = 0.0, centerLatitude: Double = 90.0): Projection =
            Azimuthal.Stereographic(centerLongitude, centerLatitude)

        /** Keeps the distance and the direction from the center to every place. */
        public fun azimuthalEquidistant(centerLongitude: Double = 0.0, centerLatitude: Double = 90.0): Projection =
            Azimuthal.Equidistant(centerLongitude, centerLatitude)

        internal const val RAD = PI / 180

        /** [degrees] from -180 to 180. Both ends stay as they are, so a region can end at the edge of the map. */
        internal fun wrap(degrees: Double): Double {
            if (degrees in -180.0..180.0) return degrees
            val d = (degrees + 180.0) % 360.0
            return if (d < 0) d + 180.0 else d - 180.0
        }
    }
}

private fun latitude(value: Double, name: String): Double {
    require(value in -90.0..90.0) { "the $name must be from -90 to 90 degrees, got $value" }
    return value * Projection.RAD
}

private class Equirectangular(center: Double, parallel: Double) : Projection("equirectangular", center) {
    private val k = cos(latitude(parallel, "standard parallel"))

    init {
        require(k > 1e-9) { "the standard parallel must not be a pole" }
    }

    override fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean { out[0] = lambda * k; out[1] = phi; return true }
    override fun inverse(x: Double, y: Double, out: DoubleArray): Boolean { out[0] = x / k; out[1] = y; return true }
}

internal class Mercator(center: Double) : Projection("mercator", center) {
    override val shownLatitudes get() = -85.0511287798066..85.0511287798066

    override fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean {
        val y = if (abs(phi) < PI / 2) ln(tan(PI / 4 + phi / 2)) else Double.POSITIVE_INFINITY
        if (abs(y) > PI + 1e-9) return false
        out[0] = lambda; out[1] = y
        return true
    }

    override fun inverse(x: Double, y: Double, out: DoubleArray): Boolean {
        if (abs(y) > PI + 1e-9) return false
        out[0] = x; out[1] = 2 * atan(kotlin.math.exp(y)) - PI / 2
        return true
    }
}

/** Solves [f] of the latitude = [y] with Newton steps. [f] returns the value and its slope through [slope]. */
private inline fun solve(y: Double, slope: DoubleArray, f: (Double, DoubleArray) -> Double): Double {
    var phi = y
    repeat(20) {
        val step = (f(phi, slope) - y) / slope[0]
        phi -= step
        if (abs(step) < 1e-14) return phi
    }
    return phi
}

private class EqualEarth(center: Double) : Projection("equal earth", center) {
    private val m = sqrt(3.0) / 2

    // y and its slope, as polynomials of the helper angle.
    private fun y(t: Double, slope: DoubleArray): Double {
        val t2 = t * t
        val t6 = t2 * t2 * t2
        slope[0] = A1 + 3 * A2 * t2 + t6 * (7 * A3 + 9 * A4 * t2)
        return t * (A1 + A2 * t2 + t6 * (A3 + A4 * t2))
    }

    override fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean {
        val t = asin(m * sin(phi))
        val slope = DoubleArray(1)
        out[1] = y(t, slope)
        out[0] = lambda * cos(t) / (m * slope[0])
        return true
    }

    override fun inverse(x: Double, y: Double, out: DoubleArray): Boolean {
        val slope = DoubleArray(1)
        val t = solve(y, slope) { v, s -> y(v, s) }
        y(t, slope)
        val s = sin(t) / m
        if (!(abs(s) <= 1 + 1e-9)) return false
        out[0] = x * m * slope[0] / cos(t)
        out[1] = asin(s.coerceIn(-1.0, 1.0))
        return true
    }

    private companion object {
        const val A1 = 1.340264
        const val A2 = -0.081106
        const val A3 = 0.000893
        const val A4 = 0.003796
    }
}

private class NaturalEarth(center: Double) : Projection("natural earth", center) {
    private fun width(phi: Double): Double {
        val p2 = phi * phi
        val p4 = p2 * p2
        return 0.8707 - 0.131979 * p2 + p4 * (-0.013791 + p4 * p2 * (0.003971 - 0.001529 * p2))
    }

    private fun y(phi: Double, slope: DoubleArray): Double {
        val p2 = phi * phi
        val p6 = p2 * p2 * p2
        slope[0] = 1.007226 + 3 * 0.015085 * p2 + p6 * (-7 * 0.044475 + 9 * 0.028874 * p2 - 11 * 0.005916 * p2 * p2)
        return phi * (1.007226 + 0.015085 * p2 + p6 * (-0.044475 + 0.028874 * p2 - 0.005916 * p2 * p2))
    }

    override fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean {
        out[0] = lambda * width(phi); out[1] = y(phi, DoubleArray(1))
        return true
    }

    override fun inverse(x: Double, y: Double, out: DoubleArray): Boolean {
        val phi = solve(y, DoubleArray(1)) { v, s -> y(v, s) }
        if (!(abs(phi) <= PI / 2 + 1e-9)) return false
        out[0] = x / width(phi); out[1] = phi
        return true
    }
}

/** Robinson gave this map as a table for every 5 degrees. The curves between them, and so these numbers, are the ones of PROJ. */
private class Robinson(center: Double) : Projection("robinson", center) {
    // The value of the piece from row [k], [t] degrees further north.
    private fun at(table: DoubleArray, k: Int, t: Double) = table[4 * k] + t * (table[4 * k + 1] + t * (table[4 * k + 2] + t * table[4 * k + 3]))
    private fun slope(table: DoubleArray, k: Int, t: Double) = table[4 * k + 1] + t * (2 * table[4 * k + 2] + t * 3 * table[4 * k + 3])

    override fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean {
        val degrees = abs(phi) / RAD
        val k = (degrees / 5).toInt().coerceAtMost(17)
        out[0] = X_SCALE * lambda * at(widths, k, degrees - 5 * k)
        out[1] = Y_SCALE * at(heights, k, degrees - 5 * k) * sign(phi)
        return true
    }

    override fun inverse(x: Double, y: Double, out: DoubleArray): Boolean {
        val h = abs(y) / Y_SCALE
        if (h > 1 + 1e-9) return false
        var k = 0
        while (k < 17 && heights[4 * k + 4] <= h) k++
        var t = 5 * (h - heights[4 * k]) / ((if (k < 17) heights[4 * k + 4] else 1.0) - heights[4 * k])
        repeat(10) { t -= (at(heights, k, t) - h) / slope(heights, k, t) }
        t = t.coerceIn(0.0, 5.0)
        out[0] = x / (X_SCALE * at(widths, k, t))
        out[1] = (5 * k + t) * RAD * sign(y)
        return true
    }

    private companion object {
        const val X_SCALE = 0.8487
        const val Y_SCALE = 1.3523

        // PROJ keeps its numbers in 32 bits.
        private fun table(vararg v: Float) = DoubleArray(v.size) { v[it].toDouble() }

        // Four numbers of a cubic curve for every 5 degrees, from the equator to 85 degrees.
        val widths = table(
        1.0f, 0.0f, -7.15515e-05f, 3.1103e-06f,
        0.9986f, -0.000482243f, -2.4897e-05f, -1.3309e-06f,
        0.9954f, -0.00083103f, -4.48605e-05f, -9.86701e-07f,
        0.99f, -0.00135364f, -5.9661e-05f, 3.6777e-06f,
        0.9822f, -0.00167442f, -4.49547e-06f, -5.72411e-06f,
        0.973f, -0.00214868f, -9.03571e-05f, 1.8736e-08f,
        0.96f, -0.00305085f, -9.00761e-05f, 1.64917e-06f,
        0.9427f, -0.00382792f, -6.53386e-05f, -2.6154e-06f,
        0.9216f, -0.00467746f, -0.00010457f, 4.81243e-06f,
        0.8962f, -0.00536223f, -3.23831e-05f, -5.43432e-06f,
        0.8679f, -0.00609363f, -0.000113898f, 3.32484e-06f,
        0.835f, -0.00698325f, -6.40253e-05f, 9.34959e-07f,
        0.7986f, -0.00755338f, -5.00009e-05f, 9.35324e-07f,
        0.7597f, -0.00798324f, -3.5971e-05f, -2.27626e-06f,
        0.7186f, -0.00851367f, -7.01149e-05f, -8.6303e-06f,
        0.6732f, -0.00986209f, -0.000199569f, 1.91974e-05f,
        0.6213f, -0.010418f, 8.83923e-05f, 6.24051e-06f,
        0.5722f, -0.00906601f, 0.000182f, 6.24051e-06f,
        )
        val heights = table(
        0.0f, 0.0124f, 1.21431e-18f, -8.45284e-11f,
        0.062f, 0.0124f, -1.26793e-09f, 4.22642e-10f,
        0.124f, 0.0124f, 5.07171e-09f, -1.60604e-09f,
        0.186f, 0.0123999f, -1.90189e-08f, 6.00152e-09f,
        0.248f, 0.0124002f, 7.10039e-08f, -2.24e-08f,
        0.31f, 0.0123992f, -2.64997e-07f, 8.35986e-08f,
        0.372f, 0.0124029f, 9.88983e-07f, -3.11994e-07f,
        0.434f, 0.0123893f, -3.69093e-06f, -4.35621e-07f,
        0.4958f, 0.0123198f, -1.02252e-05f, -3.45523e-07f,
        0.5571f, 0.0121916f, -1.54081e-05f, -5.82288e-07f,
        0.6176f, 0.0119938f, -2.41424e-05f, -5.25327e-07f,
        0.6769f, 0.011713f, -3.20223e-05f, -5.16405e-07f,
        0.7346f, 0.0113541f, -3.97684e-05f, -6.09052e-07f,
        0.7903f, 0.0109107f, -4.89042e-05f, -1.04739e-06f,
        0.8435f, 0.0103431f, -6.4615e-05f, -1.40374e-09f,
        0.8936f, 0.00969686f, -6.4636e-05f, -8.547e-06f,
        0.9394f, 0.00840947f, -0.000192841f, -4.2106e-06f,
        0.9761f, 0.00616527f, -0.000256f, -4.2106e-06f,
        )
    }
}

/** A cone over the globe, cut open. The parallels are arcs around one point. */
private abstract class Conic(name: String, center: Double, parallel1: Double, parallel2: Double) : Projection(name, center) {
    protected val phi1 = latitude(parallel1, "first parallel")
    protected val phi2 = latitude(parallel2, "second parallel")

    init {
        require(abs(phi1 + phi2) > 1e-9) { "the two parallels must not be opposite, got $parallel1 and $parallel2" }
    }

    protected abstract val n: Double
    protected abstract val rho0: Double
    protected abstract fun rho(phi: Double): Double
    protected abstract fun phi(rho: Double): Double

    override fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean {
        val r = rho(phi)
        if (!r.isFinite()) return false
        out[0] = r * sin(n * lambda); out[1] = rho0 - r * cos(n * lambda)
        return true
    }

    override fun inverse(x: Double, y: Double, out: DoubleArray): Boolean {
        val s = sign(n)
        val r = hypot(x, rho0 - y)
        out[0] = if (r == 0.0) 0.0 else atan2(s * x, s * (rho0 - y)) / n
        out[1] = phi(s * r)
        return out[1].isFinite()
    }
}

private class Albers(center: Double, latitude0: Double, parallel1: Double, parallel2: Double) : Conic("albers", center, parallel1, parallel2) {
    override val n = (sin(phi1) + sin(phi2)) / 2
    private val c = cos(phi1).pow(2) + 2 * n * sin(phi1)
    override val rho0 = rho(latitude(latitude0, "center latitude"))

    override fun rho(phi: Double) = sqrt(maxOf(0.0, c - 2 * n * sin(phi))) / n
    override fun phi(rho: Double): Double = ((c - (rho * n).pow(2)) / (2 * n)).let { if (abs(it) <= 1 + 1e-9) asin(it.coerceIn(-1.0, 1.0)) else Double.NaN }
}

private class LambertConformal(center: Double, latitude0: Double, parallel1: Double, parallel2: Double) :
    Conic("lambert conformal conic", center, parallel1, parallel2) {
    private fun t(phi: Double) = tan(PI / 4 + phi / 2)

    init {
        require(maxOf(abs(parallel1), abs(parallel2), abs(latitude0)) < 90.0) { "the parallels and the center latitude must not be a pole" }
    }

    override val n = if (abs(phi1 - phi2) < 1e-9) sin(phi1) else ln(cos(phi1) / cos(phi2)) / ln(t(phi2) / t(phi1))
    private val f = cos(phi1) * t(phi1).pow(n) / n
    override val rho0 = rho(latitude(latitude0, "center latitude"))

    // The pole on the open side of the cone is infinitely far away, and the last degrees before it take most of the map.
    override val shownLatitudes get() = if (n > 0) -80.0..90.0 else -90.0..80.0

    override fun rho(phi: Double): Double = when {
        phi * sign(n) >= PI / 2 - 1e-12 -> 0.0
        phi * sign(n) <= -PI / 2 + 1e-12 -> Double.POSITIVE_INFINITY
        else -> f / t(phi).pow(n)
    }

    override fun phi(rho: Double): Double = if (rho == 0.0) sign(n) * PI / 2 else 2 * atan((f / rho).pow(1 / n)) - PI / 2
}

/** The view around one center. [radius] gives the distance on the map for an angle on the globe. */
private abstract class Azimuthal(name: String, center: Double, latitude0: Double, private val widest: Double) : Projection(name, center) {
    private val phi0 = latitude(latitude0, "center latitude")
    private val sin0 = sin(phi0)
    private val cos0 = cos(phi0)

    override val horizon: Double get() = widest
    override val centerLatitude: Double = latitude0

    override fun rim(direction: Double, out: DoubleArray) {
        out[0] = radius(widest) * sin(direction)
        out[1] = radius(widest) * cos(direction)
    }

    protected abstract fun radius(angle: Double): Double
    protected abstract fun angle(radius: Double): Double

    override fun forward(lambda: Double, phi: Double, out: DoubleArray): Boolean {
        val x = cos(phi) * sin(lambda)
        val y = cos0 * sin(phi) - sin0 * cos(phi) * cos(lambda)
        val s = hypot(x, y)
        // atan2 stays exact near the center and near the far side, where acos does not.
        val angle = atan2(s, sin0 * sin(phi) + cos0 * cos(phi) * cos(lambda))
        if (angle > widest + 1e-12) return false
        val k = if (s < 1e-300) 0.0 else radius(angle) / s
        out[0] = k * x; out[1] = k * y
        return true
    }

    override fun inverse(x: Double, y: Double, out: DoubleArray): Boolean {
        val r = hypot(x, y)
        if (r > radius(widest) * (1 + 1e-12)) return false
        if (r == 0.0) { out[0] = 0.0; out[1] = phi0; return true }
        val a = angle(r)
        out[1] = asin((cos(a) * sin0 + y * sin(a) * cos0 / r).coerceIn(-1.0, 1.0))
        out[0] = atan2(x * sin(a), r * cos0 * cos(a) - y * sin0 * sin(a))
        return true
    }

    class Orthographic(center: Double, latitude0: Double) : Azimuthal("orthographic", center, latitude0, PI / 2) {
        override fun radius(angle: Double) = sin(angle)
        override fun angle(radius: Double) = asin(minOf(1.0, radius))
    }

    class Stereographic(center: Double, latitude0: Double) : Azimuthal("stereographic", center, latitude0, PI * 150 / 180) {
        override fun radius(angle: Double) = 2 * tan(angle / 2)
        override fun angle(radius: Double) = 2 * atan(radius / 2)
    }

    class Equidistant(center: Double, latitude0: Double) : Azimuthal("azimuthal equidistant", center, latitude0, PI - 1e-3) {
        // The map ends just before the far point, because the rim is that one point in every direction.
        override fun radius(angle: Double) = angle
        override fun angle(radius: Double) = radius
    }
}

/** The angle between two places on the globe, in radians. */
internal fun greatCircle(lon1: Double, lat1: Double, lon2: Double, lat2: Double): Double {
    val a = lat1 * Projection.RAD
    val b = lat2 * Projection.RAD
    return acos((sin(a) * sin(b) + cos(a) * cos(b) * cos((lon2 - lon1) * Projection.RAD)).coerceIn(-1.0, 1.0))
}
