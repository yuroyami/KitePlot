/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scale

import io.github.yuroyami.kiteplot.format.Decimal
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** The linear scale of an axis of durations, in seconds. Its ticks sit on whole parts of a minute, an hour and a day. */
internal object DurationTransform : ScaleTransform() {
    override val name: String get() = "duration"
    override val isLinear: Boolean get() = true
    override fun forward(value: Double): Double = value
    override fun inverse(value: Double): Double = value

    override fun ticks(min: Double, max: Double, count: Int): List<Decimal> {
        val lo = minOf(min, max)
        val hi = maxOf(min, max)
        val raw = (hi - lo) / count
        // Below a second and above a day, round numbers are the natural steps.
        if (raw <= 1.0) return Ticks.linear(lo, hi, count)
        if (raw > DAY) return Ticks.linear(lo / DAY, hi / DAY, count).map { Decimal.of(it.toDouble() * DAY) }
        fun ticksOf(step: Long) = ceil(lo / step - 1e-9).toLong()..floor(hi / step + 1e-9).toLong()
        // The larger step wins a tie, so the axis is not crowded.
        val step = STEPS.reversed().minBy { s -> abs(ticksOf(s).let { it.last - it.first + 1 } - count) }
        return ticksOf(step).map { Decimal.of(it * step) }
    }

    override fun minorTicks(majors: List<Decimal>, min: Double, max: Double): List<Decimal> {
        if (majors.size < 2 || !Ticks.isEven(majors)) return emptyList()
        val step = majors[1].toDouble() - majors[0].toDouble()
        val fine = STEPS.firstOrNull { it < step && step % it == 0.0 && step / it <= 6 }
        if (step > DAY || fine == null) return Ticks.minor(majors)
        val named = majors.mapTo(HashSet()) { it.toDouble().toLong() }
        return (ceil(minOf(min, max) / fine).toLong()..floor(maxOf(min, max) / fine).toLong()).map { it * fine }.filter { it !in named }.map { Decimal.of(it) }
    }

    private const val DAY = 86_400.0
    private val STEPS = longArrayOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1_800, 3_600, 7_200, 10_800, 21_600, 43_200, 86_400).toList()
}
