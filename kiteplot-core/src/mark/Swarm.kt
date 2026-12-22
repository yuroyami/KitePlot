/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import kotlin.math.sqrt

/** Places equal circles side by side so that none overlap, as in a beeswarm. */
internal object Swarm {
    // Two circles that touch within this distance count as apart, so rounding does not push a circle away.
    private const val SLACK = 1e-7

    /**
     * How far each circle of diameter [size] moves sideways. [along] holds their sorted places on the value axis.
     * Each circle takes the free spot nearest the center, next to the circles before it.
     */
    fun offsets(along: DoubleArray, size: Double): DoubleArray {
        val out = DoubleArray(along.size)
        var starts = DoubleArray(16)
        var ends = DoubleArray(16)
        var from = 0
        for (k in along.indices) {
            while (from < k && along[k] - along[from] >= size) from++
            val near = k - from
            if (near > starts.size) { starts = DoubleArray(near * 2); ends = DoubleArray(near * 2) }
            // Each circle that is near on the value axis blocks an interval sideways.
            for (j in from until k) {
                val d = along[k] - along[j]
                val reach = sqrt(size * size - d * d)
                starts[j - from] = out[j] - reach
                ends[j - from] = out[j] + reach
            }
            out[k] = nearestFree(starts, ends, near)
        }
        return out
    }

    // The free spot nearest zero. With both ends sorted, the first m intervals are closed before the next one opens
    // exactly when the m-th end lies before the next start.
    private fun nearestFree(starts: DoubleArray, ends: DoubleArray, n: Int): Double {
        starts.sort(0, n)
        ends.sort(0, n)
        var open = 0
        for (m in 1..n) {
            if (m < n && ends[m - 1] > starts[m] + SLACK) continue
            val lo = starts[open]
            val hi = ends[m - 1]
            if (lo < -SLACK && hi > SLACK) return if (hi <= -lo + SLACK) hi else lo
            open = m
        }
        return 0.0
    }
}
