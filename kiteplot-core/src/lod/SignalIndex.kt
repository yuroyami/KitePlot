/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.lod

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The lowest and the highest value of any range of [samples], from a pyramid that adds about 3% to their memory. NaN values are left out. */
internal class SignalIndex(private val samples: FloatArray) {
    private val lows = ArrayList<FloatArray>()
    private val highs = ArrayList<FloatArray>()

    init {
        var count = (samples.size + BLOCK - 1) ushr BLOCK_BITS
        val lo = FloatArray(count)
        val hi = FloatArray(count)
        for (b in 0 until count) {
            var l = Float.POSITIVE_INFINITY
            var h = Float.NEGATIVE_INFINITY
            for (i in b shl BLOCK_BITS until min(samples.size.toLong(), (b + 1L) shl BLOCK_BITS).toInt()) {
                val v = samples[i]
                if (v < l) l = v
                if (v > h) h = v
            }
            lo[b] = l
            hi[b] = h
        }
        lows += lo
        highs += hi
        while (count > FANOUT) {
            val below = lows.last()
            val above = highs.last()
            count = (count + FANOUT - 1) ushr FANOUT_BITS
            lows += FloatArray(count) { b -> var l = Float.POSITIVE_INFINITY; for (k in b * FANOUT until min(below.size, (b + 1) * FANOUT)) l = min(l, below[k]); l }
            highs += FloatArray(count) { b -> var h = Float.NEGATIVE_INFINITY; for (k in b * FANOUT until min(above.size, (b + 1) * FANOUT)) h = max(h, above[k]); h }
        }
    }

    /** Writes the lowest and the highest value of the samples [from] until [to] into [out]. The lowest is above the highest when all are missing. */
    fun query(from: Int, to: Int, out: FloatArray) {
        var l = Float.POSITIVE_INFINITY
        var h = Float.NEGATIVE_INFINITY
        var i = from
        while (i < to) {
            if (i and (BLOCK - 1) != 0 || to - i < BLOCK) {
                val v = samples[i++]
                if (v < l) l = v
                if (v > h) h = v
                continue
            }
            // The largest block that starts here and ends inside of the range.
            var level = 0
            var bits = BLOCK_BITS
            while (level + 1 < lows.size && bits + FANOUT_BITS < 31 && i and ((1 shl (bits + FANOUT_BITS)) - 1) == 0 && to - i >= 1 shl (bits + FANOUT_BITS)) {
                level++
                bits += FANOUT_BITS
            }
            l = min(l, lows[level][i ushr bits])
            h = max(h, highs[level][i ushr bits])
            i += 1 shl bits
        }
        out[0] = l
        out[1] = h
    }

    /** The first sample with the value [value], which must be the lowest or the highest one of all. */
    fun find(value: Float, isLow: Boolean): Int {
        val level = if (isLow) lows[0] else highs[0]
        val b = level.indexOfFirst { it == value }
        if (b < 0) return -1
        var i = b shl BLOCK_BITS
        while (samples[i] != value) i++
        return i
    }

    private companion object {
        const val BLOCK_BITS = 6
        const val BLOCK = 1 shl BLOCK_BITS
        const val FANOUT_BITS = 4
        const val FANOUT = 1 shl FANOUT_BITS
    }
}

/**
 * How many samples share each cell. Column c holds the samples from c × 2^[shift], and row r the values from r × [rowHeight].
 * The cells sit at the same samples and values in every view, so the next view can use them again.
 */
internal class CountGrid(
    val shift: Int, val rowHeight: Double,
    val firstColumn: Int, val columns: Int,
    val firstRow: Long, val rows: Int,
    /** Column by column, from the lowest row. */
    val counts: IntArray,
) {
    fun at(column: Int, row: Long): Int = counts[(column - firstColumn) * rows + (row - firstRow).toInt()]
}

/** Counts samples into a [CountGrid]. */
internal class SignalCounts(private val samples: FloatArray, private val index: SignalIndex) {
    /** How many samples the calls counted one by one. A test reads it. */
    var read: Long = 0L
        private set

    // For wide views: the counts of each block of samples, in fine rows over all values. It adds about 3% to the memory of the samples.
    private class Blocks(val rowHeight: Double, val firstRow: Long, val rows: Int, val counts: ShortArray)

    private val blocks: Blocks? by lazy {
        val q = FloatArray(2)
        index.query(0, samples.size, q)
        if (q[0] > q[1] || q[0].isInfinite() || q[1].isInfinite()) return@lazy null
        val h = powerBelow(maxOf((q[1].toDouble() - q[0]) / (BLOCK_ROWS / 2), max(abs(q[0]), abs(q[1])) * 1e-9, 1e-60))
        val first = floor(q[0] / h).toLong()
        val rows = (floor(q[1] / h).toLong() - first + 1).toInt()
        val n = ((samples.size - 1) ushr BLOCK_BITS) + 1
        val out = ShortArray(n * rows)
        for (i in samples.indices) {
            val v = samples[i]
            if (!v.isNaN()) out[(i ushr BLOCK_BITS) * rows + (floor(v / h).toLong() - first).toInt()]++
        }
        Blocks(h, first, rows, out)
    }

    /**
     * The cells that hold the samples [from] until [to] and the values [low] to [high]. It takes the columns that [old] already has.
     * In a wide view with rows finer than the counts of the blocks, the rows are higher than [rowHeight].
     */
    fun grid(from: Int, to: Int, shift: Int, rowHeight: Double, low: Double, high: Double, old: CountGrid?): CountGrid {
        val c0 = from ushr shift
        val c1 = (to - 1) ushr shift
        val r0 = floor(low / rowHeight).toLong()
        val r1 = floor(high / rowHeight).toLong()
        val covers = old != null && old.firstRow <= r0 && old.firstRow + old.rows > r1
        if (covers && old.firstColumn <= c0 && old.firstColumn + old.columns > c1) return old
        if (shift >= BLOCK_BITS) blocks?.let { b ->
            if (rowHeight >= b.rowHeight) return fromBlocks(b, c0, c1, shift, rowHeight, r0, r1)
            if ((high - low) / b.rowHeight >= ENOUGH_ROWS) return fromBlocks(b, c0, c1, shift, b.rowHeight, floor(low / b.rowHeight).toLong(), floor(high / b.rowHeight).toLong())
        }
        // Some room above and below, so a small move up or down needs no new count.
        val room = if (covers) 0L else (r1 - r0) / 4
        val firstRow = if (covers) old.firstRow else r0 - room
        val rows = if (covers) old.rows else (r1 - r0 + 1 + 2 * room).toInt()
        val columns = c1 - c0 + 1
        val out = IntArray(columns * rows)
        for (c in c0..c1) {
            val base = (c - c0) * rows
            if (covers && c >= old.firstColumn && c < old.firstColumn + old.columns) {
                val start = (c - old.firstColumn) * rows
                old.counts.copyInto(out, base, start, start + rows)
                continue
            }
            val end = min(samples.size.toLong(), (c + 1L) shl shift).toInt()
            for (i in (c shl shift) until end) {
                val v = samples[i]
                if (v.isNaN() || v.isInfinite()) continue
                val r = floor(v / rowHeight) - firstRow
                if (r >= 0 && r < rows) out[base + r.toInt()]++
            }
            read += end - (c shl shift)
        }
        return CountGrid(shift, rowHeight, c0, columns, firstRow, rows, out)
    }

    private fun fromBlocks(b: Blocks, c0: Int, c1: Int, shift: Int, rowHeight: Double, r0: Long, r1: Long): CountGrid {
        val rows = (r1 - r0 + 1).toInt()
        val columns = c1 - c0 + 1
        val out = IntArray(columns * rows)
        val perColumn = 1 shl (shift - BLOCK_BITS)
        val target = IntArray(b.rows) { k -> (floor((b.firstRow + k) * b.rowHeight / rowHeight).toLong() - r0).let { if (it in 0 until rows) it.toInt() else -1 } }
        val total = b.counts.size / b.rows
        for (c in c0..c1) for (k in c * perColumn until min(total, (c + 1) * perColumn)) {
            for (r in 0 until b.rows) if (target[r] >= 0) out[(c - c0) * rows + target[r]] += b.counts[k * b.rows + r].toInt()
        }
        return CountGrid(shift, rowHeight, c0, columns, r0, rows, out)
    }

    companion object {
        /** The largest power of two that is not above [v]. Rows of this height divide each other, so counts can be added up. */
        fun powerBelow(v: Double): Double {
            var p = 1.0
            while (p > v) p /= 2
            while (p * 2 <= v) p *= 2
            return p
        }

        const val BLOCK_BITS = 14
        private const val BLOCK_ROWS = 1024
        private const val ENOUGH_ROWS = 128
    }
}
