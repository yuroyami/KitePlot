/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.levelKey
import kotlinx.datetime.TimeZone
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.data.EpochUnit
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * The values of one channel, one per row. Exactly one of the arrays is set, by [kind].
 *
 * Times are whole counts of [unit], so a microsecond stays a microsecond. Code that works on plain numbers, such as
 * a stat, sees a time as epoch milliseconds with a fraction.
 */
internal class Values private constructor(
    val kind: ScaleKind,
    val numbers: DoubleArray?,
    val times: LongArray?,
    val unit: EpochUnit,
    val categories: Array<String?>?,
    /** The order of category levels when it is not the order of first appearance, as for enums. */
    val order: List<String>?,
    /** Where the levels stand, when the type of the data has an order. Null for texts. */
    val ranks: LevelRanks? = null,
    /** True for counts and for data of a whole number type, so an axis of them has no ticks between whole numbers. */
    val whole: Boolean = false,
) {
    constructor(numbers: DoubleArray, whole: Boolean = false) : this(ScaleKind.Continuous, numbers, null, EpochUnit.Milliseconds, null, null, whole = whole)
    constructor(times: LongArray, unit: EpochUnit) : this(ScaleKind.Time, null, times, unit, null, null)
    constructor(categories: Array<String?>, order: List<String>? = null, ranks: LevelRanks? = null) :
        this(ScaleKind.Category, null, null, EpochUnit.Milliseconds, categories, order, ranks)

    val size: Int get() = numbers?.size ?: times?.size ?: categories!!.size

    fun isValid(i: Int): Boolean = when (kind) {
        ScaleKind.Continuous -> numbers!![i].isFinite()
        ScaleKind.Time -> times!![i] != MISSING_TIME
        ScaleKind.Category -> categories!![i] != null
    }

    /** Row [i] as a plain number: a time in epoch milliseconds, and NaN for a missing time or a category. */
    fun plain(i: Int): Double = numbers?.get(i) ?: times?.let { millisOf(it[i], unit) } ?: Double.NaN

    /** All rows as plain numbers, or null for categories. */
    fun plainNumbers(): DoubleArray? = numbers ?: times?.let { t -> DoubleArray(t.size) { millisOf(t[it], unit) } }

    /** Row [i] as a value that is equal for rows at the same place on the axis. Null when it is missing. */
    fun place(i: Int): Any? = when (kind) {
        // Adding zero turns -0.0 into 0.0, which are the same place.
        ScaleKind.Continuous -> numbers!![i].takeIf { it.isFinite() }?.let { it + 0.0 }
        ScaleKind.Time -> times!![i].takeIf { it != MISSING_TIME }
        ScaleKind.Category -> categories!![i]
    }

    /** The values as categories: numbers and times in their own order, and a time in [zone]. */
    fun asCategories(zone: TimeZone): Values {
        fun text(place: Any): String = if (kind == ScaleKind.Time) isoTime(place as Long, unit, zone) else levelKey(place)
        if (kind == ScaleKind.Category) return this
        val ranks = LinkedHashMap<String, Double>()
        if (kind == ScaleKind.Time) for (t in times!!.filter { it != MISSING_TIME }.distinct().sorted()) ranks[text(t)] = millisOf(t, unit)
        else for (v in numbers!!.filter { it.isFinite() }.map { it + 0.0 }.distinct().sorted()) ranks[text(v)] = v
        return Values(Array(size) { i -> place(i)?.let { text(it) } }, ranks.keys.toList(), LevelRanks(kind, ranks))
    }

    /** The values of [rows], in that order. */
    fun pick(rows: IntArray): Values = when (kind) {
        ScaleKind.Continuous -> Values(DoubleArray(rows.size) { numbers!![rows[it]] }, whole)
        ScaleKind.Time -> Values(LongArray(rows.size) { times!![rows[it]] }, unit)
        ScaleKind.Category -> Values(Array(rows.size) { categories!![rows[it]] }, order, ranks)
    }
}

/** The stored value of a missing time. */
internal const val MISSING_TIME: Long = Long.MIN_VALUE

/** [time] in epoch milliseconds, with a fraction for a unit finer than a millisecond. NaN when it is missing. */
internal fun millisOf(time: Long, unit: EpochUnit): Double {
    if (time == MISSING_TIME) return Double.NaN
    if (unit == EpochUnit.Milliseconds) return time.toDouble()
    if (unit.nanos > NANOS_PER_MILLI) return time.toDouble() * (unit.nanos / NANOS_PER_MILLI)
    val per = NANOS_PER_MILLI / unit.nanos
    val whole = time.floorDiv(per)
    return whole.toDouble() + (time - whole * per).toDouble() / per
}

/** The count of [unit] nearest to [millis], the inverse of [millisOf]. */
internal fun timeOf(millis: Double, unit: EpochUnit): Long {
    if (!millis.isFinite()) return MISSING_TIME
    if (unit.nanos >= NANOS_PER_MILLI) return (millis / (unit.nanos / NANOS_PER_MILLI)).roundToLong()
    val per = NANOS_PER_MILLI / unit.nanos
    val whole = floor(millis)
    return whole.toLong() * per + ((millis - whole) * per).roundToLong()
}

/** [time] counted in [to] instead of [from]. A coarser unit rounds down. */
internal fun timeIn(time: Long, from: EpochUnit, to: EpochUnit): Long = when {
    from == to || time == MISSING_TIME -> time
    from.nanos > to.nanos -> time * (from.nanos / to.nanos)
    else -> time.floorDiv(to.nanos / from.nanos)
}

private const val NANOS_PER_MILLI = 1_000_000L
