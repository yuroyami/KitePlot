/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.Columns
import io.github.yuroyami.kiteplot.data.DataChange
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.LongColumn
import io.github.yuroyami.kiteplot.data.PlotData
import io.github.yuroyami.kiteplot.data.Validity
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DataTest {
    @Test
    fun aDoubleColumnReadsTheArrayInPlace() {
        val values = doubleArrayOf(1.0, 2.0, 3.0)
        val column = DoubleColumn(values)
        // The column sees a change to the array, which proves it holds no copy.
        values[1] = 42.0
        assertEquals(42.0, column.getDouble(1))
    }

    @Test
    fun anOffsetColumnReadsOnlyItsSlice() {
        val column = DoubleColumn(doubleArrayOf(9.0, 1.0, 2.0, 9.0), offset = 1, length = 2)
        assertEquals(2, column.size)
        assertEquals(1.0, column.getDouble(0))
        assertFailsWith<IndexOutOfBoundsException> { column.getDouble(2) }
    }

    @Test
    fun statsFindExtentOrderAndSteps() {
        val s = DoubleColumn(doubleArrayOf(0.0, 0.5, 1.0, 1.5, 2.0)).stats
        assertEquals(0.0, s.min)
        assertEquals(2.0, s.max)
        assertTrue(s.isSorted)
        assertEquals(0.5, s.uniformStep)

        val gaps = DoubleColumn(doubleArrayOf(3.0, Double.NaN, 1.0, Double.POSITIVE_INFINITY)).stats
        assertEquals(1, gaps.missingCount)
        assertEquals(1, gaps.infiniteCount)
        assertEquals(2, gaps.finiteCount)
        assertFalse(gaps.isSorted)
        assertNull(gaps.uniformStep)
    }

    @Test
    fun aUniformStepIsFoundOnEpochMilliseconds() {
        val start = 1_767_225_600_000.0
        val s = DoubleColumn(DoubleArray(1000) { start + it * 1000.0 }).stats
        assertEquals(1000.0, s.uniformStep)
    }

    @Test
    fun anEmptyColumnHasNoExtent() {
        val s = DoubleColumn(DoubleArray(0)).stats
        assertFalse(s.hasExtent)
        assertTrue(s.min.isNaN())
    }

    @Test
    fun validityMarksMissingRows() {
        val v = Validity(70)
        v.set(3, false)
        v.set(69, false)
        val column = LongColumn(LongArray(70) { it.toLong() }, validity = v)
        assertTrue(column.isMissing(3))
        assertTrue(column.isMissing(69))
        assertFalse(column.isMissing(4))
        assertTrue(column.getDouble(3).isNaN())
        assertEquals(2, v.missingCount())
    }

    private enum class Size { Small, Medium, Large }

    @Test
    fun categoriesKeepFirstAppearanceOrEnumOrder() {
        val months = Columns.categories(listOf("Mar", "Jan", "Mar", null, "Feb")) { it }
        assertEquals(listOf("Mar", "Jan", "Feb"), months.levels)
        assertEquals(-1, months.getCode(3))
        assertNull(months.getLevel(3))

        val sizes = Columns.categories(listOf(Size.Large, Size.Small)) { it }
        assertEquals(listOf("Small", "Large"), sizes.levels)
    }

    @Test
    fun accessorsMarkNullAsMissing() {
        data class Row(val v: Long?)
        val column = Columns.longs(listOf(Row(1), Row(null), Row(3))) { it.v }
        assertTrue(column.isMissing(1))
        assertEquals(3.0, column.getDouble(2))
    }

    @Test
    fun aTableRejectsColumnsOfDifferentLength() {
        assertFailsWith<IllegalArgumentException> {
            DataTable.of("x" to DoubleColumn(DoubleArray(3)), "y" to DoubleColumn(DoubleArray(4)))
        }
        val table = DataTable.of("date" to DoubleColumn(DoubleArray(2)), "steps" to DoubleColumn(DoubleArray(2)))
        assertEquals(listOf("date", "steps"), table.names)
        assertFailsWith<NoSuchElementException> { table["missing"] }
    }

    @Test
    fun aSnapshotNeverChangesAfterwards() {
        val data = PlotData("x", "y")
        data.append(1.0, 10.0)
        data.append(2.0, 20.0)
        val before = data.snapshot()
        data.append(3.0, 30.0)
        data.update(0, "y", 99.0)
        data.remove(1)
        val x = before["x"] as DoubleColumn
        val y = before["y"] as DoubleColumn
        assertEquals(2, before.rowCount)
        assertEquals(listOf(1.0, 2.0), (0 until 2).map { x.getDouble(it) })
        assertEquals(listOf(10.0, 20.0), (0 until 2).map { y.getDouble(it) })

        val after = data.snapshot()
        val ay = after["y"] as DoubleColumn
        assertEquals(listOf(99.0, 30.0), (0 until after.rowCount).map { ay.getDouble(it) })
    }

    @Test
    fun changesAreRecordedWithVersions() {
        val data = PlotData("v")
        data.appendAll(doubleArrayOf(1.0, 2.0, 3.0))
        val v = data.version
        data.insert(0, 0.0)
        data.remove(3)
        assertEquals(
            listOf(DataChange.Kind.Insert, DataChange.Kind.Remove),
            data.changesSince(v)!!.map { it.kind },
        )
        assertEquals(emptyList(), data.changesSince(data.version))
        val col = data.snapshot()["v"] as DoubleColumn
        assertContentEquals(doubleArrayOf(0.0, 1.0, 2.0), DoubleArray(col.size) { col.getDouble(it) })
    }

    @Test
    fun anOldVersionPastTheLogGivesNull() {
        val data = PlotData("v")
        repeat(300) { data.append(it.toDouble()) }
        assertNull(data.changesSince(1))
    }
}
