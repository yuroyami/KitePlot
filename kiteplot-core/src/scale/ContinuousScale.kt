/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

/**
 * Maps a continuous [domain] to the range 0 to 1 through a [transform].
 *
 * A value outside the domain maps outside 0 to 1. A value the transform does not accept maps to NaN.
 * Zoom and pan make a new scale with [withDomain]. The data domain of the plot does not change.
 */
public class ContinuousScale(
    public val transform: ScaleTransform,
    public val domain: Interval,
) {
    private val t0 = transform.forward(domain.start)
    private val t1 = transform.forward(domain.end)

    init {
        require(!t0.isNaN() && !t1.isNaN()) { "the domain $domain is outside what the transform ${transform.name} accepts" }
        require(t0 != t1) { "the domain $domain is empty after the transform ${transform.name}" }
    }

    /** Maps [value] to the range 0 to 1. */
    public fun map(value: Double): Double = (transform.forward(value) - t0) / (t1 - t0)

    /** Maps a position in the range 0 to 1 back to a data value. */
    public fun invert(position: Double): Double = transform.inverse(t0 + position * (t1 - t0))

    /**
     * The scale cut to the positions from [from] to [to]. The window keeps a width that Double can resolve, so a
     * deep zoom stops instead of failing.
     */
    internal fun window(from: Double, to: Double): ContinuousScale {
        val a = t0 + from * (t1 - t0)
        val b = t0 + to * (t1 - t0)
        val least = 1e-12 * maxOf(kotlin.math.abs(a), kotlin.math.abs(b), Double.MIN_VALUE)
        if (kotlin.math.abs(b - a) >= least) return ContinuousScale(transform, Interval(transform.inverse(a), transform.inverse(b)))
        val half = if (t1 >= t0) least else -least
        return ContinuousScale(transform, Interval(transform.inverse((a + b) / 2 - half), transform.inverse((a + b) / 2 + half)))
    }

    /** The same scale with a new domain, for example after a zoom. */
    public fun withDomain(domain: Interval): ContinuousScale = ContinuousScale(transform, domain)

    /**
     * The scale after a zoom by [factor] around the position [focus] in the range 0 to 1. A factor above 1
     * zooms in. The zoom works in transformed space, so a log axis zooms by decades.
     */
    public fun zoomed(factor: Double, focus: Double = 0.5): ContinuousScale {
        require(factor > 0.0 && factor.isFinite()) { "a zoom factor must be positive and finite, got $factor" }
        val center = t0 + focus * (t1 - t0)
        val a = center + (t0 - center) / factor
        val b = center + (t1 - center) / factor
        return ContinuousScale(transform, Interval(transform.inverse(a), transform.inverse(b)))
    }

    /** The scale moved by [delta] in the range 0 to 1. A positive delta shows larger values. */
    public fun panned(delta: Double): ContinuousScale {
        val d = delta * (t1 - t0)
        return ContinuousScale(transform, Interval(transform.inverse(t0 + d), transform.inverse(t1 + d)))
    }

    override fun equals(other: Any?): Boolean = other is ContinuousScale && other.transform == transform && other.domain == domain
    override fun hashCode(): Int = transform.hashCode() * 31 + domain.hashCode()
    override fun toString(): String = "ContinuousScale(${transform.name}, $domain)"
}
