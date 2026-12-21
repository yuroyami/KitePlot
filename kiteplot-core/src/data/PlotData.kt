/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.data

/**
 * A table of numeric columns that changes over time.
 *
 * Each change raises [version] and records a [DataChange], so a plot redoes only the work that a change
 * touches. [snapshot] gives a read-only [DataTable] that later changes never affect.
 *
 * Change a [PlotData] from one thread at a time.
 */
public class PlotData(vararg columnNames: String) {
    private val names: List<String> = columnNames.toList()
    private var arrays: Array<DoubleArray> = Array(names.size) { DoubleArray(16) }
    private var shared = false
    private val log = ArrayList<Pair<Long, DataChange>>()

    init {
        require(names.isNotEmpty()) { "a PlotData needs at least one column" }
        require(names.toSet().size == names.size) { "column names must be unique: $names" }
    }

    /** The number of rows. */
    public var rowCount: Int = 0
        private set

    /** Raised by one for each change. */
    public var version: Long = 0L
        private set

    /** The column names. */
    public val columnNames: List<String> get() = names

    /** Adds one row. [values] has one value for each column, in column order. */
    public fun append(vararg values: Double) {
        require(values.size == names.size) { "expected ${names.size} values, got ${values.size}" }
        ensureCapacity(rowCount + 1)
        for (c in names.indices) arrays[c][rowCount] = values[c]
        rowCount++
        record(DataChange(DataChange.Kind.Append, rowCount - 1, 1))
    }

    /** Adds rows. Each array in [columns] holds the new values of one column, in column order. */
    public fun appendAll(vararg columns: DoubleArray) {
        require(columns.size == names.size) { "expected ${names.size} columns, got ${columns.size}" }
        val n = columns[0].size
        require(columns.all { it.size == n }) { "all columns must have the same length" }
        if (n == 0) return
        ensureCapacity(rowCount + n)
        for (c in names.indices) columns[c].copyInto(arrays[c], rowCount)
        rowCount += n
        record(DataChange(DataChange.Kind.Append, rowCount - n, n))
    }

    /** Inserts one row at [index]. */
    public fun insert(index: Int, vararg values: Double) {
        require(index in 0..rowCount) { "index $index is outside 0..$rowCount" }
        require(values.size == names.size) { "expected ${names.size} values, got ${values.size}" }
        unshare()
        ensureCapacity(rowCount + 1)
        for (c in names.indices) {
            arrays[c].copyInto(arrays[c], index + 1, index, rowCount)
            arrays[c][index] = values[c]
        }
        rowCount++
        record(DataChange(DataChange.Kind.Insert, index, 1))
    }

    /** Sets the value of column [name] at row [index]. */
    public fun update(index: Int, name: String, value: Double) {
        checkIndex(index, rowCount)
        val c = columnIndex(name)
        unshare()
        arrays[c][index] = value
        record(DataChange(DataChange.Kind.Update, index, 1))
    }

    /** Removes [count] rows from [start]. */
    public fun remove(start: Int, count: Int = 1) {
        require(start >= 0 && count >= 0 && start + count <= rowCount) { "rows $start until ${start + count} are outside 0..$rowCount" }
        if (count == 0) return
        unshare()
        for (c in names.indices) arrays[c].copyInto(arrays[c], start, start + count, rowCount)
        rowCount -= count
        record(DataChange(DataChange.Kind.Remove, start, count))
    }

    /** Removes every row. */
    public fun clear() {
        arrays = Array(names.size) { DoubleArray(16) }
        shared = false
        rowCount = 0
        record(DataChange(DataChange.Kind.Reset, 0, 0))
    }

    /** The changes made after [sinceVersion], oldest first, or null when the log no longer reaches back that far. */
    public fun changesSince(sinceVersion: Long): List<DataChange>? {
        if (sinceVersion == version) return emptyList()
        val first = log.firstOrNull() ?: return null
        if (sinceVersion < first.first - 1) return null
        return log.filter { it.first > sinceVersion }.map { it.second }
    }

    /** A read-only view of the current rows. Later changes never affect it. */
    public fun snapshot(): DataTable {
        shared = true
        return DataTable(names.indices.associate { c -> names[c] to DoubleColumn(arrays[c], 0, rowCount) })
    }

    private fun columnIndex(name: String): Int =
        names.indexOf(name).also { require(it >= 0) { "no column '$name'; the columns are ${names.joinToString()}" } }

    // An append writes past the rows a snapshot can see, so it may reuse the arrays. Any other change copies
    // them first while a snapshot holds them.
    private fun unshare() {
        if (shared) {
            arrays = Array(names.size) { arrays[it].copyOf() }
            shared = false
        }
    }

    private fun ensureCapacity(needed: Int) {
        if (needed <= arrays[0].size) return
        var capacity = arrays[0].size
        while (capacity < needed) capacity *= 2
        arrays = Array(names.size) { arrays[it].copyOf(capacity) }
        shared = false
    }

    private fun record(change: DataChange) {
        version++
        log.add(version to change)
        if (log.size > LOG_LIMIT) log.subList(0, log.size - LOG_LIMIT).clear()
    }

    private companion object {
        const val LOG_LIMIT = 256
    }
}

/** One change to a [PlotData]: [count] rows from [start] were added, inserted, updated or removed. */
public class DataChange internal constructor(
    public val kind: Kind,
    public val start: Int,
    public val count: Int,
) {
    /** What happened to the rows. */
    public enum class Kind {
        /** Rows were added at the end. */
        Append,

        /** Rows were inserted. */
        Insert,

        /** Rows got new values. */
        Update,

        /** Rows were removed. */
        Remove,

        /** Every row was removed. [start] and [count] are 0. */
        Reset,
    }

    override fun equals(other: Any?): Boolean =
        other is DataChange && other.kind == kind && other.start == start && other.count == count

    override fun hashCode(): Int = (kind.hashCode() * 31 + start) * 31 + count

    override fun toString(): String = "DataChange($kind, start=$start, count=$count)"
}
