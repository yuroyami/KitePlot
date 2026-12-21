/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.data.NumericColumn
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** How a scale turns the extent of its data into a domain. */
public class DomainPolicy(
    /** Extends the domain so it contains zero. Bars and areas use it, so their length starts at zero. */
    public val includeZero: Boolean = false,
    /** Adds this fraction of the span on each side, in transformed space. Lines and points use 0.05. */
    public val padding: Double = 0.0,
    /** Extends the domain to round values: a 1, 2 or 5 step on a linear scale, a whole decade on a log scale. */
    public val nice: Boolean = false,
) {
    init {
        require(padding >= 0.0 && padding.isFinite()) { "padding must be zero or more, got $padding" }
    }

    public companion object {
        /** For lines and points: 5% padding, no forced zero. */
        public val Points: DomainPolicy = DomainPolicy(padding = 0.05)

        /** For bars and areas: includes zero and extends to round values. */
        public val Bars: DomainPolicy = DomainPolicy(includeZero = true, nice = true)
    }
}

/** The domain a [DomainBuilder] found, and how many values it could not show. */
public class DomainResult(
    public val domain: Interval,
    /** Values the transform did not accept, for example zero or less on a log scale. */
    public val rejectedCount: Int,
    /** Missing and infinite values. */
    public val missingCount: Int,
)

/**
 * Collects the values of every layer that shares a scale and builds its domain.
 *
 * Degenerate data always gives a usable domain: no values give 0 to 1 (1 to 10 on a log scale), and one
 * distinct value v gives v plus or minus the larger of 1 and 10% of v.
 */
public class DomainBuilder(public val transform: ScaleTransform = ScaleTransform.Linear) {
    private var lowT = Double.POSITIVE_INFINITY
    private var highT = Double.NEGATIVE_INFINITY
    private var rejected = 0
    private var missing = 0

    /** Adds one value. */
    public fun add(value: Double) {
        if (value.isNaN() || value.isInfinite()) {
            missing++
            return
        }
        val t = transform.forward(value)
        if (t.isNaN() || t.isInfinite()) {
            rejected++
            return
        }
        if (t < lowT) lowT = t
        if (t > highT) highT = t
    }

    /** Adds every value of [column]. A linear transform reads the cached column extent and skips the scan. */
    public fun add(column: NumericColumn) {
        if (transform === ScaleTransform.Linear) {
            val s = column.stats
            missing += s.missingCount + s.infiniteCount
            if (s.hasExtent) {
                add(s.min)
                add(s.max)
            }
            return
        }
        for (i in 0 until column.size) add(column.getDouble(i))
    }

    /** Builds the domain with [policy]. */
    public fun build(policy: DomainPolicy = DomainPolicy()): DomainResult {
        var lo: Double
        var hi: Double
        if (lowT > highT) {
            lo = transform.forward(if (transform is LogTransform) 1.0 else 0.0)
            hi = transform.forward(if (transform is LogTransform) 10.0 else 1.0)
            if (lo.isNaN() || hi.isNaN()) {
                lo = transform.forward(0.25)
                hi = transform.forward(0.75)
            }
        } else {
            lo = lowT
            hi = highT
        }
        if (policy.includeZero) {
            val zero = transform.forward(0.0)
            if (!zero.isNaN()) {
                if (zero < lo) lo = zero
                if (zero > hi) hi = zero
            }
        }
        if (lo == hi) {
            val v = transform.inverse(lo)
            val d = max(1.0, abs(v) * 0.1)
            val a = transform.forward(v - d)
            val b = transform.forward(v + d)
            lo = if (a.isNaN()) lo - 1.0 else a
            hi = if (b.isNaN()) hi + 1.0 else b
        }
        if (policy.padding > 0.0) {
            val pad = (hi - lo) * policy.padding
            lo -= pad
            hi += pad
        }
        if (policy.nice) {
            if (transform is LogTransform) {
                lo = floor(lo)
                hi = ceil(hi)
            } else if (transform === ScaleTransform.Linear) {
                val step = niceStep(hi - lo, 5)
                lo = floor(lo / step) * step
                hi = ceil(hi / step) * step
            }
        }
        return DomainResult(Interval(transform.inverse(lo), transform.inverse(hi)), rejected, missing)
    }

    internal companion object {
        /** The 1, 2 or 5 times a power of ten that splits [span] into about [count] steps. */
        fun niceStep(span: Double, count: Int): Double {
            val raw = span / count
            val power = 10.0.pow(floor(log10(raw)))
            val error = raw / power
            return power * when {
                error >= 7.07 -> 10.0
                error >= 3.16 -> 5.0
                error >= 1.41 -> 2.0
                else -> 1.0
            }
        }
    }
}
