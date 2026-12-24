/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.geo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/**
 * Projects regions and lines, and cuts them where the map ends. A flat map ends at the meridian opposite its center. A
 * globe ends at its horizon. An edge between two positions is straight in longitude and latitude, as RFC 7946 says.
 */
internal class MapCutter(private val projection: Projection) {
    private val out = DoubleArray(2)
    private val polar = DoubleArray(2)

    /** The parts of [polygons] on the map. Each part is its outline and then its holes. */
    fun polygons(polygons: List<List<DoubleArray>>): List<List<DoubleArray>> = whole(polygons).flatMap { rings ->
        val flat = rings.map { unroll(it) }
        when {
            flat.isEmpty() || flat[0].points.size < 6 -> emptyList()
            projection.horizon == null -> sliced(flat.map { it.closed() })
            else -> onGlobe(flat)
        }
    }

    // Files for flat maps cut a region at 180 degrees. The two sides of the cut would show as a line where this map goes on.
    private fun whole(polygons: List<List<DoubleArray>>): List<List<DoubleArray>> {
        if (projection.horizon == null && abs(projection.centerLongitude) == 0.0) return polygons
        val (cut, others) = polygons.partition { rings -> rings.any { hasSeam(it) } && rings.none { hasPoleEdge(it) } }
        if (cut.isEmpty()) return polygons
        val rings = Seam().join(cut) ?: return polygons
        val outer = ArrayList<Pair<DoubleArray, ArrayList<DoubleArray>>>()
        val holes = ArrayList<DoubleArray>()
        for (ring in rings) {
            val flat = unroll(ring)
            if (flat.turns != 0) return polygons
            if (flat.points.size >= 6) if (area(flat.points) > 0) outer += ring to ArrayList() else holes += ring
        }
        for (hole in holes) {
            val flat = unroll(hole).points
            val home = outer.firstOrNull { (o, _) -> unroll(o).points.let { p -> (-1..1).any { holds(p, flat[0] + 360 * it, flat[1]) } } } ?: outer.firstOrNull()
            home?.second?.add(hole)
        }
        return others + outer.map { (o, inside) -> listOf(o) + inside }
    }

    private fun hasSeam(ring: DoubleArray): Boolean = (ring.indices step 2).any { isSeam(ring, it, (it + 2) % ring.size) }

    private fun isSeam(ring: DoubleArray, a: Int, b: Int): Boolean = abs(ring[a]) == 180.0 && ring[b] == ring[a] && ring[a + 1] != ring[b + 1]

    /** Takes the edges along 180 degrees out of rings, where they run along both sides, and joins the rings there. */
    private inner class Seam {
        // A piece of a ring from the seam to the seam.
        private inner class Chain(val points: DoubleArray) {
            val from get() = points[1]
            val to get() = points[points.size - 1]
        }

        private val rings = ArrayList<DoubleArray>()
        private val chains = ArrayList<Chain>()

        // Two latitudes for each edge along the seam, in its direction.
        private val edges = ArrayList<DoubleArray>()

        /** The joined rings, with outer rings to the left and holes to the right. Null when the rings do not close. */
        fun join(polygons: List<List<DoubleArray>>): List<DoubleArray>? {
            for (rings in polygons) for ((i, ring) in rings.withIndex()) add(if ((area(ring) > 0) == (i == 0)) ring else reversed(ring))
            // What the two sides do not share stays as an edge.
            val stops = edges.flatMap { it.asList() }.distinct().sorted()
            for (k in 0 until stops.size - 1) {
                val a = stops[k]
                val b = stops[k + 1]
                val ups = edges.sumOf { (from, to) -> if (from <= a && to >= b) 1 else if (to <= a && from >= b) -1 else 0 }
                repeat(abs(ups)) { chains += Chain(if (ups > 0) doubleArrayOf(180.0, a, 180.0, b) else doubleArrayOf(-180.0, b, -180.0, a)) }
            }
            val waiting = chains.groupByTo(HashMap()) { it.from }
            for (first in chains) {
                if (waiting[first.from]?.remove(first) != true) continue
                val points = Points()
                var chain = first
                var east = 0.0
                while (true) {
                    east += chain.points[chain.points.size - 2] - chain.points[0]
                    // The next chain starts at the end of this one.
                    for (i in 0 until chain.points.size - 2 step 2) points.add(chain.points[i], chain.points[i + 1])
                    if (chain.to == first.from) break
                    chain = waiting[chain.to]?.removeFirstOrNull() ?: return null
                }
                // A band around the whole globe has no outer ring, so it stays as the file has it.
                if (east != 0.0) return null
                rings += points.toArray()
            }
            return rings
        }

        private fun add(ring: DoubleArray) {
            val n = if (ring.size >= 4 && ring[0] == ring[ring.size - 2] && ring[1] == ring[ring.size - 1]) ring.size - 2 else ring.size
            val open = if (n == ring.size) ring else ring.copyOf(n)
            val start = (0 until n step 2).firstOrNull { isSeam(open, it, (it + 2) % n) }
            if (start == null) { rings += open; return }
            var points = Points()
            for (k in 0 until n / 2) {
                val a = (start + 2 * k) % n
                val b = (a + 2) % n
                if (isSeam(open, a, b)) {
                    if (points.size > 2) chains += Chain(points.toArray())
                    points = Points()
                    edges += doubleArrayOf(open[a + 1], open[b + 1])
                }
                points.add(open[b], open[b + 1])
            }
            if (points.size > 2) chains += Chain(points.toArray())
        }

        private fun reversed(ring: DoubleArray) = DoubleArray(ring.size) { ring[ring.size - 2 - (it and 1.inv()) + (it and 1)] }
    }

    /** The edge of the whole map as one ring. */
    fun outline(): DoubleArray {
        if (projection.horizon != null) return rim()
        val (south, north) = projection.latitudes.start to projection.latitudes.endInclusive
        return projected(doubleArrayOf(-180.0, south, 180.0, south, 180.0, north, -180.0, north)) ?: DoubleArray(0)
    }

    /**
     * A ring as pairs of the longitude from the center and the latitude. The longitude runs on past 180 degrees, so the ring
     * has no jump. With a [pole], the ring goes around the globe [turns] times, 1 or -1, and holds that pole.
     */
    private class Unrolled(val points: DoubleArray, val turns: Int, val pole: Double) {
        /** The points, and for a ring around the globe the first point again, one turn further. */
        val path: DoubleArray get() = if (turns == 0) points else points + doubleArrayOf(points[0] + 360 * turns, points[1])

        /** A ring in longitude and latitude. A ring around the globe is closed over the pole, at the edges of a flat map. */
        fun closed(): DoubleArray {
            if (turns == 0) return points
            // Three turns cover the whole map from any start, so no border of the shape falls inside of the map.
            val out = Points()
            for (k in -1..1) for (i in points.indices step 2) out.add(points[i] + 360 * turns * k, points[i + 1])
            out.add(points[0] + 720 * turns, points[1])
            out.add(points[0] + 720 * turns, pole)
            out.add(points[0] - 360 * turns, pole)
            return out.toArray()
        }
    }

    private fun unroll(source: DoubleArray): Unrolled {
        val ring = withoutPoleEdge(source)
        var n = ring.size / 2
        if (n > 1 && ring[0] == ring[2 * n - 2] && ring[1] == ring[2 * n - 1]) n--
        if (n < 3) return Unrolled(DoubleArray(0), 0, 0.0)
        val x = DoubleArray(n)
        x[0] = Projection.wrap(ring[0] - projection.centerLongitude)
        for (i in 1 until n) x[i] = x[i - 1] + step(ring, i - 1, i)
        val turns = round((x[n - 1] + step(ring, n - 1, 0) - x[0]) / 360).toInt()
        // A band around the whole globe unrolls to nothing, because both of its ends are the same meridian. Its own numbers are right.
        val isBand = turns == 0 && x.max() - x.min() < 1e-9 && (0 until n).any { abs(ring[2 * it] - ring[0]) > 359 }
        val points = DoubleArray(2 * n) { if (it % 2 == 1) ring[it] else if (isBand) ring[it] - projection.centerLongitude else x[it / 2] }
        // The nearer pole is inside.
        return Unrolled(points, turns.coerceIn(-1, 1), if ((0 until n).sumOf { ring[2 * it + 1] } < 0) -90.0 else 90.0)
    }

    // Files for flat maps close a region around a pole, such as Antarctica, along the edge of the map. Without that edge the
    // ring goes around the globe, and no border shows on other maps.
    private fun withoutPoleEdge(ring: DoubleArray): DoubleArray {
        if (!hasPoleEdge(ring)) return ring
        val out = Points()
        for (i in 0 until ring.size / 2) if (abs(ring[2 * i + 1]) != 90.0) out.add(ring[2 * i], ring[2 * i + 1])
        return out.toArray()
    }

    private fun hasPoleEdge(ring: DoubleArray): Boolean {
        val n = ring.size / 2
        fun isAtPole(i: Int) = abs(ring[2 * i + 1]) == 90.0
        return (0 until n).any { val j = (it + 1) % n; isAtPole(it) && isAtPole(j) && abs(ring[2 * j] - ring[2 * it]) > 359 }
    }

    // The short way east from position i to j.
    private fun step(ring: DoubleArray, i: Int, j: Int): Double = (ring[2 * j] - ring[2 * i]).let { if (abs(it) <= 180) it else it - 360 * round(it / 360) }

    // ---- Flat maps ----

    private fun sliced(rings: List<DoubleArray>): List<List<DoubleArray>> {
        val outlines = slices(rings[0])
        val holes = rings.drop(1).flatMap { slices(it) }
        return outlines.mapNotNull { outline ->
            // A hole belongs to the slice that holds most of its points. Points on a shared edge can fall on either side.
            val inside = holes.filter { h -> (h.indices step 2).count { holds(outline, h[it], h[it + 1]) } * 2 > h.size / 2 }
            projected(outline)?.let { o -> listOf(o) + inside.mapNotNull { projected(it) } }
        }
    }

    private fun slices(ring: DoubleArray): List<DoubleArray> {
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (i in ring.indices step 2) { lo = minOf(lo, ring[i]); hi = maxOf(hi, ring[i]) }
        val slices = ArrayList<DoubleArray>()
        // A ring closed over a pole covers the map more than once, and one copy is enough.
        val copies = if (hi - lo > 900) 0..0 else floor((lo + 180) / 360).toInt()..ceil((hi - 180) / 360).toInt()
        for (k in copies) {
            val west = 360.0 * k - 180
            var part = ring
            if (lo < west) part = keep(part, 0, west, 1)
            if (hi > west + 360) part = keep(part, 0, west + 360, -1)
            part = keep(part, 1, projection.latitudes.start, 1)
            part = keep(part, 1, projection.latitudes.endInclusive, -1)
            if (part.size < 6) continue
            slices += DoubleArray(part.size) { if (it % 2 == 0) (part[it] - 360 * k).coerceIn(-180.0, 180.0) else part[it] }
        }
        return slices
    }

    // The part of a ring on one side of a line: x (axis 0) or y (axis 1) at [limit] (Sutherland and Hodgman).
    private fun keep(ring: DoubleArray, axis: Int, limit: Double, side: Int): DoubleArray {
        fun isIn(i: Int) = (ring[i + axis] - limit) * side >= 0
        if ((ring.indices step 2).all { isIn(it) }) return ring
        val points = Points()
        var a = ring.size - 2
        for (b in ring.indices step 2) {
            if (isIn(a) != isIn(b)) {
                val t = (limit - ring[a + axis]) / (ring[b + axis] - ring[a + axis])
                val other = ring[a + 1 - axis] + t * (ring[b + 1 - axis] - ring[a + 1 - axis])
                if (axis == 0) points.add(limit, other) else points.add(other, limit)
            }
            if (isIn(b)) points.add(ring[b], ring[b + 1])
            a = b
        }
        return points.toArray()
    }

    private fun projected(ring: DoubleArray): DoubleArray? {
        val points = Points()
        walk(ring, closed = true) { x, y -> if (projection.projectFromCenter(x, y, out)) points.add(out[0], out[1]) }
        return points.toArray().takeIf { it.size >= 6 && abs(area(it)) > 1e-14 }
    }

    // ---- Globes ----

    private fun onGlobe(rings: List<Unrolled>): List<List<DoubleArray>> {
        // A ring around the far side turns inside out on the map: what it holds is outside of its curve.
        val turned = rings.map { it.points.size >= 6 && holdsFarSide(it.closed()) }
        // Such a ring that stays behind the horizon holds nothing that shows.
        if (turned[0] && !isAnyShown(rings[0].path)) return emptyList()
        val curves = rings.map { if (it.points.size < 6) null else onDisc(it.path, closed = it.turns == 0) }
        val holes = (1 until rings.size).filter { !turned[it] }.mapNotNull { curves[it] }
        if (!turned[0]) return curves[0]?.let { listOf(listOf(it) + holes) } ?: emptyList()
        val farHole = (1 until rings.size).firstOrNull { turned[it] }
        val outline = if (farHole != null) curves[farHole] ?: return emptyList() else rim()
        return listOf(listOf(outline) + listOfNotNull(curves[0]) + holes)
    }

    private fun holdsFarSide(ring: DoubleArray): Boolean {
        // A little off the pole, where every longitude is the same place.
        val lat = (-projection.centerLatitude).coerceIn(-90 + 1e-7, 90 - 1e-7)
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (i in ring.indices step 2) { lo = minOf(lo, ring[i]); hi = maxOf(hi, ring[i]) }
        return (floor((lo - 180) / 360).toInt()..ceil((hi - 180) / 360).toInt()).any {
            // A ring that only touches the far side does not hold it, as for the two ends of a band around the globe.
            holds(ring, 180.0 + 360 * it - 1e-7, lat) && holds(ring, 180.0 + 360 * it + 1e-7, lat)
        }
    }

    private fun isAnyShown(ring: DoubleArray): Boolean {
        var isShown = false
        walk(ring, closed = false) { x, y -> polarOf(x, y); if (polar[0] <= projection.horizon!!) isShown = true }
        return isShown
    }

    private fun rim(): DoubleArray {
        val points = Points()
        for (k in 0 until 180) { projection.rim(k * PI / 90, out); points.add(out[0], out[1]) }
        return points.toArray()
    }

    /**
     * The curve of a ring on the disc of the globe. A point behind the horizon moves to the rim in its own direction, which
     * leaves the inside of the disc as it is. Null when nothing shows.
     */
    private fun onDisc(ring: DoubleArray, closed: Boolean): DoubleArray? {
        val horizon = projection.horizon!!
        val points = Points()
        var isAnyIn = false
        var turn = 0.0
        var ax = ring[if (closed) ring.size - 2 else 0]
        var ay = ring[if (closed) ring.size - 1 else 1]
        fun along(x0: Double, y0: Double, x1: Double, y1: Double, depth: Int) {
            polarOf(x0, y0)
            val from = polar[1]
            polarOf(x1, y1)
            val d = turnBetween(from, polar[1])
            // Close to the point opposite the center the direction turns fast, so smaller steps find the right way around.
            if (abs(d) > PI / 4 && depth < 30) {
                along(x0, y0, (x0 + x1) / 2, (y0 + y1) / 2, depth + 1)
                along((x0 + x1) / 2, (y0 + y1) / 2, x1, y1, depth + 1)
                return
            }
            turn += d
            val n = maxOf(1, ceil(abs(d) / (PI / 90)).toInt())
            for (k in 1..n) { projection.rim(from + d * k / n, out); points.add(out[0], out[1]) }
        }
        polarOf(ax, ay)
        var wasIn = polar[0] <= horizon
        walkGlobe(ring, closed) { x, y ->
            polarOf(x, y)
            val isIn = polar[0] <= horizon
            if (isIn != wasIn) {
                val t = crossing(ax, ay, x, y, wasIn, horizon)
                val cx = ax + t * (x - ax)
                val cy = ay + t * (y - ay)
                if (wasIn) {
                    polarOf(cx, cy)
                    projection.rim(polar[1], out)
                    points.add(out[0], out[1])
                    along(cx, cy, x, y, 0)
                } else {
                    along(ax, ay, cx, cy, 0)
                }
            } else if (!isIn) {
                along(ax, ay, x, y, 0)
            }
            if (isIn && projection.projectFromCenter(x, y, out)) { points.add(out[0], out[1]); isAnyIn = true }
            ax = x; ay = y; wasIn = isIn
        }
        // A ring behind the horizon shows only when it goes around the whole globe that shows.
        return points.toArray().takeIf { it.size >= 6 && (isAnyIn || abs(turn) > PI) }
    }

    // How far along the way from a to b the horizon is, from 0 to 1.
    private fun crossing(ax: Double, ay: Double, bx: Double, by: Double, isInAtA: Boolean, horizon: Double): Double {
        var lo = 0.0
        var hi = 1.0
        repeat(40) {
            val mid = (lo + hi) / 2
            polarOf(ax + mid * (bx - ax), ay + mid * (by - ay))
            if ((polar[0] <= horizon) == isInAtA) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    // Writes the angle from the center of the map and the direction, clockwise from north, into polar.
    private fun polarOf(x: Double, y: Double) {
        val lambda = x * Projection.RAD
        val phi = y * Projection.RAD
        val phi0 = projection.centerLatitude * Projection.RAD
        val east = cos(phi) * sin(lambda)
        val north = cos(phi0) * sin(phi) - sin(phi0) * cos(phi) * cos(lambda)
        polar[0] = atan2(hypot(east, north), sin(phi0) * sin(phi) + cos(phi0) * cos(phi) * cos(lambda))
        polar[1] = atan2(east, north)
    }

    private fun turnBetween(from: Double, to: Double): Double = (to - from).let { if (it > PI) it - 2 * PI else if (it < -PI) it + 2 * PI else it }

    // ---- Lines ----

    /** The pieces of a line of longitude, latitude pairs on the map, as x, y pairs. */
    fun line(line: DoubleArray): List<DoubleArray> {
        if (line.size < 4) return emptyList()
        val x = line.copyOf()
        x[0] = Projection.wrap(line[0] - projection.centerLongitude)
        for (i in 1 until line.size / 2) x[2 * i] = x[2 * i - 2] + step(line, i - 1, i)
        val pieces = ArrayList<DoubleArray>()
        var points = Points()
        fun cut() {
            if (points.size >= 4) pieces += points.toArray()
            points = Points()
        }
        fun add(px: Double, py: Double) {
            if (projection.projectFromCenter(px, py, out)) points.add(out[0], out[1])
        }
        fun shows(px: Double, py: Double): Boolean {
            if (py !in projection.latitudes) return false
            val horizon = projection.horizon ?: return true
            polarOf(px, py)
            return polar[0] <= horizon
        }
        var base = 0.0
        var ax = x[0]
        var ay = x[1]
        var wasIn = shows(ax, ay)
        if (wasIn) add(ax, ay)
        walkGlobe(x, closed = false) { bx, by ->
            val isIn = shows(bx, by)
            if (isIn != wasIn) {
                var lo = 0.0
                var hi = 1.0
                repeat(40) { val m = (lo + hi) / 2; if (shows(ax + m * (bx - ax), ay + m * (by - ay)) == wasIn) lo = m else hi = m }
                // The side of the crossing that shows.
                val t = if (wasIn) lo else hi
                val cx = ax + t * (bx - ax) - base
                if (abs(cx) <= 180) add(cx, ay + t * (by - ay))
                if (wasIn) cut()
            }
            val side = if (bx - base > 180) 1 else if (bx - base < -180) -1 else 0
            if (side != 0) {
                if (projection.horizon == null && isIn && wasIn) {
                    val edge = base + 180 * side
                    val cy = ay + (edge - ax) / (bx - ax) * (by - ay)
                    add(180.0 * side, cy)
                    cut()
                    add(-180.0 * side, cy)
                }
                base += 360 * side
            }
            if (isIn) add(bx - base, by)
            ax = bx; ay = by; wasIn = isIn
        }
        cut()
        return pieces
    }

    // As walk, with small steps close to the point opposite the center of a globe. The map pulls that point apart into its rim.
    private fun walkGlobe(points: DoubleArray, closed: Boolean, visit: (Double, Double) -> Unit) {
        if ((projection.horizon ?: 0.0) < NEAR_FAR_SIDE) return walk(points, closed, visit)
        fun go(x0: Double, y0: Double, x1: Double, y1: Double, depth: Int) {
            polarOf(x0, y0)
            val angle = polar[0]
            val direction = polar[1]
            polarOf(x1, y1)
            if (depth < 14 && maxOf(angle, polar[0]) > NEAR_FAR_SIDE && abs(turnBetween(direction, polar[1])) > PI / 36) {
                go(x0, y0, (x0 + x1) / 2, (y0 + y1) / 2, depth + 1)
                go((x0 + x1) / 2, (y0 + y1) / 2, x1, y1, depth + 1)
            } else {
                visit(x1, y1)
            }
        }
        var ax = points[if (closed) points.size - 2 else 0]
        var ay = points[if (closed) points.size - 1 else 1]
        walk(points, closed) { x, y ->
            go(ax, ay, x, y, 0)
            ax = x
            ay = y
        }
    }

    // Visits every point after the first one, with steps of 2 degrees at most, so a long edge bends with the map. A closed ring
    // ends at its first point.
    private inline fun walk(points: DoubleArray, closed: Boolean, visit: (Double, Double) -> Unit) {
        var a = if (closed) points.size - 2 else 0
        for (b in (if (closed) 0 else 2) until points.size step 2) {
            val dx = points[b] - points[a]
            val dy = points[b + 1] - points[a + 1]
            val n = maxOf(1, ceil(maxOf(abs(dx), abs(dy)) / 2).toInt())
            for (k in 1 until n) visit(points[a] + dx * k / n, points[a + 1] + dy * k / n)
            visit(points[b], points[b + 1])
            a = b
        }
    }

    private fun holds(ring: DoubleArray, x: Double, y: Double): Boolean {
        var inside = false
        var a = ring.size - 2
        for (b in ring.indices step 2) {
            if ((ring[a + 1] > y) != (ring[b + 1] > y) && x < (ring[b] - ring[a]) * (y - ring[a + 1]) / (ring[b + 1] - ring[a + 1]) + ring[a]) inside = !inside
            a = b
        }
        return inside
    }

    private fun area(ring: DoubleArray): Double {
        var sum = 0.0
        var a = ring.size - 2
        for (b in ring.indices step 2) { sum += ring[a] * ring[b + 1] - ring[b] * ring[a + 1]; a = b }
        return sum / 2
    }

    private companion object {
        /** The angle from the center, in radians, where the far side of a globe begins to stretch a lot. */
        const val NEAR_FAR_SIDE = 2.5
    }

    /** A growing list of x, y pairs. */
    private class Points {
        private var data = DoubleArray(32)
        var size = 0
            private set

        fun add(x: Double, y: Double) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = x
            data[size++] = y
        }

        fun toArray(): DoubleArray = data.copyOf(size)
    }
}
