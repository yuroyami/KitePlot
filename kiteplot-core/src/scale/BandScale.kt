/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import kotlin.math.floor
import kotlin.math.max

/**
 * Splits the range 0 to 1 into one band for each of [levels], for bars and other category marks.
 *
 * [paddingInner] is the gap between bands as a fraction of a step. [paddingOuter] is the space before the first
 * band and after the last, in steps. [align] places the bands in the leftover space: 0 at the start, 1 at the end.
 */
public class BandScale(
    public val levels: List<String>,
    public val paddingInner: Double = 0.1,
    public val paddingOuter: Double = 0.1,
    public val align: Double = 0.5,
) {
    init {
        require(paddingInner in 0.0..1.0) { "paddingInner must be from 0 to 1, got $paddingInner" }
        require(paddingOuter >= 0.0) { "paddingOuter must be zero or more, got $paddingOuter" }
        require(align in 0.0..1.0) { "align must be from 0 to 1, got $align" }
    }

    private val n = levels.size
    private val index: Map<String, Int> = levels.withIndex().associate { it.value to it.index }

    /** The distance from the start of one band to the start of the next. */
    public val step: Double = 1.0 / max(1.0, n - paddingInner + paddingOuter * 2)

    /** The width of each band. */
    public val bandwidth: Double = step * (1.0 - paddingInner)

    private val first: Double = (1.0 - step * (n - paddingInner)) * align

    /** The start of the band at [levelIndex]. */
    public fun start(levelIndex: Int): Double = first + step * levelIndex

    /** The center of the band at [levelIndex]. */
    public fun center(levelIndex: Int): Double = start(levelIndex) + bandwidth / 2

    /** The start of the band of [level], or NaN when the level is unknown. */
    public fun start(level: String): Double = index[level]?.let { start(it) } ?: Double.NaN

    /** The index of the band that holds [position], or the nearest band. -1 when there are no levels. */
    public fun invert(position: Double): Int {
        if (n == 0) return -1
        val k = (position - first) / step
        // Points have no width, so the nearest point wins. Bands own the space up to the next band.
        val i = (if (bandwidth == 0.0) floor(k + 0.5) else floor(k)).toInt()
        return i.coerceIn(0, n - 1)
    }

    public companion object {
        /** A scale of points with no width, as the band scale with full inner padding. */
        public fun points(levels: List<String>, padding: Double = 0.5): BandScale =
            BandScale(levels, paddingInner = 1.0, paddingOuter = padding)
    }
}
