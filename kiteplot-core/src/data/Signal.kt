/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */
@file:OptIn(ExperimentalAtomicApi::class, ExperimentalTime::class)

package io.github.yuroyami.kiteplot.data

import io.github.yuroyami.kiteplot.lod.CountGrid
import io.github.yuroyami.kiteplot.lod.SignalCounts
import io.github.yuroyami.kiteplot.lod.SignalIndex
import io.github.yuroyami.kiteplot.pipeline.timeOf
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Samples at even steps, such as audio, vibration or a sensor log. It stores one float for each sample and no x, so
 * 500 million samples need 2 GB, and a plot of them adds about 3% to that.
 *
 * Sample i is at [start] + i × [step]. A NaN sample is a gap. The signal reads [samples] in place, so do not change the
 * array while a plot uses it. A signal is equal only to itself. Make it once for each change of the data, because
 * it reads all samples to make its index.
 */
public class Signal private constructor(
    public val samples: FloatArray, public val start: Double, public val step: Double,
    /** The first time, for a signal on a time axis. */
    internal val startTime: Instant?,
) {
    /** Samples on a number axis. */
    public constructor(samples: FloatArray, start: Double = 0.0, step: Double = 1.0) : this(samples, start, step, null)

    /** Samples on a time axis: the first one at [start], and then one after each [step]. */
    public constructor(samples: FloatArray, start: Instant, step: Duration) :
        this(samples, start.epochSeconds * 1000.0 + start.nanosecondsOfSecond / 1e6, step.inWholeNanoseconds / 1e6, start)

    /** The number of samples. */
    public val size: Int get() = samples.size

    internal val index = SignalIndex(samples)
    internal val counts: SignalCounts by lazy { SignalCounts(samples, index) }
    private val grids = AtomicReference<List<CountGrid>>(emptyList())

    init {
        require(samples.isNotEmpty()) { "a signal needs at least one sample" }
        require(start.isFinite() && step.isFinite() && step > 0.0) { "a signal needs a finite start and a step above 0, got $start and $step" }
    }

    /** The x of sample [i], in epoch milliseconds on a time axis. */
    internal fun xAt(i: Int): Double = start + i * step

    /** The counts of the samples [from] until [to] in cells of 2^[shift] samples and [rowHeight] value units. It keeps the last few grids. */
    internal fun countsIn(from: Int, to: Int, shift: Int, rowHeight: Double, low: Double, high: Double): CountGrid {
        val kept = grids.load()
        val same = kept.firstOrNull { it.shift == shift && it.rowHeight == rowHeight }
        val grid = counts.grid(from, to, shift, rowHeight, low, high, same)
        // Two plots can draw at once. When both write, one grid is lost and gets counted again.
        if (grid !== same) grids.store((listOf(grid) + kept.filter { it !== same }).take(KEPT))
        return grid
    }

    /** The first, the lowest, the highest and the last sample, in x order. The axes and the summary read them. */
    internal fun outline(): DataTable {
        val q = FloatArray(2)
        index.query(0, size, q)
        val rows = (if (q[0] <= q[1]) listOf(0, index.find(q[0], true), index.find(q[1], false), size - 1) else listOf(0, size - 1)).sorted()
        val x = if (startTime == null) DoubleColumn(DoubleArray(rows.size) { xAt(rows[it]) })
        // Nanoseconds reach from 1677 to 2262, so a signal in whole milliseconds counts in those.
        else if (start == kotlin.math.floor(start) && step == kotlin.math.floor(step)) InstantColumn(LongArray(rows.size) { xAt(rows[it]).toLong() }, EpochUnit.Milliseconds)
        else InstantColumn(LongArray(rows.size) { timeOf(xAt(rows[it]), EpochUnit.Nanoseconds) }, EpochUnit.Nanoseconds)
        return DataTable.of("x" to x, "y" to DoubleColumn(DoubleArray(rows.size) { samples[rows[it]].toDouble() }))
    }

    override fun toString(): String = "Signal(${samples.size} samples from ${startTime ?: start})"

    private companion object {
        const val KEPT = 4
    }
}
