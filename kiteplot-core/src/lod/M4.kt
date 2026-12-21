/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.lod

/**
 * M4 reduction of a line with sorted x (Jugel and others, PVLDB 2014). For each pixel column it keeps the first,
 * the last, the lowest and the highest point. A line through these points covers the same pixels as the full
 * line at that width.
 */
public object M4 {
    /** Lines with more points than this are reduced. Smaller lines draw every point. */
    public const val THRESHOLD: Int = 50_000

    /**
     * The sorted row indices to draw. [x] gives the position of row i from 0 to 1 and must not decrease.
     *
     * The visible range from 0 to 1 is split into columns at `firstEdge + k × step`, so the columns can sit on
     * the pixel columns of the output. A row with a NaN y is kept as the first NaN of its column, so a gap in the
     * data stays a gap. One row on each side of the visible range is kept as well.
     */
    public fun select(count: Int, x: (Int) -> Double, index: MinMaxIndex, firstEdge: Double, step: Double): IntArray {
        require(step > 0.0) { "step must be positive, got $step" }
        if (count == 0) return IntArray(0)
        val out = IntArrayList()
        val q = IntArray(3)
        var start = firstAtOrAfter(count, x, 0.0)
        if (start > 0) out.add(start - 1)
        var k = if (firstEdge > 0.0) 0L else kotlin.math.floor(-firstEdge / step).toLong() + 1
        while (true) {
            val edge = firstEdge + k * step
            val last = edge >= 1.0
            val end = if (last) firstAfter(count, x, 1.0) else firstAtOrAfter(count, x, edge)
            if (end > start) {
                index.query(start, end, q)
                out.addSorted(start, q[0], q[1], q[2], end - 1)
            }
            start = end
            if (last) break
            k++
        }
        if (start < count) out.add(start)
        return out.toDistinctSorted()
    }

    // The first row with x >= target. Rows with a NaN x sort to the end.
    private fun firstAtOrAfter(count: Int, x: (Int) -> Double, target: Double): Int {
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val v = x(mid)
            if (v < target) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun firstAfter(count: Int, x: (Int) -> Double, target: Double): Int {
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val v = x(mid)
            if (v <= target) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private class IntArrayList {
        var data = IntArray(256)
        var size = 0

        fun add(v: Int) {
            if (v < 0) return
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }

        fun addSorted(a: Int, b: Int, c: Int, d: Int, e: Int) {
            val five = intArrayOf(a, b, c, d, e)
            five.sort()
            for (v in five) add(v)
        }

        fun toDistinctSorted(): IntArray {
            val arr = data.copyOf(size)
            arr.sort()
            var n = 0
            for (i in arr.indices) if (n == 0 || arr[i] != arr[n - 1]) arr[n++] = arr[i]
            return arr.copyOf(n)
        }
    }
}
