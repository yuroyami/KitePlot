/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.data

/**
 * One column of plot data.
 *
 * A column is read-only. A column that wraps an array reads it in place and never copies it, so the caller
 * must not change the array while a plot uses it. Use [PlotData] for data that changes.
 */
public abstract class Column internal constructor() {
    /** The number of rows. */
    public abstract val size: Int

    /** True when the value at [index] is missing: NaN, null, or marked invalid. */
    public abstract fun isMissing(index: Int): Boolean
}

/** A column whose values a continuous scale can read as [Double]. */
public abstract class NumericColumn internal constructor() : Column() {
    /** The value at [index] as a [Double]. A missing value is NaN. */
    public abstract fun getDouble(index: Int): Double

    /** Extent, order and spacing of the values. Computed once, on first use. */
    public val stats: ColumnStats by lazy { ColumnStats.of(this) }
}

/** Wraps [length] values of [values] from [offset]. NaN is a missing value. */
public class DoubleColumn(
    private val values: DoubleArray,
    private val offset: Int = 0,
    private val length: Int = values.size - offset,
) : NumericColumn() {
    init {
        checkRange(values.size, offset, length)
    }

    /** The wrapped array when the column covers all of it, for a build that reads it with no copy. Never write to it. */
    internal val whole: DoubleArray? get() = values.takeIf { offset == 0 && length == values.size }

    override val size: Int get() = length
    override fun getDouble(index: Int): Double = values[offset + checkIndex(index, length)]
    override fun isMissing(index: Int): Boolean = getDouble(index).isNaN()
}

/** Wraps [length] values of [values] from [offset]. NaN is a missing value. */
public class FloatColumn(
    private val values: FloatArray,
    private val offset: Int = 0,
    private val length: Int = values.size - offset,
) : NumericColumn() {
    init {
        checkRange(values.size, offset, length)
    }

    override val size: Int get() = length
    override fun getDouble(index: Int): Double = values[offset + checkIndex(index, length)].toDouble()
    override fun isMissing(index: Int): Boolean = values[offset + checkIndex(index, length)].isNaN()
}

/** Wraps [length] values of [values] from [offset]. A row is missing when [validity] marks it so. */
public class IntColumn(
    private val values: IntArray,
    private val offset: Int = 0,
    private val length: Int = values.size - offset,
    private val validity: Validity? = null,
) : NumericColumn() {
    init {
        checkRange(values.size, offset, length)
        require(validity == null || validity.size >= length) { "validity has ${validity?.size} rows, the column has $length" }
    }

    override val size: Int get() = length
    override fun isMissing(index: Int): Boolean = validity?.isValid(checkIndex(index, length)) == false

    /** The value at [index]. A missing row still returns the stored value. */
    public fun getInt(index: Int): Int = values[offset + checkIndex(index, length)]

    override fun getDouble(index: Int): Double = if (isMissing(index)) Double.NaN else getInt(index).toDouble()
}

/** Wraps [length] values of [values] from [offset]. A row is missing when [validity] marks it so. */
public class LongColumn(
    private val values: LongArray,
    private val offset: Int = 0,
    private val length: Int = values.size - offset,
    private val validity: Validity? = null,
) : NumericColumn() {
    init {
        checkRange(values.size, offset, length)
        require(validity == null || validity.size >= length) { "validity has ${validity?.size} rows, the column has $length" }
    }

    override val size: Int get() = length
    override fun isMissing(index: Int): Boolean = validity?.isValid(checkIndex(index, length)) == false

    /** The value at [index]. A missing row still returns the stored value. */
    public fun getLong(index: Int): Long = values[offset + checkIndex(index, length)]

    override fun getDouble(index: Int): Double = if (isMissing(index)) Double.NaN else getLong(index).toDouble()
}

/**
 * Points in time as counts of [unit] since 1970-01-01T00:00Z.
 *
 * [getDouble] loses precision for large nanosecond values. A time scale reads [getEpoch] and subtracts
 * its origin as a [Long] first, so zoom stays exact.
 */
public class InstantColumn(
    private val epoch: LongArray,
    public val unit: EpochUnit = EpochUnit.Milliseconds,
    private val offset: Int = 0,
    private val length: Int = epoch.size - offset,
    private val validity: Validity? = null,
) : NumericColumn() {
    init {
        checkRange(epoch.size, offset, length)
        require(validity == null || validity.size >= length) { "validity has ${validity?.size} rows, the column has $length" }
    }

    override val size: Int get() = length
    override fun isMissing(index: Int): Boolean = validity?.isValid(checkIndex(index, length)) == false

    /** The count of [unit] since the epoch at [index]. */
    public fun getEpoch(index: Int): Long = epoch[offset + checkIndex(index, length)]

    override fun getDouble(index: Int): Double = if (isMissing(index)) Double.NaN else getEpoch(index).toDouble()
}

/** Civil dates as days since 1970-01-01. A row is missing when [validity] marks it so. */
public class DateColumn(
    private val epochDays: IntArray,
    private val offset: Int = 0,
    private val length: Int = epochDays.size - offset,
    private val validity: Validity? = null,
) : NumericColumn() {
    init {
        checkRange(epochDays.size, offset, length)
        require(validity == null || validity.size >= length) { "validity has ${validity?.size} rows, the column has $length" }
    }

    override val size: Int get() = length
    override fun isMissing(index: Int): Boolean = validity?.isValid(checkIndex(index, length)) == false

    /** Days since 1970-01-01 at [index]. */
    public fun getEpochDay(index: Int): Int = epochDays[offset + checkIndex(index, length)]

    override fun getDouble(index: Int): Double = if (isMissing(index)) Double.NaN else getEpochDay(index).toDouble()
}

/**
 * Categories stored as codes into [levels]. A negative code is a missing value.
 *
 * The order of [levels] is the order on the axis.
 */
public class CategoryColumn(
    private val codes: IntArray,
    public val levels: List<String>,
) : Column() {
    init {
        for (c in codes) require(c < levels.size) { "code $c has no level, there are ${levels.size} levels" }
    }

    override val size: Int get() = codes.size
    override fun isMissing(index: Int): Boolean = codes[index] < 0

    /** The code at [index], or -1 when the value is missing. */
    public fun getCode(index: Int): Int = codes[index]

    /** The level at [index], or null when the value is missing. */
    public fun getLevel(index: Int): String? = codes[index].let { if (it < 0) null else levels[it] }
}

/** Text values. Null is a missing value. */
public class StringColumn(private val values: List<String?>) : Column() {
    override val size: Int get() = values.size
    override fun isMissing(index: Int): Boolean = values[index] == null

    /** The value at [index]. */
    public operator fun get(index: Int): String? = values[index]
}

/** Boolean values. A row is missing when [validity] marks it so. */
public class BooleanColumn(
    private val values: BooleanArray,
    private val validity: Validity? = null,
) : Column() {
    init {
        require(validity == null || validity.size >= values.size) { "validity has ${validity?.size} rows, the column has ${values.size}" }
    }

    override val size: Int get() = values.size
    override fun isMissing(index: Int): Boolean = validity?.isValid(index) == false

    /** The value at [index]. A missing row still returns the stored value. */
    public operator fun get(index: Int): Boolean = values[index]
}

/** Values of any type, for marks that read objects such as images. Null is a missing value. */
public class ObjectColumn<T : Any>(private val values: List<T?>) : Column() {
    override val size: Int get() = values.size
    override fun isMissing(index: Int): Boolean = values[index] == null

    /** The value at [index]. */
    public operator fun get(index: Int): T? = values[index]
}

/** The unit of the values of an [InstantColumn]. */
public enum class EpochUnit(
    /** Nanoseconds in one unit. */
    public val nanos: Long,
) {
    Days(86_400_000_000_000L),
    Seconds(1_000_000_000L),
    Milliseconds(1_000_000L),
    Microseconds(1_000L),
    Nanoseconds(1L),
}

/** A bit for each row: set when the row holds a value, clear when it is missing. */
public class Validity(public val size: Int) {
    private val bits = LongArray((size + 63) ushr 6) { -1L }

    /** True when row [index] holds a value. */
    public fun isValid(index: Int): Boolean = (bits[index ushr 6] ushr (index and 63)) and 1L == 1L

    /** Marks row [index] as holding a value or as missing. */
    public fun set(index: Int, valid: Boolean) {
        checkIndex(index, size)
        val mask = 1L shl (index and 63)
        bits[index ushr 6] = if (valid) bits[index ushr 6] or mask else bits[index ushr 6] and mask.inv()
    }

    /** The number of missing rows. */
    public fun missingCount(): Int {
        var n = 0
        for (i in 0 until size) if (!isValid(i)) n++
        return n
    }
}

private fun checkRange(arraySize: Int, offset: Int, length: Int) {
    require(offset >= 0 && length >= 0 && offset + length <= arraySize) {
        "offset $offset and length $length do not fit an array of $arraySize"
    }
}

internal fun checkIndex(index: Int, size: Int): Int {
    if (index < 0 || index >= size) throw IndexOutOfBoundsException("index $index, size $size")
    return index
}
