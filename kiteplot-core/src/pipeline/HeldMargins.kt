/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

/**
 * Keeps the margins around a plot area calm while the reader zooms or pans. Labels get longer and shorter on the way, and without
 * this the plot area would jump under the finger. A margin still grows at once, so no label is cut.
 */
internal class HeldMargins {
    // The margins that the way back starts from.
    private var widest: FloatArray? = null
    private var heldFor: Any? = null

    /**
     * The margins to use when the labels need [needed]. A [hold] of 1 keeps the widest margins since the hold began, 0 follows
     * the labels, and a value between is on the way back. [before] is what the last frame had. Another [key], such as another size, starts again.
     */
    fun of(needed: FloatArray, hold: Float, key: Any, before: FloatArray?): FloatArray {
        if (hold <= 0f) {
            widest = null
            return needed
        }
        if (heldFor != key) widest = null
        heldFor = key
        val last = before?.takeIf { it.size == needed.size } ?: needed
        val now = if (hold >= 1f) FloatArray(needed.size) { maxOf(last[it], needed[it]) } else widest ?: last
        widest = now
        return FloatArray(needed.size) { if (now[it] > needed[it]) needed[it] + (now[it] - needed[it]) * hold else needed[it] }
    }
}
