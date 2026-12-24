/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.color.Colormap
import kotlin.math.ln
import kotlin.math.min

/** The colors of a density image, from how many rows share each cell. An empty cell stays clear. */
internal object CountColors {
    fun of(counts: IntArray, colormap: Colormap, norm: ColorNorm): IntArray? {
        var most = 0
        for (c in counts) if (c > most) most = c
        if (most == 0) return null
        val share: (Int) -> Double = when (norm) {
            ColorNorm.Linear -> { c -> c.toDouble() / most }
            ColorNorm.Log -> { val top = ln(1.0 + most); { c -> ln(1.0 + c) / top } }
            // The share of the filled cells that hold no more rows than this one.
            ColorNorm.EqualHistogram -> {
                val sorted = counts.filter { it > 0 }.toIntArray().also { it.sort() };
                { c -> endOf(sorted, c).toDouble() / sorted.size }
            }
        }
        fun color(c: Int) = if (c == 0) 0 else colormap.map(share(c)).argb
        // One color per count, up to a limit, so most cells are a table lookup.
        val table = IntArray(min(min(most, TABLE), counts.size) + 1) { color(it) }
        return IntArray(counts.size) { k -> counts[k].let { if (it < table.size) table[it] else color(it) } }
    }

    // How many values of [sorted] are not above [v].
    private fun endOf(sorted: IntArray, v: Int): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] <= v) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private const val TABLE = 65_536
}
