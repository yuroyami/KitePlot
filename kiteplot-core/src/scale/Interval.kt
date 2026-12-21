/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import kotlin.math.max
import kotlin.math.min

/** A closed range of values from [start] to [end]. [end] may be below [start], for a reversed axis. */
public class Interval(public val start: Double, public val end: Double) {
    /** The smaller end. */
    public val low: Double get() = min(start, end)

    /** The larger end. */
    public val high: Double get() = max(start, end)

    /** `end - start`. Negative for a reversed interval. */
    public val span: Double get() = end - start

    /** True when [value] lies between the two ends. */
    public operator fun contains(value: Double): Boolean = value in low..high

    /** The same interval with [start] at or below [end]. */
    public fun normalized(): Interval = if (start <= end) this else Interval(end, start)

    /** The same interval with the ends swapped. */
    public fun reversed(): Interval = Interval(end, start)

    override fun equals(other: Any?): Boolean = other is Interval && other.start == start && other.end == end
    override fun hashCode(): Int = start.hashCode() * 31 + end.hashCode()
    override fun toString(): String = "[$start, $end]"
}
