/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.dataframe

import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.data.BooleanColumn
import io.github.yuroyami.kiteplot.data.CategoryColumn
import io.github.yuroyami.kiteplot.data.DateColumn
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.InstantColumn
import io.github.yuroyami.kiteplot.data.LongColumn
import io.github.yuroyami.kiteplot.data.ObjectColumn
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.render.svg.toSvg
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import org.jetbrains.kotlinx.dataframe.api.columnOf
import org.jetbrains.kotlinx.dataframe.api.dataFrameOf
import org.jetbrains.kotlinx.dataframe.api.group
import org.jetbrains.kotlinx.dataframe.api.into
import org.jetbrains.kotlinx.dataframe.api.rows

class DataFrameTableTest {
    private enum class Size { Small, Large }

    private val frame = dataFrameOf(
        "day" to listOf(LocalDate(2026, 1, 1), LocalDate(2026, 1, 2), LocalDate(2026, 1, 3)),
        "region" to listOf("north", "south", "north"),
        "total" to listOf(3.5, null, 8.0),
    )

    @Test
    fun eachTypeGetsItsColumn() {
        assertIs<DoubleColumn>(columnOf(1.5, 2.5).toPlotColumn())
        assertIs<DoubleColumn>(columnOf<Number>(1, 2.5).toPlotColumn())
        assertIs<BooleanColumn>(columnOf(true, false).toPlotColumn())
        assertIs<DateColumn>(columnOf(java.time.LocalDate.of(2026, 1, 1)).toPlotColumn())
        assertIs<ObjectColumn<*>>(columnOf<Any>(1, "a").toPlotColumn())
        // The levels of an enum keep the order of the enum.
        assertEquals(listOf("Small", "Large"), assertIs<CategoryColumn>(columnOf(Size.Large, Size.Small).toPlotColumn()).levels)
        // A Double can not hold this number.
        assertEquals(9_007_199_254_740_993L, assertIs<LongColumn>(columnOf(9_007_199_254_740_993L).toPlotColumn()).getLong(0))
    }

    @Test
    fun everyKindOfTimeIsTheSameInstant() {
        val utc = java.time.ZoneOffset.UTC
        val at = java.time.LocalDateTime.of(2026, 1, 1, 12, 0)
        val same = listOf<Any>(at, at.atOffset(utc), at.atZone(utc), at.toInstant(utc), java.util.Date.from(at.toInstant(utc)), kotlin.time.Instant.parse("2026-01-01T12:00:00Z"))
        val column = assertIs<InstantColumn>(columnOf(*same.toTypedArray()).toPlotColumn())
        assertEquals(setOf(1_767_268_800_000L), (0 until column.size).map { column.getEpoch(it) }.toSet())
    }

    @Test
    fun nullIsAMissingValue() {
        val table = frame.toDataTable()
        assertEquals(listOf("day", "region", "total"), table.names)
        assertEquals(listOf(false, true, false), (0..2).map { table["total"].isMissing(it) })
    }

    @Test
    fun aGroupedColumnHasThePathAsName() {
        val grouped = frame.group("region", "total").into("sale").toDataTable()
        assertEquals(listOf("day", "sale/region", "sale/total"), grouped.names)
    }

    @Test
    fun aFrameDrawsByColumnNameAndByRow() {
        val byName = plot { line(frame.toDataTable(), x = "day", y = "total") }.toSvg(300f, 200f)
        // A column name is the title of its axis, a lambda gives none.
        val byRow = plot {
            line(frame.rows().toList(), x = { it["day"] as LocalDate }, y = { it["total"] as Double? })
            xAxis { title = "day" }
            yAxis { title = "total" }
        }.toSvg(300f, 200f)
        assertTrue("<path" in byName)
        assertEquals(byRow, byName)
        assertTrue("north" in plot { bar(frame.toDataTable(), x = "region", y = "total") }.toSvg(300f, 200f))
    }
}
