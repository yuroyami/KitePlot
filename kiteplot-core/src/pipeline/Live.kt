/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.StreamMode
import kotlin.time.TimeSource

/** The state of the stream layers of one pipeline: the y range of each layer, and the pause. */
internal class LiveState(private val clockMillis: () -> Long = defaultClock()) {
    /** The time the streams show as the newest, or null to follow the newest sample. */
    var pausedAt: Long? = null

    /** False makes a shrinking y range jump instead of easing, as for the reduced motion setting. */
    var animate: Boolean = true

    private val ranges = HashMap<String, AutoRange>()
    private val triggers = HashMap<String, Long>()
    private val scratchLo = FloatArray(1)
    private val scratchHi = FloatArray(1)

    // Gives each stream layer its x window and y range, for the newest sample or the pause time.
    fun apply(layers: List<BuiltLayer>): List<BuiltLayer> = layers.map { layer ->
        val s = layer.spec.stream
        if (s == null || s.ring.count == 0L) layer else {
            val ring = s.ring
            val end = ring.count
            val now = pausedAt ?: ring.timeAt(end - 1)
            val trigger = s.trigger
            val x0 = when {
                trigger != null -> {
                    val last = triggers[layer.spec.name]
                    val found = findTrigger(s, trigger, now - s.window / 2, last)
                    val at = found ?: last ?: (now - s.window / 2)
                    if (found != null) triggers[layer.spec.name] = found
                    at - s.window / 2
                }
                s.mode == StreamMode.Scroll -> now - s.window
                else -> floorDiv(now, s.window) * s.window
            }
            val x1 = x0 + s.window
            // A live grid has fixed rows and fixed ends for its colors.
            s.raster?.let { g ->
                return@map layer.with(rows = Rows(
                    n = 2, x = Values(doubleArrayOf(x0.toDouble(), x1.toDouble())), y = Values(doubleArrayOf(g.y0, g.y1)), colorKeys = Values(doubleArrayOf(g.lo, g.hi)), streamNow = now, exact = false,
                ))
            }
            ring.minMax(s.channel, now - s.window, now + 1, 1, scratchLo, scratchHi)
            val range = ranges.getOrPut(layer.spec.name) { AutoRange() }
            range.update(scratchLo[0], scratchHi[0], clockMillis(), animate)
            layer.with(rows = Rows(
                n = 2, x = Values(doubleArrayOf(x0.toDouble(), x1.toDouble())), y = Values(doubleArrayOf(range.lo, range.hi)), streamNow = now, exact = false,
            ))
        }
    }

    // The time of the last crossing at or before [latest], and after [last] plus the holdoff. Null when none.
    private fun findTrigger(s: io.github.yuroyami.kiteplot.StreamSpec, t: io.github.yuroyami.kiteplot.StreamTrigger, latest: Long, last: Long?): Long? {
        val ring = s.ring
        val first = ring.seqAt(Long.MIN_VALUE)
        var seq = ring.seqAt(latest + 1) - 1
        val earliest = if (last != null) last + maxOf(1L, t.holdoff) else Long.MIN_VALUE
        while (seq > first) {
            val time = ring.timeAt(seq)
            if (time < earliest) return null
            val a = ring.valueAt(seq - 1, s.channel)
            val b = ring.valueAt(seq, s.channel)
            val crosses = if (t.rising) a < t.level && b >= t.level else a > t.level && b <= t.level
            if (crosses) return time
            seq--
        }
        return null
    }

    /** A number that changes when a stream gets new samples or the pause moves. */
    fun stamp(layers: List<io.github.yuroyami.kiteplot.LayerSpec>): Long {
        var h = pausedAt ?: -1L
        for (l in layers) l.stream?.let { h = h * 31 + it.ring.count }
        // While a range eases, each frame is new even with no new samples.
        if (ranges.values.any { it.easing(clockMillis()) }) h = h * 31 + clockMillis()
        return h
    }

    private fun floorDiv(a: Long, b: Long): Long = if (a >= 0) a / b else -((-a + b - 1) / b)

    private companion object {
        fun defaultClock(): () -> Long {
            val start = TimeSource.Monotonic.markNow()
            return { start.elapsedNow().inWholeMilliseconds }
        }
    }
}

/**
 * The y range of a live line. It grows at once to take a new value. It shrinks to the data only after the data
 * stays under half of the range for [SHRINK_AFTER_MILLIS], so the axis does not jump with each wave.
 */
internal class AutoRange {
    var lo = Double.NaN
        private set
    var hi = Double.NaN
        private set
    private var smallSince = -1L

    // An eased shrink: from the range at its start to the target, over SHRINK_EASE_MILLIS.
    private var easeStart = -1L
    private var fromLo = 0.0
    private var fromHi = 0.0
    private var toLo = 0.0
    private var toHi = 0.0

    fun easing(nowMillis: Long): Boolean = easeStart >= 0 && nowMillis - easeStart < SHRINK_EASE_MILLIS

    fun update(dataLo: Float, dataHi: Float, nowMillis: Long, animate: Boolean = true) {
        if (dataLo.isNaN() || dataHi.isNaN()) return
        if (easeStart >= 0) {
            val t = ((nowMillis - easeStart).toDouble() / SHRINK_EASE_MILLIS).coerceIn(0.0, 1.0)
            // Cubic ease out: fast at first, then settling.
            val e = 1 - (1 - t) * (1 - t) * (1 - t)
            lo = fromLo + (toLo - fromLo) * e
            hi = fromHi + (toHi - fromHi) * e
            if (t >= 1.0) easeStart = -1L
        }
        val a = dataLo.toDouble()
        val b = dataHi.toDouble()
        when {
            lo.isNaN() || a < lo || b > hi -> {
                lo = if (lo.isNaN()) a else minOf(lo, a)
                hi = if (hi.isNaN()) b else maxOf(hi, b)
                smallSince = -1L
                easeStart = -1L
            }
            easeStart >= 0 -> Unit
            b - a < (hi - lo) / 2 -> {
                if (smallSince < 0) smallSince = nowMillis
                else if (nowMillis - smallSince >= SHRINK_AFTER_MILLIS) {
                    smallSince = -1L
                    if (animate) { easeStart = nowMillis; fromLo = lo; fromHi = hi; toLo = a; toHi = b } else { lo = a; hi = b }
                }
            }
            else -> smallSince = -1L
        }
    }

    companion object {
        const val SHRINK_AFTER_MILLIS = 2_000L
        const val SHRINK_EASE_MILLIS = 300L
    }
}
