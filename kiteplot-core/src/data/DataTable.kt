/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.data

/**
 * Columns with names and the same row count.
 *
 * A plot that names its data by column, for example `x = "date"`, reads it from a table. Such a plot holds no
 * code, so it can be written to a file later.
 */
public class DataTable(columns: Map<String, Column>) {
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

    override fun toString(): String = "DataTable(rows=$rowCount, columns=${names.joinToString()})"

    public companion object {
        /** Builds a table from name and column pairs. */
        public fun of(vararg columns: Pair<String, Column>): DataTable = DataTable(linkedMapOf(*columns))
    }
}
