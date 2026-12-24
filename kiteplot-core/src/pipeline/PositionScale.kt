/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.TickRule
import io.github.yuroyami.kiteplot.data.numberOf
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.TickLabels
import io.github.yuroyami.kiteplot.format.TimeFormat
import io.github.yuroyami.kiteplot.format.TitledFormat
import io.github.yuroyami.kiteplot.format.UnitFormat
import io.github.yuroyami.kiteplot.guide.AxisTicks
import io.github.yuroyami.kiteplot.levelKey
import io.github.yuroyami.kiteplot.scale.BandScale
import io.github.yuroyami.kiteplot.scale.ContinuousScale
import io.github.yuroyami.kiteplot.scale.Interval
import io.github.yuroyami.kiteplot.scale.ScaleTransform
import io.github.yuroyami.kiteplot.scale.Ticks
import io.github.yuroyami.kiteplot.scale.TimeScale
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import io.github.yuroyami.kiteplot.scale.TimeUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.ExperimentalTransitionHandlerApi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * A trained position scale. It places values on an axis, and it makes the ticks and the labels of that axis.
 *
 * A plain number stands for a value, a time in epoch milliseconds, or the index of a band. Only this class turns
 * it into the unit of a time scale.
 */
internal sealed class PositionScale {
    abstract val kind: ScaleKind
    abstract val reversed: Boolean

    /** The position of plain number [value] before the axis is reversed. */
    protected abstract fun place(value: Double): Double

    /** The position from 0 to 1 of row [i] of [r], or NaN when it has none. */
    abstract fun position(r: Values, i: Int): Double

    /** The position from 0 to 1 of a value that a user gives, such as a date. Null when the scale has no place for it. */
    abstract fun positionOfAny(value: Any?): Double?

    /** The plain number of a value that a user gives, or null when it is not on the scale. */
    abstract fun plainOf(value: Any): Double?

    /**
     * The ticks of an axis [length] scene units long. [maxCount] caps their number when labels are crowded. [wanted] is
     * the number that the user asks for, or null for the number that fits the length.
     */
    abstract fun ticks(length: Float, horizontal: Boolean, maxCount: Int = Int.MAX_VALUE, wanted: Int? = null): AxisTicks

    /** The labels of ticks at [values], which the user gives as plain numbers. */
    protected abstract fun labelsOf(values: List<Double>): List<String>

    /** The ticks that [rule] asks for, or the ones that the scale picks. */
    fun ticks(rule: TickRule?, length: Float, horizontal: Boolean, maxCount: Int = Int.MAX_VALUE): AxisTicks {
        val given = rule?.values ?: return ticks(length, horizontal, maxCount, rule?.count)
        val plain = given.map { plainOf(it) }
        val onAxis = given.indices.filter { i -> plain[i]?.let { positionOf(it) in -EPS..1 + EPS } == true }.distinctBy { plain[it] }
        val k = if (onAxis.size > maxCount && maxCount > 0) (onAxis.size + maxCount - 1) / maxCount else 1
        val shown = onAxis.filterIndexed { i, _ -> i % k == 0 }
        val values = shown.map { plain[it]!! }
        return AxisTicks(
            DoubleArray(values.size) { positionOf(values[it]) }, rule.labels?.let { l -> shown.map { l[it] } } ?: labelsOf(values), DoubleArray(0), null,
            values.toDoubleArray(),
        )
    }

    /** True when equal steps in the data are equal steps on the axis. */
    open val isEven: Boolean get() = true

    /** The plain number at [position], the inverse of [positionOf]. Null for category scales. */
    abstract fun valueAt(position: Double): Double?

    /** The position of the plain number [value]. */
    fun positionOf(value: Double): Double = turned(place(value))

    /**
     * The value at position 0, and the share of the panel that one unit takes. With them, a loop over a million numbers finds a position
     * without a call for each. Null when equal steps are not equal lengths, or when the axis holds no numbers.
     */
    fun evenSteps(): DoubleArray? {
        if (kind != ScaleKind.Continuous || !isEven) return null
        val start = valueAt(0.0) ?: return null
        val end = valueAt(1.0) ?: return null
        return doubleArrayOf(start, 1.0 / (end - start)).takeIf { it[0].isFinite() && it[1].isFinite() }
    }

    /**
     * [positionOf] for an edge of a shape. A finite value that the scale cannot show, such as zero on a log scale,
     * goes to the end of the axis on its side, so the shape still reaches the edge of the panel.
     */
    open fun edgeOf(value: Double): Double = positionOf(value)

    /** [value] as text for a tooltip or a summary. */
    open fun text(value: Double, digits: Int = 4): String = NumberFormat.significant(digits, locale.numbers).format(value)

    /** [values] as texts with one number of decimals: as many as the largest needs for [digits] digits. A value that is not finite gives an empty text. */
    fun texts(values: List<Double>, digits: Int): List<String> {
        val largest = values.filter { it.isFinite() }.maxOfOrNull { abs(it) } ?: return values.map { "" }
        val room = if (largest == 0.0) 0 else (digits - 1 - Decimal.floorLog10(largest)).coerceAtLeast(0)
        val rounded = values.map { v -> if (v.isFinite()) Decimal.rounded(v, room) else null }
        val decimals = rounded.maxOf { it?.fractionDigits ?: 0 }
        val plain = NumberFormat.fixed(decimals, locale.numbers)
        val own = (this as? Continuous)?.format
        val labels = ((own as? UnitFormat)?.aligned(rounded.filterNotNull(), decimals) ?: own?.formatAll(rounded.filterNotNull()) ?: rounded.filterNotNull().map { plain.format(it) }).iterator()
        return rounded.map { if (it == null) "" else labels.next() }
    }

    /** How this scale writes its numbers and dates. */
    open val locale: PlotLocale get() = PlotLocale.English

    /** This scale with the labels of [locale]. */
    open fun inLocale(locale: PlotLocale): PositionScale = this

    protected fun turned(p: Double): Double = if (reversed) 1.0 - p else p
    protected fun target(length: Float, horizontal: Boolean, maxCount: Int, wanted: Int?): Int =
        minOf(maxCount, wanted ?: Ticks.targetCount(length.toDouble(), horizontal)).coerceAtLeast(2)

    /**
     * A number scale. [format] writes its labels, or null for the format that fits the ticks. With [whole], every value is a whole
     * number, and so is every tick.
     */
    class Continuous(
        val scale: ContinuousScale, override val reversed: Boolean, val format: NumberFormat?, val whole: Boolean = false,
        override val locale: PlotLocale = PlotLocale.English,
    ) : PositionScale() {
        override fun inLocale(locale: PlotLocale): Continuous = Continuous(scale, reversed, format?.inLocale(locale.numbers), whole, locale)
        override val kind: ScaleKind get() = ScaleKind.Continuous
        override val isEven: Boolean get() = scale.transform.isLinear
        override fun place(value: Double): Double = scale.map(value)
        override fun position(r: Values, i: Int): Double = positionOf(r.numbers!![i])
        override fun positionOfAny(value: Any?): Double? = value?.let { numberOf(it) }?.let { positionOf(it) }?.takeIf { it.isFinite() }
        override fun plainOf(value: Any): Double? = numberOf(value)
        override fun labelsOf(values: List<Double>): List<String> = values.map { Decimal.significant(it, 12) }.let { format?.formatAll(it) ?: TickLabels.of(it, locale.numbers) }
        override fun valueAt(position: Double): Double = scale.invert(turned(position))

        override fun edgeOf(value: Double): Double {
            val p = positionOf(value)
            if (p.isFinite()) return p
            val d = scale.domain
            val atEnd = (value >= d.high) == (d.end >= d.start)
            return if (atEnd != reversed) 1.0 else 0.0
        }

        // The format of the axis gets the value without the noise of float math, such as 0.30000000000000004.
        override fun text(value: Double, digits: Int): String =
            if (format == null || !value.isFinite()) super.text(value, digits) else if (format is UnitFormat) format.text(Decimal.significant(value, 12), digits) else format.format(Decimal.significant(value, 12))

        /** The format, when the title of the axis does a part of it. */
        val titledFormat: TitledFormat? get() = format as? TitledFormat

        /** This scale with labels that leave the unit or the offset to the title of the axis. */
        fun titled(): Continuous = titledFormat?.let { Continuous(scale, reversed, it.titled(), whole, locale) } ?: this

        fun with(scale: ContinuousScale): Continuous = Continuous(scale, reversed, format, whole, locale)

        // The search for round ticks can find more than the axis has room for. Then every k-th one stays.
        private fun atMost(ticks: List<Decimal>, count: Int): List<Decimal> {
            if (ticks.size <= count) return ticks
            val k = (ticks.size + count - 1) / count
            if (Ticks.isEven(ticks)) {
                // Counting the steps from zero keeps the same ticks while the axis pans.
                val step = ticks[1].toDouble() - ticks[0].toDouble()
                val kept = ticks.filter { floor(it.toDouble() / step + 1e-6).mod(k.toDouble()) == 0.0 }
                if (kept.size in 2..count) return kept
            }
            return ticks.filterIndexed { i, _ -> i % k == 0 }
        }

        // About [count] ticks. Only the ones on the axis count.
        private fun shown(count: Int): List<Decimal> =
            scale.transform.ticks(scale.domain.low, scale.domain.high, count).filter { positionOf(it.toDouble()) in -EPS..1 + EPS }

        private val Decimal.isWhole: Boolean get() = toDouble().let { it == floor(it) }

        override fun ticks(length: Float, horizontal: Boolean, maxCount: Int, wanted: Int?): AxisTicks {
            val d = scale.domain
            val target = target(length, horizontal, maxCount, wanted)
            // One tick gives no scale to read. A few more ticks than asked are better.
            val found = (target..target + 6).firstNotNullOfOrNull { count -> shown(count).takeIf { it.size >= 2 } } ?: shown(target)
            // A zoom between two whole numbers still needs ticks, so it gets fractions.
            val all = if (whole) (target downTo 2).firstNotNullOfOrNull { count -> shown(count).takeIf { t -> t.size >= 2 && t.all { it.isWhole } } } else null
            val majors = atMost(all ?: found, maxOf(2, maxCount))
            val named = majors.toSet()
            val minors = scale.transform.minorTicks(majors, d.low, d.high).filter { it !in named && (!whole || it.isWhole) }.map { positionOf(it.toDouble()) }.filter { it in 0.0..1.0 }
            return AxisTicks(
                DoubleArray(majors.size) { positionOf(majors[it].toDouble()) },
                format?.formatAll(majors) ?: TickLabels.of(majors, locale.numbers),
                minors.toDoubleArray(), null,
                DoubleArray(majors.size) { majors[it].toDouble() },
            )
        }
    }

    /** A time scale. With [daily], every value is a whole day, so ticks are at least a day apart. */
    class Time(
        val scale: TimeScale, override val reversed: Boolean, val daily: Boolean = false, override val locale: PlotLocale = PlotLocale.English,
    ) : PositionScale() {
        fun with(scale: TimeScale): Time = Time(scale, reversed, daily, locale)
        override fun inLocale(locale: PlotLocale): Time = Time(scale, reversed, daily, locale)

        override val kind: ScaleKind get() = ScaleKind.Time
        override fun place(value: Double): Double = if (value.isFinite()) scale.map(timeOf(value, scale.unit)) else Double.NaN

        override fun position(r: Values, i: Int): Double {
            val t = r.times!![i]
            return if (t == MISSING_TIME) Double.NaN else turned(scale.map(timeIn(t, r.unit, scale.unit)))
        }

        @OptIn(ExperimentalTime::class)
        override fun positionOfAny(value: Any?): Double? = when (value) {
            is Number -> positionOf(value.toDouble()).takeIf { it.isFinite() }
            else -> instantOf(value, scale.zone)?.let { turned(scale.map(TimeTickGenerator.fromInstant(it, scale.unit))) }
        }

        override fun plainOf(value: Any): Double? = plainTime(value, scale.zone)
        override fun labelsOf(values: List<Double>): List<String> = values.map { timeText(timeOf(it, scale.unit), scale.unit, scale.zone, locale) }

        /** A time under the pointer, with no more detail than one step of the pointer has. */
        @OptIn(ExperimentalTime::class)
        override fun text(value: Double, digits: Int): String {
            if (!value.isFinite()) return super.text(value, digits)
            val step = abs(millisOf(scale.end, scale.unit) - millisOf(scale.start, scale.unit)) / POINTER_STEPS
            // Whole days stand at midnight, so the nearest one is half a day away at most.
            val millis = if (daily) value + DAY_MILLIS / 2 else value
            val t = TimeTickGenerator.toInstant(timeOf(millis, scale.unit), scale.unit).toLocalDateTime(scale.zone)
            val shown = when {
                daily || step >= DAY_MILLIS / 4 -> LocalDateTime(t.date, LocalTime(0, 0))
                step >= 5_000 -> LocalDateTime(t.date, LocalTime(t.hour, t.minute))
                step >= 10 -> LocalDateTime(t.date, LocalTime(t.hour, t.minute, t.second))
                else -> t
            }
            return TimeFormat.dateTime(shown, locale)
        }

        override fun valueAt(position: Double): Double = millisOf(scale.invert(turned(position)), scale.unit)

        override fun ticks(length: Float, horizontal: Boolean, maxCount: Int, wanted: Int?): AxisTicks {
            val count = target(length, horizontal, maxCount, wanted)
            // A zoom into one day has no two days to show, so it gets hours.
            val ticks = (if (daily) TimeTickGenerator.ticks(scale, count, TimeUnit.Day).takeIf { it.values.size > 1 } else null)
                ?: TimeTickGenerator.ticks(scale, count)
            val labels = TimeFormat.labels(ticks, scale, locale)
            val times = ticks.values
            return AxisTicks(
                DoubleArray(times.size) { turned(scale.map(times[it])) }, labels.labels, DoubleArray(0), labels.context,
                DoubleArray(times.size) { millisOf(times[it], scale.unit) },
            )
        }
    }

    /** A band scale. [window] is the visible part of the band range, for zoom. */
    class Category(
        val band: BandScale, override val reversed: Boolean, val window: Interval = FULL, override val locale: PlotLocale = PlotLocale.English,
    ) : PositionScale() {
        override fun inLocale(locale: PlotLocale): Category = Category(band, reversed, window, locale)
        override val kind: ScaleKind get() = ScaleKind.Category
        private val index = band.levels.withIndex().associate { it.value to it.index }
        fun indexOf(level: String?): Int = level?.let { index[it] } ?: -1

        /** A band position seen through [window]. */
        fun toWindow(p: Double): Double = (p - window.start) / window.span

        override fun place(value: Double): Double = toWindow(band.center(value.toInt()))
        override fun position(r: Values, i: Int): Double = at(r.categories!![i])
        override fun positionOfAny(value: Any?): Double? = value?.let { at(levelKey(it)) }?.takeIf { it.isFinite() }
        override fun plainOf(value: Any): Double? = indexOf(levelKey(value)).takeIf { it >= 0 }?.toDouble()
        override fun labelsOf(values: List<Double>): List<String> = values.map { band.levels[it.toInt()] }
        override fun valueAt(position: Double): Double? = null
        private fun at(level: String?): Double = indexOf(level).let { if (it < 0) Double.NaN else turned(toWindow(band.center(it))) }

        override fun ticks(length: Float, horizontal: Boolean, maxCount: Int, wanted: Int?): AxisTicks {
            // Only levels inside the zoom window get a tick, and every k-th one when the axis is too short for all.
            val visible = band.levels.indices.filter { positionOf(it.toDouble()) in -EPS..1 + EPS }
            val most = minOf(maxCount, wanted ?: maxCount)
            val k = if (visible.size > most && most > 0) (visible.size + most - 1) / most else 1
            val shown = visible.filterIndexed { i, _ -> i % k == 0 }
            return AxisTicks(
                DoubleArray(shown.size) { positionOf(shown[it].toDouble()) }, shown.map { band.levels[it] }, DoubleArray(0), null,
                DoubleArray(shown.size) { shown[it].toDouble() },
            )
        }

        private companion object {
            val FULL = Interval(0.0, 1.0)
        }
    }

    private companion object {
        const val EPS = 1e-9
    }
}

/** The instant of a time, a date or a wall-clock time in [zone]. Null for any other value. */
@OptIn(ExperimentalTime::class, ExperimentalTransitionHandlerApi::class)
internal fun instantOf(value: Any?, zone: TimeZone): Instant? = when (value) {
    is Instant -> value
    is LocalDate -> value.atStartOfDayIn(zone)
    is LocalDateTime -> value.toInstant(zone, TransitionHandler.FIND_EARLIEST_VALID_TIME)
    else -> null
}

/** A time that a user gives, in epoch milliseconds. A number already counts them. */
@OptIn(ExperimentalTime::class)
internal fun plainTime(value: Any, zone: TimeZone): Double? =
    if (value is Number) value.toDouble() else instantOf(value, zone)?.let { it.epochSeconds * 1000.0 + it.nanosecondsOfSecond / 1e6 }

// About the width of a plot in pixels, so one step of the pointer is the span of the axis over this.
private const val POINTER_STEPS = 1000
private const val DAY_MILLIS = 86_400_000.0
