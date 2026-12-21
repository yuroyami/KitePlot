/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.data

import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/**
 * Builds columns from a list of objects and an accessor for each value.
 *
 * Each call reads the list once into a primitive array. An accessor that returns null marks the row as missing.
 */
public object Columns {
    /** Reads numbers. Null and NaN are missing values. */
    public fun <T> doubles(rows: List<T>, accessor: (T) -> Number?): DoubleColumn =
        DoubleColumn(DoubleArray(rows.size) { accessor(rows[it])?.toDouble() ?: Double.NaN })

    /** Reads whole numbers. Null is a missing value. */
    public fun <T> longs(rows: List<T>, accessor: (T) -> Long?): LongColumn {
        val validity = Validity(rows.size)
        val values = LongArray(rows.size) { i -> accessor(rows[i]) ?: 0L.also { validity.set(i, false) } }
        return LongColumn(values, validity = validity.orNullIfFull())
    }

    /** Reads points in time as milliseconds since the epoch. Null is a missing value. */
    @OptIn(ExperimentalTime::class)
    public fun <T> instants(rows: List<T>, accessor: (T) -> Instant?): InstantColumn {
        val validity = Validity(rows.size)
        val values = LongArray(rows.size) { i ->
            accessor(rows[i])?.toEpochMilliseconds() ?: 0L.also { validity.set(i, false) }
        }
        return InstantColumn(values, EpochUnit.Milliseconds, validity = validity.orNullIfFull())
    }

    /** Reads civil dates. Null is a missing value. */
    public fun <T> dates(rows: List<T>, accessor: (T) -> LocalDate?): DateColumn {
        val validity = Validity(rows.size)
        val values = IntArray(rows.size) { i ->
            accessor(rows[i])?.toEpochDays()?.toInt() ?: 0.also { validity.set(i, false) }
        }
        return DateColumn(values, validity = validity.orNullIfFull())
    }

    /**
     * Reads categories. The levels keep the order of first appearance, or enum order for enum values.
     * Null is a missing value.
     */
    public fun <T> categories(rows: List<T>, accessor: (T) -> Any?): CategoryColumn {
        val raw = rows.map(accessor)
        val first = raw.firstOrNull { it != null }
        val ordered: List<Any> = if (first is Enum<*>) {
            raw.filterNotNull().distinct().sortedBy { (it as Enum<*>).ordinal }
        } else {
            raw.filterNotNull().distinct()
        }
        val index = HashMap<Any, Int>(ordered.size * 2)
        ordered.forEachIndexed { i, v -> index[v] = i }
        val codes = IntArray(raw.size) { raw[it]?.let { v -> index.getValue(v) } ?: -1 }
        return CategoryColumn(codes, ordered.map { it.toString() })
    }

    /** Reads text. Null is a missing value. */
    public fun <T> strings(rows: List<T>, accessor: (T) -> String?): StringColumn = StringColumn(rows.map(accessor))

    /** Reads booleans. Null is a missing value. */
    public fun <T> booleans(rows: List<T>, accessor: (T) -> Boolean?): BooleanColumn {
        val validity = Validity(rows.size)
        val values = BooleanArray(rows.size) { i -> accessor(rows[i]) ?: false.also { validity.set(i, false) } }
        return BooleanColumn(values, validity.orNullIfFull())
    }

    private fun Validity.orNullIfFull(): Validity? = if (missingCount() == 0) null else this
}
