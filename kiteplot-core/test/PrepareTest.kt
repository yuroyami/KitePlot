/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.startCoroutine
import kotlin.coroutines.suspendCoroutine
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

@OptIn(ExperimentalKitePlotApi::class)
class PrepareTest {
    private val n = 1_000_000
    private val rows = List(n) { it }

    private fun line() = plot { line(rows, x = { it.toDouble() }, y = { sin(it / 5_000.0) + (it % 97) / 500.0 }) }

    /** Runs a build step by step. [during] runs in each pause. Returns the pauses and the share of the time that the longest step took. */
    private fun PlotPipeline.prepareIn(spec: PlotSpec, during: () -> Unit = {}): Pair<Int, Double> {
        var next: Continuation<Unit>? = null
        var result: Result<Unit>? = null
        suspend { prepare(spec) { suspendCoroutine { next = it } } }.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
        var pauses = 0
        var longest = 0.0
        var total = 0.0
        while (result == null) {
            during()
            pauses++
            val c = next!!
            val start = TimeSource.Monotonic.markNow()
            c.resume(Unit)
            val ms = start.elapsedNow().inWholeMicroseconds / 1e3
            longest = maxOf(longest, ms)
            total += ms
        }
        result!!.getOrThrow()
        return pauses to longest / total
    }

    @Test
    fun aPreparedPlotIsTheSameAndTheFrameBuildsNothing() {
        val spec = line()
        val pipeline = PlotPipeline()
        pipeline.prepareIn(spec)
        assertEquals(1, pipeline.buildRuns)
        val scene = pipeline.scene(spec, 640f, 400f)
        assertEquals(1, pipeline.buildRuns, "the frame uses the prepared build")
        assertEquals(PlotPipeline().scene(spec, 640f, 400f).dump(), scene.dump())
        pipeline.prepareIn(spec)
        assertEquals(1, pipeline.buildRuns, "a second call finds the build")
    }

    @Test
    fun theStepsOfAMillionRowsAreShort() {
        val runs = List(4) { PlotPipeline().prepareIn(line()) }
        val longest = runs.drop(1).minOf { it.second }
        println("prepare a line of 1,000,000 rows: ${runs.last().first} pauses, longest step $longest of the time")
        assertTrue(runs.all { it.first > 3 * n / 4096 })
        // A share of the time, because a limit in milliseconds fails on a slow machine.
        assertTrue(longest < 0.25, "longest step $longest of the time")
    }

    @Test
    fun anotherPlotDrawsDuringThePauses() {
        val small = plot { line(listOf(1, 3, 2), x = { it.toDouble() }, y = { it.toDouble() }) }
        val pipeline = PlotPipeline()
        val before = pipeline.scene(small, 640f, 400f).dump()
        val spec = line()
        pipeline.prepareIn(spec) { assertEquals(small, pipeline.frame(small, 640f, 400f).spec) }
        assertEquals(before, pipeline.scene(small, 640f, 400f).dump())
        pipeline.scene(spec, 640f, 400f)
        assertEquals(2, pipeline.buildRuns)
    }
}
