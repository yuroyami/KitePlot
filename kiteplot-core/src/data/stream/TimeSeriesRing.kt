/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */
@file:OptIn(ExperimentalAtomicApi::class)

package io.github.yuroyami.kiteplot.data.stream

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * A ring buffer of samples for live plots, such as telemetry, audio or sensor data.
 *
 * Each sample has a time and one value per channel. Each sample also has a sequence number: the count of
 * samples written before it. The number never repeats, so it can serve as a key.
 *
 * One thread writes and one thread reads. The writer never blocks. When the ring is full, a new sample
 * overwrites the oldest one. Times must not go down. A reader skips the oldest [BLOCK] samples of a full ring, because the
 * writer may overwrite them during the read.
 *
 * The ring keeps the min and max of each block of [BLOCK] samples, so [minMax] reads a long window in about
 * one step per block instead of one step per sample.
 */
public class TimeSeriesRing(capacity: Int, public val channels: Int = 1) {
    /** The number of samples that can be read once the ring is full: the requested number, rounded up to whole blocks. */
    public val capacity: Int

    private val times: LongArray
    private val values: FloatArray
    private val blockMin: FloatArray
    private val blockMax: FloatArray
    private val blocks: Int
    private val slots: Int
    private val written = AtomicLong(0L)

    init {
        require(capacity > 0) { "capacity must be positive, got $capacity" }
        require(channels > 0) { "channels must be positive, got $channels" }
        // One block more than a reader sees, so the writer never overwrites a sample that is being read.
        blocks = (capacity + BLOCK - 1) / BLOCK + 1
        this.capacity = (blocks - 1) * BLOCK
        slots = blocks * BLOCK
        times = LongArray(slots)
        values = FloatArray(slots * channels)
        blockMin = FloatArray(blocks * channels)
        blockMax = FloatArray(blocks * channels)
    }

    /** The number of samples written so far. The next sample gets this sequence number. */
    public val count: Long get() = written.load()

    /** The sequence number of the oldest sample still in the ring. */
    public val oldest: Long get() = maxOf(0L, written.load() - capacity)

    /** Writes one sample with one value for each channel, from [samples] at [offset]. */
    public fun append(time: Long, samples: FloatArray, offset: Int = 0) {
        val seq = written.load()
        val slot = (seq % slots).toInt()
        times[slot] = time
        val block = slot / BLOCK
        val first = slot % BLOCK == 0
        for (c in 0 until channels) {
            val v = samples[offset + c]
            values[slot * channels + c] = v
            val b = block * channels + c
            // The first sample of a block starts its min and max again. NaN is left out of both.
            if (first) { blockMin[b] = Float.POSITIVE_INFINITY; blockMax[b] = Float.NEGATIVE_INFINITY }
            if (v < blockMin[b]) blockMin[b] = v
            if (v > blockMax[b]) blockMax[b] = v
        }
        written.store(seq + 1)
    }

    /** Writes one sample of a ring with one channel. */
    public fun append(time: Long, value: Float) {
        require(channels == 1) { "this ring has $channels channels: use append(time, samples)" }
        val seq = written.load()
        val slot = (seq % slots).toInt()
        times[slot] = time
        values[slot] = value
        val block = slot / BLOCK
        if (slot % BLOCK == 0) { blockMin[block] = Float.POSITIVE_INFINITY; blockMax[block] = Float.NEGATIVE_INFINITY }
        if (value < blockMin[block]) blockMin[block] = value
        if (value > blockMax[block]) blockMax[block] = value
        written.store(seq + 1)
    }

    /** The time of sample [seq]. It must be from [oldest] to [count] - 1. */
    public fun timeAt(seq: Long): Long = times[(seq % slots).toInt()]

    /** The value of sample [seq] in [channel]. */
    public fun valueAt(seq: Long, channel: Int = 0): Float = values[(seq % slots).toInt() * channels + channel]

    /** The sequence number of the first sample at [time] or later, or [count] when there is none. */
    public fun seqAt(time: Long): Long {
        var lo = safeOldest(written.load())
        var hi = written.load()
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (timeAt(mid) < time) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /**
     * Splits the time window from [from] to [to] into [bins] equal bins and writes the min and max of
     * [channel] in each bin to [outMin] and [outMax]. A bin with no sample gets NaN. It allocates nothing, so a
     * plot can call it on each frame.
     *
     * @return the sequence number of the newest sample that was read, or -1 when the window had none.
     */
    public fun minMax(channel: Int, from: Long, to: Long, bins: Int, outMin: FloatArray, outMax: FloatArray): Long {
        require(to > from && bins > 0 && outMin.size >= bins && outMax.size >= bins) { "a window needs to > from and room for $bins bins" }
        for (b in 0 until bins) { outMin[b] = Float.NaN; outMax[b] = Float.NaN }
        val end = written.load()
        val start = seqAt(from)
        var seq = start
        var last = -1L
        val span = (to - from).toDouble()
        while (seq < end) {
            val t = timeAt(seq)
            if (t >= to) break
            val bin = ((t - from) / span * bins).toInt().coerceIn(0, bins - 1)
            val slot = (seq % slots).toInt()
            // A whole block inside one bin uses its min and max: one step for BLOCK samples.
            if (slot % BLOCK == 0 && seq + BLOCK <= end) {
                val lastT = timeAt(seq + BLOCK - 1)
                if (lastT < to && ((lastT - from) / span * bins).toInt().coerceIn(0, bins - 1) == bin) {
                    val k = (slot / BLOCK) * channels + channel
                    take(bin, blockMin[k], blockMax[k], outMin, outMax)
                    last = seq + BLOCK - 1
                    seq += BLOCK
                    continue
                }
            }
            val v = values[slot * channels + channel]
            take(bin, v, v, outMin, outMax)
            last = seq
            seq++
        }
        // Samples that the writer overwrote while this ran are not trusted: their bins are dropped.
        val lost = safeOldest(written.load())
        if (lost > start) {
            val edge = ((timeAt(lost) - from) / span * bins).toInt().coerceAtMost(bins - 1)
            for (b in 0..edge) { outMin[b] = Float.NaN; outMax[b] = Float.NaN }
        }
        return last
    }

    private fun take(bin: Int, lo: Float, hi: Float, outMin: FloatArray, outMax: FloatArray) {
        if (lo.isNaN() || hi.isNaN() || lo > hi) return
        if (outMin[bin].isNaN() || lo < outMin[bin]) outMin[bin] = lo
        if (outMax[bin].isNaN() || hi > outMax[bin]) outMax[bin] = hi
    }

    // The oldest sample that the writer cannot overwrite before a reader is done with it.
    private fun safeOldest(end: Long): Long = maxOf(0L, end - capacity)

    public companion object {
        /** The number of samples in each block of the min and max summary. */
        public const val BLOCK: Int = 64
    }
}
