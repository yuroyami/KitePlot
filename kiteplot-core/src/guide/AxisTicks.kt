/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.guide

import io.github.yuroyami.kiteplot.pipeline.PositionScale

/** The ticks of one axis: positions from 0 to 1, their labels, minor positions and a context label. */
internal class AxisTicks(
    val positions: DoubleArray,
    val labels: List<String>,
    val minor: DoubleArray,
    /** A label that all ticks share, such as "Jan 2026" under day ticks. */
    val context: String?,
    /** The data value of each tick: the number, the epoch millis, or the level index of a category. */
    val values: DoubleArray = DoubleArray(0),
    /** The opacity of each tick from 0 to 1 while ticks fade in an animation, or null when all are opaque. */
    val alpha: FloatArray? = null,
) {
    fun withMinors(minor: DoubleArray): AxisTicks = AxisTicks(positions, labels, minor, context, values, alpha)

    fun alphaAt(i: Int): Float = alpha?.get(i) ?: 1f
}

/**
 * Merges the ticks of the two ends of an animation. A tick at both ends slides with the [mixed] scale. A tick at one
 * end only fades: out with [progress] from the start, in with it toward the end.
 */
internal object TickFade {
    fun merge(from: AxisTicks?, to: AxisTicks?, mixed: PositionScale?, progress: Double): AxisTicks? {
        if (from == null || to == null || mixed == null || from.values.size != from.labels.size || to.values.size != to.labels.size) return to
        val p = progress.toFloat()
        val positions = ArrayList<Double>()
        val labels = ArrayList<String>()
        val values = ArrayList<Double>()
        val alpha = ArrayList<Float>()
        // Ticks match by value, because a label can repeat, such as an hour on two days. Categories match by level.
        fun keyOf(ticks: AxisTicks, i: Int): Any = if (mixed is PositionScale.Category) ticks.labels[i] else ticks.values[i]
        fun add(ticks: AxisTicks, i: Int, a: Float) {
            val value = if (mixed is PositionScale.Category) mixed.indexOf(ticks.labels[i]).toDouble() else ticks.values[i]
            if (mixed is PositionScale.Category && value < 0) return
            val pos = mixed.positionOf(value)
            if (pos < -1e-9 || pos > 1 + 1e-9 || a <= 0f) return
            positions += pos; labels += ticks.labels[i]; values += ticks.values[i]; alpha += a
        }
        val inTo = to.labels.indices.mapTo(HashSet()) { keyOf(to, it) }
        for (i in from.labels.indices) if (keyOf(from, i) !in inTo) add(from, i, 1f - p)
        val inFrom = from.labels.indices.mapTo(HashSet()) { keyOf(from, it) }
        for (i in to.labels.indices) add(to, i, if (keyOf(to, i) in inFrom) 1f else p)
        return AxisTicks(positions.toDoubleArray(), labels, DoubleArray(0), if (p < 0.5f) from.context else to.context, values.toDoubleArray(), alpha.toFloatArray())
    }
}
