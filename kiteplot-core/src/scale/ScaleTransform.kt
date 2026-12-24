/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import io.github.yuroyami.kiteplot.format.Decimal
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sinh

/**
 * The function that a continuous scale applies before it maps a value linearly to the range 0 to 1.
 *
 * [forward] returns NaN for a value the transform cannot show, for example zero on a log scale. The plot
 * counts such values and reports them. It never drops them without a report.
 */
@SubclassOptInRequired(KitePlotExtensionApi::class)
public abstract class ScaleTransform {
    /** A short name for messages, for example "log10". */
    public abstract val name: String

    /** True when equal steps in the data are equal steps on the axis. */
    internal open val isLinear: Boolean get() = false

    /** Maps a data value into transformed space. NaN when the value is outside what the transform accepts. */
    public abstract fun forward(value: Double): Double

    /** Maps a value from transformed space back to data space. */
    public abstract fun inverse(value: Double): Double

    /** True when [forward] accepts [value]. */
    public fun accepts(value: Double): Boolean = !value.isNaN() && !forward(value).isNaN()

    /**
     * The ticks of an axis from [min] to [max], about [count] of them. They are round numbers with similar gaps
     * between them on the axis. Override it for a transform that has its own natural ticks.
     */
    public open fun ticks(min: Double, max: Double, count: Int = 5): List<Decimal> = Ticks.spread(this, min, max, count)

    /** The small ticks between [majors] on an axis from [min] to [max]. */
    public open fun minorTicks(majors: List<Decimal>, min: Double, max: Double): List<Decimal> =
        if (Ticks.isEven(majors)) Ticks.minor(majors) else emptyList()

    override fun toString(): String = name

    public companion object {
        /** Identity. */
        public val Linear: ScaleTransform = LinearTransform

        /** Square root. Negative values are not accepted. */
        public val Sqrt: ScaleTransform = PowerTransform(0.5)

        /** Logarithm to [base]. Zero and negative values are not accepted. */
        public fun log(base: Double = 10.0): ScaleTransform = LogTransform(base)

        /**
         * Linear inside -[threshold] to [threshold], logarithmic outside it. Accepts zero and negative values.
         * The curve is `sign(x) * log10(1 + |x| / threshold)`.
         */
        public fun symlog(threshold: Double = 1.0): ScaleTransform = SymlogTransform(threshold)

        /** `sign(x) * |x|^exponent`. */
        public fun power(exponent: Double): ScaleTransform = PowerTransform(exponent)

        /** `asinh(x / width)`. Close to linear near zero and to log for large values. */
        public fun asinh(width: Double = 1.0): ScaleTransform = AsinhTransform(width)

        /** `ln(p / (1 - p))`. Accepts values strictly between 0 and 1. */
        public val Logit: ScaleTransform = LogitTransform

        /** `1 / x`. Zero is not accepted. */
        public val Reciprocal: ScaleTransform = ReciprocalTransform
    }
}

internal object LinearTransform : ScaleTransform() {
    override val name: String get() = "linear"
    override val isLinear: Boolean get() = true
    override fun forward(value: Double): Double = value
    override fun inverse(value: Double): Double = value
    override fun ticks(min: Double, max: Double, count: Int): List<Decimal> = Ticks.linear(min, max, count)
}

internal class LogTransform(val base: Double) : ScaleTransform() {
    private val lnBase = ln(base)

    init {
        require(base > 0.0 && base != 1.0) { "a log base must be positive and not 1, got $base" }
    }

    override val name: String get() = if (base == 10.0) "log10" else "log$base"
    override fun forward(value: Double): Double = if (value > 0.0) ln(value) / lnBase else Double.NaN
    override fun inverse(value: Double): Double = if (base == 10.0) 10.0.pow(value) else exp(value * lnBase)
    override fun ticks(min: Double, max: Double, count: Int): List<Decimal> = Ticks.log(min, max, count, base)
    override fun minorTicks(majors: List<Decimal>, min: Double, max: Double): List<Decimal> =
        if (base == 10.0) Ticks.logMinor(min, max) else emptyList()

    override fun equals(other: Any?): Boolean = other is LogTransform && other.base == base
    override fun hashCode(): Int = base.hashCode()
}

internal class SymlogTransform(val threshold: Double) : ScaleTransform() {
    init {
        require(threshold > 0.0) { "a symlog threshold must be positive, got $threshold" }
    }

    override val name: String get() = "symlog($threshold)"
    override fun forward(value: Double): Double = sign(value) * kotlin.math.log10(1.0 + abs(value) / threshold)
    override fun inverse(value: Double): Double = sign(value) * threshold * (10.0.pow(abs(value)) - 1.0)
    override fun ticks(min: Double, max: Double, count: Int): List<Decimal> = Ticks.symmetricLog(this, threshold, min, max, count)
    override fun equals(other: Any?): Boolean = other is SymlogTransform && other.threshold == threshold
    override fun hashCode(): Int = threshold.hashCode()
}

internal class PowerTransform(val exponent: Double) : ScaleTransform() {
    init {
        require(exponent > 0.0) { "a power exponent must be positive, got $exponent" }
    }

    override val name: String get() = if (exponent == 0.5) "sqrt" else "pow($exponent)"

    // A fractional exponent has no real result for a negative value. Sqrt does not accept them; other
    // exponents mirror the curve so the scale stays monotonic.
    override fun forward(value: Double): Double = when {
        exponent == 0.5 && value < 0.0 -> Double.NaN
        else -> sign(value) * abs(value).pow(exponent)
    }

    override fun inverse(value: Double): Double = sign(value) * abs(value).pow(1.0 / exponent)
    override fun equals(other: Any?): Boolean = other is PowerTransform && other.exponent == exponent
    override fun hashCode(): Int = exponent.hashCode()
}

internal class AsinhTransform(val width: Double) : ScaleTransform() {
    init {
        require(width > 0.0) { "an asinh width must be positive, got $width" }
    }

    override val name: String get() = "asinh($width)"
    override fun forward(value: Double): Double = kotlin.math.asinh(value / width)
    override fun inverse(value: Double): Double = sinh(value) * width
    override fun ticks(min: Double, max: Double, count: Int): List<Decimal> = Ticks.symmetricLog(this, width, min, max, count)
    override fun equals(other: Any?): Boolean = other is AsinhTransform && other.width == width
    override fun hashCode(): Int = width.hashCode()
}

internal object LogitTransform : ScaleTransform() {
    override val name: String get() = "logit"
    override fun forward(value: Double): Double = if (value > 0.0 && value < 1.0) ln(value / (1.0 - value)) else Double.NaN
    override fun inverse(value: Double): Double = 1.0 / (1.0 + exp(-value))
    override fun ticks(min: Double, max: Double, count: Int): List<Decimal> = Ticks.logit(this, min, max, count)
}

internal object ReciprocalTransform : ScaleTransform() {
    override val name: String get() = "reciprocal"
    override fun forward(value: Double): Double = if (value == 0.0) Double.NaN else 1.0 / value
    override fun inverse(value: Double): Double = 1.0 / value
}

/**
 * A linear transform with gaps. A value inside a gap is not accepted. Values above a gap move down by its width,
 * so the axis shows the data on both sides with no empty stretch between.
 */
public class AxisBreaks(gaps: List<Interval>) : ScaleTransform() {
    private val gaps: List<Interval> = gaps.map { it.normalized() }.sortedBy { it.start }

    init {
        for (i in 1 until this.gaps.size) {
            require(this.gaps[i].start >= this.gaps[i - 1].end) { "axis breaks overlap: ${this.gaps[i - 1]} and ${this.gaps[i]}" }
        }
    }

    /** The gaps, sorted. */
    public val breaks: List<Interval> get() = gaps

    override val name: String get() = "breaks(${gaps.joinToString()})"

    override fun forward(value: Double): Double {
        var shift = 0.0
        for (g in gaps) {
            when {
                value >= g.end -> shift += g.end - g.start
                value > g.start -> return Double.NaN
                else -> break
            }
        }
        return value - shift
    }

    override fun inverse(value: Double): Double {
        var v = value
        for (g in gaps) {
            if (v >= g.start) v += g.end - g.start else break
        }
        return v
    }

    override fun ticks(min: Double, max: Double, count: Int): List<Decimal> = Ticks.broken(this, min, max, count)

    override fun equals(other: Any?): Boolean = other is AxisBreaks && other.gaps == gaps
    override fun hashCode(): Int = gaps.hashCode()
}
