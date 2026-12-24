/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.lod

import io.github.yuroyami.kiteplot.pipeline.Steps

/**
 * A min and max pyramid over [values]: it finds the smallest value, the largest value and the first NaN of any
 * index range in about `fanout × levels` steps instead of one step per value.
 *
 * Level 0 has one entry per block of [BLOCK] values. Each next level has one entry per [FANOUT] entries below it.
 * The extra memory is about 3% of the values.
 */
public class MinMaxIndex private constructor(private val values: DoubleArray, @Suppress("UNUSED_PARAMETER") empty: Unit) {
    public constructor(values: DoubleArray) : this(values, Unit) {
        Steps.now { fill(it) }
    }

    private val blockSizes = ArrayList<Int>()
    private val minAt = ArrayList<IntArray>()
    private val maxAt = ArrayList<IntArray>()
    private val nanAt = ArrayList<IntArray>()

    private suspend fun fill(steps: Steps) {
        var size = BLOCK
        var count = (values.size + size - 1) / size
        while (count >= 1 && size <= values.size) {
            val mins = IntArray(count) { -1 }
            val maxs = IntArray(count) { -1 }
            val nans = IntArray(count) { -1 }
            val level = blockSizes.size
            // A step of the lowest level holds 64 values, so it counts as many blocks.
            for (b in 0 until count) {
                if (level == 0 && b % (Steps.CHUNK / BLOCK) == 0) steps.next()
                if (level == 0) {
                    val end = minOf(values.size, (b + 1) * size)
                    for (i in b * size until end) take(i, i, i, b, mins, maxs, nans)
                } else {
                    val below = level - 1
                    val first = b * FANOUT
                    val last = minOf(minAt[below].size, first + FANOUT)
                    for (c in first until last) take(minAt[below][c], maxAt[below][c], nanAt[below][c], b, mins, maxs, nans)
                }
            }
            blockSizes += size
            minAt += mins
            maxAt += maxs
            nanAt += nans
            if (count == 1) break
            size *= FANOUT
            count = (count + FANOUT - 1) / FANOUT
        }
    }

    private fun take(min: Int, max: Int, nan: Int, slot: Int, mins: IntArray, maxs: IntArray, nans: IntArray) {
        if (nan >= 0 && values[nan].isNaN() && nans[slot] < 0) nans[slot] = nan
        if (min >= 0 && !values[min].isNaN() && (mins[slot] < 0 || values[min] < values[mins[slot]])) mins[slot] = min
        if (max >= 0 && !values[max].isNaN() && (maxs[slot] < 0 || values[max] > values[maxs[slot]])) maxs[slot] = max
    }

    /**
     * Writes into [out] the index of the smallest value, of the largest value and of the first NaN in
     * [from] until [to]. An index is -1 when there is none.
     */
    public fun query(from: Int, to: Int, out: IntArray) {
        var mn = -1
        var mx = -1
        var nan = -1
        var i = from
        while (i < to) {
            var level = blockSizes.size - 1
            while (level >= 0 && (i % blockSizes[level] != 0 || i + blockSizes[level] > to)) level--
            if (level < 0) {
                val v = values[i]
                if (v.isNaN()) { if (nan < 0) nan = i } else {
                    if (mn < 0 || v < values[mn]) mn = i
                    if (mx < 0 || v > values[mx]) mx = i
                }
                i++
            } else {
                val b = i / blockSizes[level]
                val bn = nanAt[level][b]
                val bmin = minAt[level][b]
                val bmax = maxAt[level][b]
                if (bn >= 0 && nan < 0) nan = bn
                if (bmin >= 0 && (mn < 0 || values[bmin] < values[mn])) mn = bmin
                if (bmax >= 0 && (mx < 0 || values[bmax] > values[mx])) mx = bmax
                i += blockSizes[level]
            }
        }
        out[0] = mn
        out[1] = mx
        out[2] = nan
    }

    public companion object {
        public const val BLOCK: Int = 64
        public const val FANOUT: Int = 16

        /** The index over [values], with a chance to pause after each of [steps]. */
        internal suspend fun of(values: DoubleArray, steps: Steps): MinMaxIndex = MinMaxIndex(values, Unit).also { it.fill(steps) }
    }
}
