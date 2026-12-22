/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.guide

import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.scale.LogTransform
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.format.TimeFormat
import io.github.yuroyami.kiteplot.pipeline.PositionScale
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import io.github.yuroyami.kiteplot.scale.Ticks
import kotlin.math.abs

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
    fun alphaAt(i: Int): Float = alpha?.get(i) ?: 1f
}

/**
 * Merges the ticks of the two ends of an animation by label. A tick at both ends slides with the [mixed] scale.
 * A tick at one end only fades: out with [progress] from the start, in with it toward the end.
 */
internal object TickFade {
    fun merge(from: AxisTicks?, to: AxisTicks?, mixed: PositionScale?, progress: Double): AxisTicks? {
        if (from == null || to == null || mixed == null || from.values.size != from.labels.size || to.values.size != to.labels.size) return to
        val p = progress.toFloat()
        val positions = ArrayList<Double>()
        val labels = ArrayList<String>()
        val values = ArrayList<Double>()
        val alpha = ArrayList<Float>()
        fun add(label: String, value: Double, a: Float) {
            val pos = if (mixed is PositionScale.Category) {
                val i = mixed.indexOf(label)
                if (i < 0) return
                mixed.positionOf(i.toDouble())
            } else {
                mixed.positionOf(value)
            }
            if (pos < -1e-9 || pos > 1 + 1e-9 || a <= 0f) return
            positions += pos; labels += label; values += value; alpha += a
        }
        val toLabels = to.labels.toSet()
        for (i in from.labels.indices) if (from.labels[i] !in toLabels) add(from.labels[i], from.values[i], 1f - p)
        val fromLabels = from.labels.toSet()
        for (i in to.labels.indices) add(to.labels[i], to.values[i], if (to.labels[i] in fromLabels) 1f else p)
        return AxisTicks(positions.toDoubleArray(), labels, DoubleArray(0), if (p < 0.5f) from.context else to.context, values.toDoubleArray(), alpha.toFloatArray())
    }
}


internal object AxisGuide {
    private const val EPS = 1e-9

    /** Ticks for [scale] on an axis [length] scene units long. [maxCount] caps the count for crowded labels. */
    fun ticks(scale: PositionScale, length: Float, horizontal: Boolean, maxCount: Int = Int.MAX_VALUE): AxisTicks {
        val target = minOf(maxCount, Ticks.targetCount(length.toDouble(), horizontal)).coerceAtLeast(2)
        return when (scale) {
            is PositionScale.Category -> {
                // Only levels inside the zoom window get a tick.
                val visible = scale.band.levels.indices.filter { scale.positionOf(it.toDouble()) in -EPS..1 + EPS }
                val n = visible.size
                // Keep every k-th label when the axis is too short for all of them.
                val k = if (n > maxCount && maxCount > 0) (n + maxCount - 1) / maxCount else 1
                val idx = (0 until n step k).map { visible[it] }
                AxisTicks(DoubleArray(idx.size) { scale.positionOf(idx[it].toDouble()) }, idx.map { scale.band.levels[it] }, DoubleArray(0), null, DoubleArray(idx.size) { idx[it].toDouble() })
            }
            is PositionScale.Time -> {
                val ticks = TimeTickGenerator.ticks(scale.scale, target)
                val labels = TimeFormat.labels(ticks, scale.scale)
                val pos = DoubleArray(ticks.values.size) { scale.positionOf(ticks.values[it].toDouble()) }
                AxisTicks(pos, labels.labels, DoubleArray(0), labels.context, DoubleArray(ticks.values.size) { ticks.values[it].toDouble() })
            }
            is PositionScale.Continuous -> {
                val d = scale.scale.domain
                val isLog = scale.scale.transform is LogTransform
                val majors: List<Decimal> =
                    if (isLog) Ticks.log(d.low, d.high, target) else Ticks.linear(d.low, d.high, target)
                val inside = majors.filter { val p = scale.positionOf(it.toDouble()); p >= -EPS && p <= 1 + EPS }
                val minors = (if (isLog) Ticks.logMinor(d.low, d.high) else Ticks.minor(inside))
                    .map { scale.positionOf(it.toDouble()) }.filter { it in 0.0..1.0 }
                val big = inside.maxOfOrNull { abs(it.toDouble()) } ?: 0.0
                val format = if (big >= 1e5) NumberFormat.compact() else NumberFormat.fixed()
                AxisTicks(
                    DoubleArray(inside.size) { scale.positionOf(inside[it].toDouble()) },
                    format.formatAll(inside),
                    minors.toDoubleArray(),
                    null,
                    DoubleArray(inside.size) { inside[it].toDouble() },
                )
            }
        }
    }
}
