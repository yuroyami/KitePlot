/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalKitePlotApi::class)

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WaffleTest {
    @Test
    fun theSquaresAlwaysFillTheGrid() {
        assertEquals(listOf(34, 33, 33), apportion(doubleArrayOf(1.0, 1.0, 1.0), 100))
        assertEquals(listOf(0, 0), apportion(doubleArrayOf(0.0, 0.0), 100))
        val rnd = Random(2)
        repeat(300) {
            val values = DoubleArray(rnd.nextInt(1, 30)) { rnd.nextDouble() * rnd.nextInt(0, 3) }
            if (values.sum() == 0.0) return@repeat
            val counts = apportion(values, 100)
            assertEquals(100, counts.sum())
            for (i in values.indices) assertTrue(kotlin.math.abs(counts[i] - values[i] / values.sum() * 100) < 1)
        }
    }

    @Test
    fun rowsOfOneCategoryCountTogether() {
        val data = listOf("a" to 30.0, "b" to 50.0, "a" to 20.0)
        val frame = PlotPipeline().frame(plot { waffle(data, { it.second }, { it.first }) }, 400f, 300f)
        assertEquals(listOf("a: 50%", "b: 50%"), frame.marks.map { it.text })
        assertEquals(listOf("a", "b"), frame.legend.map { it.label.toString() })
        assertFailsWith<IllegalArgumentException> { plot { waffle(data, { -1.0 }, { it.first }) } }
    }
}
