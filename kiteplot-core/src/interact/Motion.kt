/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

import kotlin.math.abs

/** Timing for data change animations. */
public object Motion {
    /** The length of a data change animation. */
    public const val DURATION_MILLIS: Int = 300

    /** The longest a staggered animation runs, all marks included. */
    public const val MAX_STAGGER_MILLIS: Int = 600

    /**
     * The fast-out, slow-in curve, `cubic-bezier(0.4, 0, 0.2, 1)`: the eased progress at linear progress [t].
     */
    public fun fastOutSlowIn(t: Double): Double = cubicBezier(0.4, 0.0, 0.2, 1.0, t.coerceIn(0.0, 1.0))

    // Solves x(s) = t with Newton steps, then bisection when the slope is too flat, and returns y(s).
    private fun cubicBezier(x1: Double, y1: Double, x2: Double, y2: Double, t: Double): Double {
        fun bez(p1: Double, p2: Double, s: Double): Double = 3 * (1 - s) * (1 - s) * s * p1 + 3 * (1 - s) * s * s * p2 + s * s * s
        fun slope(p1: Double, p2: Double, s: Double): Double = 3 * (1 - s) * (1 - s) * p1 + 6 * (1 - s) * s * (p2 - p1) + 3 * s * s * (1 - p2)
        var s = t
        repeat(8) {
            val err = bez(x1, x2, s) - t
            if (abs(err) < 1e-7) return bez(y1, y2, s)
            val d = slope(x1, x2, s)
            if (abs(d) < 1e-6) return@repeat
            s -= err / d
        }
        var lo = 0.0
        var hi = 1.0
        s = t
        repeat(40) {
            val x = bez(x1, x2, s)
            if (abs(x - t) < 1e-7) return bez(y1, y2, s)
            if (x < t) lo = s else hi = s
            s = (lo + hi) / 2
        }
        return bez(y1, y2, s)
    }
}
