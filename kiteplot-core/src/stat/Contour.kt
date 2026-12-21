/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.stat

import io.github.yuroyami.kiteplot.ValueGrid

/** Contour lines of a [ValueGrid], found by marching squares. */
public object Contours {
    /**
     * The lines where the grid crosses [level]. Each line is a list of x, y pairs in grid units: the value at
     * column c and row r sits at (c, r). A line that closes on itself repeats its first point at the end.
     * Cells with a NaN corner have no line. At a saddle, the mean of the four corners picks the connection.
     */
    public fun lines(grid: ValueGrid, level: Double): List<DoubleArray> {
        val cols = grid.columns
        val rows = grid.rows
        // Segments as pairs of edge ids. Edge 2k is the edge from point k to its right, 2k + 1 to the point above.
        val segA = ArrayList<Int>()
        val segB = ArrayList<Int>()
        for (r in 0 until rows - 1) for (c in 0 until cols - 1) {
            val a = grid[c, r].toDouble()
            val b = grid[c + 1, r].toDouble()
            val cc = grid[c + 1, r + 1].toDouble()
            val d = grid[c, r + 1].toDouble()
            if (a.isNaN() || b.isNaN() || cc.isNaN() || d.isNaN()) continue
            val case = (if (a >= level) 1 else 0) or (if (b >= level) 2 else 0) or (if (cc >= level) 4 else 0) or (if (d >= level) 8 else 0)
            if (case == 0 || case == 15) continue
            val bottom = 2 * (r * cols + c)
            val top = 2 * ((r + 1) * cols + c)
            val left = 2 * (r * cols + c) + 1
            val right = 2 * (r * cols + c + 1) + 1
            fun seg(e1: Int, e2: Int) { segA += e1; segB += e2 }
            val highCenter = (a + b + cc + d) / 4 >= level
            when (case) {
                1, 14 -> seg(left, bottom)
                2, 13 -> seg(bottom, right)
                3, 12 -> seg(left, right)
                4, 11 -> seg(right, top)
                6, 9 -> seg(bottom, top)
                7, 8 -> seg(left, top)
                5 -> if (highCenter) { seg(bottom, right); seg(top, left) } else { seg(left, bottom); seg(right, top) }
                10 -> if (highCenter) { seg(left, bottom); seg(right, top) } else { seg(bottom, right); seg(top, left) }
            }
        }
        return chain(grid, level, segA, segB)
    }

    /**
     * The filled bands between consecutive [levels], as triangles in grid units: x, y pairs, three points per
     * triangle. Band i runs from levels[i] to levels[i + 1]. Each cell splits into four triangles around its
     * center, which takes the mean of the corners, so the fill follows the same linear surface in every band.
     */
    public fun bands(grid: ValueGrid, levels: DoubleArray): List<DoubleArray> {
        val out = List(maxOf(0, levels.size - 1)) { ArrayList<Double>() }
        val px = DoubleArray(3); val py = DoubleArray(3); val pv = DoubleArray(3)
        for (r in 0 until grid.rows - 1) for (c in 0 until grid.columns - 1) {
            val cx = doubleArrayOf(c.toDouble(), c + 1.0, c + 1.0, c.toDouble())
            val cy = doubleArrayOf(r.toDouble(), r.toDouble(), r + 1.0, r + 1.0)
            val cv = doubleArrayOf(grid[c, r].toDouble(), grid[c + 1, r].toDouble(), grid[c + 1, r + 1].toDouble(), grid[c, r + 1].toDouble())
            if (cv.any { it.isNaN() }) continue
            val mid = cv.average()
            for (t in 0 until 4) {
                val n = (t + 1) % 4
                px[0] = cx[t]; py[0] = cy[t]; pv[0] = cv[t]
                px[1] = cx[n]; py[1] = cy[n]; pv[1] = cv[n]
                px[2] = c + 0.5; py[2] = r + 0.5; pv[2] = mid
                val lo = minOf(pv[0], pv[1], pv[2]); val hi = maxOf(pv[0], pv[1], pv[2])
                for (b in 0 until levels.size - 1) {
                    if (levels[b + 1] < lo || levels[b] > hi) continue
                    clipBand(px, py, pv, levels[b], levels[b + 1], out[b])
                }
            }
        }
        return out.map { it.toDoubleArray() }
    }

    // Clips one triangle to lo <= v <= hi and writes the result as a fan of triangles.
    private fun clipBand(x: DoubleArray, y: DoubleArray, v: DoubleArray, lo: Double, hi: Double, out: MutableList<Double>) {
        var poly = List(3) { Triple(x[it], y[it], v[it]) }
        poly = clip(poly) { it - lo }
        if (poly.size < 3) return
        poly = clip(poly) { hi - it }
        if (poly.size < 3) return
        for (k in 1 until poly.size - 1) for (p in intArrayOf(0, k, k + 1)) { out += poly[p].first; out += poly[p].second }
    }

    // Keeps the part of a polygon where side(v) >= 0. The cut runs where v crosses the edge value.
    private fun clip(poly: List<Triple<Double, Double, Double>>, side: (Double) -> Double): List<Triple<Double, Double, Double>> {
        val out = ArrayList<Triple<Double, Double, Double>>(poly.size + 2)
        for (k in poly.indices) {
            val a = poly[k]; val b = poly[(k + 1) % poly.size]
            val sa = side(a.third); val sb = side(b.third)
            if (sa >= 0) out += a
            if ((sa >= 0) != (sb >= 0)) {
                val t = sa / (sa - sb)
                out += Triple(a.first + (b.first - a.first) * t, a.second + (b.second - a.second) * t, a.third + (b.third - a.third) * t)
            }
        }
        return out
    }

    // Joins segments that share an edge into lines. An edge is shared by at most two segments.
    private fun chain(grid: ValueGrid, level: Double, segA: List<Int>, segB: List<Int>): List<DoubleArray> {
        val n = segA.size
        val first = HashMap<Int, Int>(n * 2)
        val second = HashMap<Int, Int>()
        for (s in 0 until n) for (e in intArrayOf(segA[s], segB[s])) if (e in first) second[e] = s else first[e] = s
        fun other(e: Int, s: Int): Int? = if (first[e] == s) second[e] else first[e]
        val used = BooleanArray(n)
        val out = ArrayList<DoubleArray>()
        for (start in 0 until n) {
            if (used[start]) continue
            used[start] = true
            val edges = ArrayDeque<Int>()
            edges.addLast(segA[start]); edges.addLast(segB[start])
            // Forward from the second edge, then backward from the first.
            var s = start
            var e = segB[start]
            while (true) {
                val next = other(e, s) ?: break
                // Back at the start: a closed line already ends on its first edge.
                if (used[next]) break
                used[next] = true
                e = if (segA[next] == e) segB[next] else segA[next]
                edges.addLast(e); s = next
            }
            if (edges.first() != edges.last() || edges.size < 3) {
                s = start
                e = segA[start]
                while (true) {
                    val next = other(e, s) ?: break
                    if (used[next]) break
                    used[next] = true
                    e = if (segA[next] == e) segB[next] else segA[next]
                    edges.addFirst(e); s = next
                }
            }
            val pts = DoubleArray(edges.size * 2)
            for ((k, edge) in edges.withIndex()) point(grid, level, edge, pts, k * 2)
            out += pts
        }
        return out
    }

    // The point where [level] crosses [edge], by linear interpolation between its two grid values.
    private fun point(grid: ValueGrid, level: Double, edge: Int, out: DoubleArray, at: Int) {
        val p = edge / 2
        val c = p % grid.columns
        val r = p / grid.columns
        val up = edge % 2 == 1
        val v0 = grid[c, r].toDouble()
        val v1 = if (up) grid[c, r + 1].toDouble() else grid[c + 1, r].toDouble()
        val t = if (v1 == v0) 0.5 else (level - v0) / (v1 - v0)
        out[at] = if (up) c.toDouble() else c + t
        out[at + 1] = if (up) r + t else r.toDouble()
    }
}
