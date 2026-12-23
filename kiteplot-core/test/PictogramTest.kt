/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalKitePlotApi::class)

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PictogramTest {
    private val square = doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0)

    @Test
    fun aCutKeepsTheLeftPart() {
        assertContentEquals(square, cutRight(square, 1.0))
        assertEquals(0, cutRight(square, -0.5).size)
        val left = cutRight(square, 0.25)
        assertEquals(setOf(0.0 to 0.0, 0.25 to 0.0, 0.25 to 1.0, 0.0 to 1.0), left.toList().chunked(2) { it[0] to it[1] }.toSet())
    }

    @Test
    fun oneAxisCanHideItsGridLines() {
        fun lines(hide: Boolean) = PlotPipeline().frame(plot { line(listOf(1.0, 2.0, 3.0), { it }, { it }); if (hide) yAxis { hideGrid() } }, 300f, 200f)
            .scene.layers.first { it.id == "grid" }.items.size
        assertEquals(lines(false) - 1, lines(true))
    }

    @Test
    fun eachRowSaysItsWholeValue() {
        val data = listOf("Bus" to 30.0, "Bike" to 25.0, "Bus" to 5.0)
        val frame = PlotPipeline().frame(plot { pictogram(data, { it.second }, { it.first }, unit = 10.0) }, 400f, 200f)
        assertEquals(listOf("Bus: 35", "Bike: 25"), frame.marks.map { it.text })
        assertFailsWith<IllegalArgumentException> { plot { pictogram(data, { it.second }, { it.first }, unit = 0.0) } }
        assertFailsWith<IllegalArgumentException> { plot { pictogram(data, { it.second }, { it.first }, unit = 0.001) } }
    }
}
