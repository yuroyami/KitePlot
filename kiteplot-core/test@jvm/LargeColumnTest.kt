/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.pipeline.toScene
import java.lang.management.ManagementFactory
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class LargeColumnTest {
    @Test
    fun aLineOfTenMillionPointsCopiesNoColumn() {
        val n = 10_000_000
        val table = DataTable.of("x" to DoubleColumn(DoubleArray(n) { it.toDouble() }), "y" to DoubleColumn(DoubleArray(n) { sin(it / 1e5) }))
        val beans = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        @Suppress("DEPRECATION")
        val id = Thread.currentThread().id
        val before = beans.getThreadAllocatedBytes(id)
        val scene = plot { line(table, x = "x", y = "y") }.toScene(800f, 400f)
        val bytes = beans.getThreadAllocatedBytes(id) - before
        println("a line of $n points: $bytes bytes")
        assertTrue(scene.layers.any { it.id == "marks" && it.items.isNotEmpty() })
        // One copy of one column takes 80 MB.
        assertTrue(bytes < 40_000_000, "$bytes bytes")
    }
}
