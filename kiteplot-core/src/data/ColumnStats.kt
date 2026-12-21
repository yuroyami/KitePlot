/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.data

import kotlin.math.abs
import kotlin.math.max

/**
 * Facts about the values of a [NumericColumn].
 *
 * The extent counts finite values only. A sorted column lets the plot use binary search for culling and hit
 * tests. A uniform step lets it store x as `first + i * step`.
 */
public class ColumnStats private constructor(
    /** The smallest finite value, or NaN when there is none. */
    public val min: Double,
    /** The largest finite value, or NaN when there is none. */
    public val max: Double,
    /** The number of finite values. */
    public val finiteCount: Int,
    /** The number of missing values (NaN, null or invalid). */
    public val missingCount: Int,
    /** The number of infinite values. */
    public val infiniteCount: Int,
    /** True when the values that are not missing never decrease. */
    public val isSorted: Boolean,
    /** The step between rows when every step is the same and no row is missing, or null. */
    public val uniformStep: Double?,
) {
    /** True when there is at least one finite value. */
    public val hasExtent: Boolean get() = finiteCount > 0

    override fun toString(): String =
        "ColumnStats(min=$min, max=$max, finite=$finiteCount, missing=$missingCount, " +
            "infinite=$infiniteCount, sorted=$isSorted, step=$uniformStep)"

    internal companion object {
        fun of(column: NumericColumn): ColumnStats {
            var min = Double.POSITIVE_INFINITY
            var max = Double.NEGATIVE_INFINITY
            var finite = 0
            var missing = 0
            var infinite = 0
            var sorted = true
            var previous = Double.NaN
            for (i in 0 until column.size) {
                val v = column.getDouble(i)
                when {
                    v.isNaN() -> { missing++; continue }
                    v.isInfinite() -> infinite++
                    else -> {
                        finite++
                        if (v < min) min = v
                        if (v > max) max = v
                    }
                }
                if (!previous.isNaN() && v < previous) sorted = false
                previous = v
            }
            return ColumnStats(
                min = if (finite == 0) Double.NaN else min,
                max = if (finite == 0) Double.NaN else max,
                finiteCount = finite,
                missingCount = missing,
                infiniteCount = infinite,
                isSorted = sorted,
                uniformStep = if (missing == 0 && infinite == 0 && column.size >= 2) uniformStep(column) else null,
            )
        }

        private fun uniformStep(column: NumericColumn): Double? {
            val first = column.getDouble(0)
            val step = column.getDouble(1) - first
            if (step == 0.0) return null
            val n = column.size
            // Compare each value with first + i * step, so error never adds up along the column.
            val tolerance = 1e-9 * max(abs(step), abs(first) * 1e-6)
            for (i in 2 until n) {
                if (abs(column.getDouble(i) - (first + i * step)) > tolerance) return null
            }
            return step
        }
    }
}
