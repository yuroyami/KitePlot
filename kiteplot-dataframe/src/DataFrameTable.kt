/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.dataframe

import io.github.yuroyami.kiteplot.data.Column
import io.github.yuroyami.kiteplot.data.Columns
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.ObjectColumn
import java.util.Date
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import org.jetbrains.kotlinx.dataframe.DataColumn
import org.jetbrains.kotlinx.dataframe.DataFrame
import org.jetbrains.kotlinx.dataframe.columns.ColumnGroup

/**
 * The columns of this frame as a table that a mark reads by column name:
 *
 * ```kotlin
 * val table = sales.toDataTable()
 * plot { line(table, x = "date", y = "total") }
 * ```
 *
 * A column in a column group has the name of its path, for example `"price/open"`. See [toPlotColumn] for the
 * types. Convert a frame once and use the table in every plot, because each call reads all values.
 */
public fun DataFrame<*>.toDataTable(): DataTable {
    val out = LinkedHashMap<String, Column>()
    fun add(columns: List<DataColumn<*>>, prefix: String) {
        for (column in columns) {
            val name = prefix + column.name()
            if (column is ColumnGroup<*>) add(column.columns(), "$name/") else out[name] = column.toPlotColumn()
        }
    }
    add(columns(), "")
    return DataTable(out)
}

/**
 * This column as plot data. Null is a missing value.
 *
 * - Numbers give a number column. A column with only `Int`, `Long`, `Short` and `Byte` keeps every digit.
 * - `Instant` and `java.util.Date` give points in time, also `Instant`, `OffsetDateTime` and `ZonedDateTime` of `java.time`.
 * - `LocalDate` gives dates. `LocalDateTime` gives points in time at UTC, the default zone of a time axis.
 * - Text, enum values and characters give categories, in the order of [Columns.categories].
 * - `Boolean` gives booleans. A column with other values keeps them as they are.
 *
 * A frame stores its values as objects, so this call copies them once into an array of numbers.
 */
public fun DataColumn<*>.toPlotColumn(): Column {
    val values: List<Any?> = toList()
    fun all(test: (Any) -> Boolean) = values.all { it == null || test(it) }
    return when {
        all { it is Int || it is Long || it is Short || it is Byte } -> Columns.longs(values) { (it as Number?)?.toLong() }
        all { it is Number } -> Columns.doubles(values) { it as Number? }
        all { it is Boolean } -> Columns.booleans(values) { it as Boolean? }
        all { it is LocalDate || it is java.time.LocalDate } ->
            Columns.dates(values) { (it as? java.time.LocalDate)?.toKotlinLocalDate() ?: it as LocalDate? }
        all { instantOf(it) != null } -> Columns.instants(values) { v -> v?.let(::instantOf) }
        all { it is CharSequence || it is Enum<*> || it is Char } -> Columns.categories(values) { if (it is CharSequence) it.toString() else it }
        else -> ObjectColumn(values)
    }
}

private fun instantOf(value: Any): Instant? = when (value) {
    is Instant -> value
    is java.time.Instant -> value.toKotlinInstant()
    is LocalDateTime -> value.toInstant(TimeZone.UTC)
    is java.time.LocalDateTime -> value.toKotlinLocalDateTime().toInstant(TimeZone.UTC)
    is java.time.OffsetDateTime -> value.toInstant().toKotlinInstant()
    is java.time.ZonedDateTime -> value.toInstant().toKotlinInstant()
    is Date -> Instant.fromEpochMilliseconds(value.time)
    else -> null
}
