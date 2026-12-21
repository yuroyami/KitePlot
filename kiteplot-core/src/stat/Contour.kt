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
