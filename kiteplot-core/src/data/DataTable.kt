/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.data

import io.github.yuroyami.kiteplot.format.ValueUnit

/**
 * Columns with names and the same row count.
 *
 * A plot that names its data by column, for example `x = "date"`, reads it from a table. Such a plot holds no
 * code, so it can be written to a file later.
 */
public class DataTable private constructor(columns: Map<String, Column>, private val units: Map<String, ValueUnit>) {
    public constructor(columns: Map<String, Column>) : this(columns, emptyMap())

    private val columns: Map<String, Column> = LinkedHashMap(columns)

    /** The row count, the same for every column. */
    public val rowCount: Int = columns.values.firstOrNull()?.size ?: 0

    init {
        for ((name, column) in columns) {
            require(column.size == rowCount) { "column '$name' has ${column.size} rows, the table has $rowCount" }
        }
    }

    /** The column names, in the order they were added. */
    public val names: List<String> get() = columns.keys.toList()

    /** The column named [name]. */
    public operator fun get(name: String): Column =
        columns[name] ?: throw NoSuchElementException("no column '$name'; the table has ${names.joinToString()}")

    /** The column named [name], or null. */
    public fun getOrNull(name: String): Column? = columns[name]

    /** True when the table has a column named [name]. */
    public operator fun contains(name: String): Boolean = name in columns

    /**
     * This table with a unit for the numbers of the column [name]. An axis that shows the column names the unit in its title.
     * [prefix] lets the axis show the SI multiple that fits, as in [io.github.yuroyami.kiteplot.AxisScope.unit].
     */
    public fun withUnit(name: String, symbol: String, prefix: Boolean = false): DataTable {
        get(name)
        return DataTable(columns, units + (name to ValueUnit(symbol, prefix)))
    }

    internal fun unitOf(name: String): ValueUnit? = units[name]

    override fun toString(): String = "DataTable(rows=$rowCount, columns=${names.joinToString()})"

    public companion object {
        /** Builds a table from name and column pairs. */
        public fun of(vararg columns: Pair<String, Column>): DataTable = DataTable(linkedMapOf(*columns))
    }
}
