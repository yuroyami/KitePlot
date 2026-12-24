/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.data

import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/**
 * The value at [index] of [column] as a plain Kotlin value: `Double`, `Long`, `Int`, `Instant`, `LocalDate`,
 * `String` or `Boolean`. A missing value is null.
 */
@OptIn(ExperimentalTime::class)
internal fun cellValue(column: Column, index: Int): Any? {
    if (column.isMissing(index)) return null
    return when (column) {
        is InstantColumn -> {
            val v = column.getEpoch(index)
            val perSecond = 1_000_000_000L / column.unit.nanos
            if (column.unit == EpochUnit.Days) Instant.fromEpochSeconds(v * 86_400L)
            else Instant.fromEpochSeconds(Math.floorDiv(v, perSecond), Math.floorMod(v, perSecond) * column.unit.nanos)
        }
        is DateColumn -> LocalDate.fromEpochDays(column.getEpochDay(index))
        is IntColumn -> column.getInt(index)
        is LongColumn -> column.getLong(index)
        is NumericColumn -> column.getDouble(index)
        is CategoryColumn -> column.getLevel(index)
        is StringColumn -> column[index]
        is BooleanColumn -> column[index]
        is ObjectColumn<*> -> column[index]
        else -> null
    }
}

private object Math {
    fun floorDiv(a: Long, b: Long): Long {
        val q = a / b
        return if (a % b != 0L && ((a < 0) != (b < 0))) q - 1 else q
    }

    fun floorMod(a: Long, b: Long): Long = a - floorDiv(a, b) * b
}

/** [value] as a number, with a duration in seconds. Null for any other type. */
internal fun numberOf(value: Any): Double? = when (value) {
    is Number -> value.toDouble()
    is Duration -> value.toDouble(DurationUnit.SECONDS)
    else -> null
}
