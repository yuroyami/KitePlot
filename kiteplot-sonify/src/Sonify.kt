/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.sonify

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/** Values for [sonify]. A value that is not finite is a gap. The rows can have any order of [x]. */
public class SoundSeries internal constructor(
    public val name: String, public val x: DoubleArray, public val y: DoubleArray,
    /** The value where the sign changes, or NaN for none. */
    internal val zero: Double,
) {
    public constructor(name: String, x: DoubleArray, y: DoubleArray) : this(name, x, y, 0.0)

    init {
        require(x.size == y.size) { "a series needs as many x as y values, got ${x.size} and ${y.size}" }
    }
}

/** The tones that values can have. */
public enum class Pitches {
    /** Any frequency, so two close values sound a little different. */
    Continuous,

    /** Five notes per octave. It is easier on the ear, but close values can sound the same. */
    Pentatonic,
}

/**
 * How [sonify] turns values into tones.
 *
 * @property secondsPerSeries how long one series plays.
 * @property low the MIDI note of the lowest value. 48 is C3.
 * @property high the MIDI note of the highest value. 84 is C6.
 * @property cues the extra sounds to play.
 */
public class SoundOptions(
    public val secondsPerSeries: Double = 5.0, public val low: Int = 48, public val high: Int = 84, public val pitches: Pitches = Pitches.Continuous,
    public val cues: Set<Cue> = Cue.entries.toSet(),
) {
    init {
        require(secondsPerSeries > 0 && secondsPerSeries <= 600) { "a series must play for 600 seconds or less, got $secondsPerSeries" }
        require(low in 0..127 && high in 0..127 && low < high) { "the notes must be from 0 to 127, with the low one first, got $low and $high" }
    }

    public companion object {
        /** Five seconds for each series, from C3 to C6, with all cues. */
        public val Default: SoundOptions = SoundOptions()
    }
}

/**
 * The sound of [series], one after another. All of them share one range of pitches, so a listener can compare them. A series with many
 * values plays the mean of each short step, and its cues still sit at the exact lowest and highest value.
 */
public fun sonify(series: List<SoundSeries>, options: SoundOptions = SoundOptions.Default): PlotSound {
    val shown = series.filter { s -> s.y.indices.any { s.has(it) } }
    if (shown.isEmpty()) return PlotSound(emptyList(), 0.0)
    val bottom = shown.minOf { s -> s.y.indices.filter { s.has(it) }.minOf { s.y[it] } }
    val top = shown.maxOf { s -> s.y.indices.filter { s.has(it) }.maxOf { s.y[it] } }
    val tones = ArrayList<Tone>()
    var start = 0.0
    for ((k, s) in shown.withIndex()) {
        if (k > 0) start += PAUSE
        Track(s, start, options, Timbre.entries[k % Timbre.entries.size], bottom, top).addTo(tones)
        start += options.secondsPerSeries
    }
    return PlotSound(tones.sortedBy { it.start }, start)
}

/**
 * The sound of the rows that [frame] shows now, so a zoom or a hidden series changes it. The pitch follows the place on the y
 * axis, which also fits a log axis. The lines of different categories play one after another.
 */
@ExperimentalKitePlotApi
public fun sonify(frame: PlotFrame, options: SoundOptions = SoundOptions.Default): PlotSound = sonify(
    frame.tracks.map { SoundSeries(it.label, it.x, it.y, it.zero) }, options,
)

/**
 * One short tone for [mark], with the pitch and the place that it has in the sound of the whole [frame]. Empty when the frame does
 * not show the mark.
 */
@ExperimentalKitePlotApi
public fun sonify(frame: PlotFrame, mark: PlotHit, options: SoundOptions = SoundOptions.Default): PlotSound {
    val tracks = frame.tracks.filter { t -> t.y.any { it.isFinite() } }
    val index = tracks.indexOfFirst { it.indexOf(mark) >= 0 }
    if (index < 0) return PlotSound(emptyList(), 0.0)
    val track = tracks[index]
    val row = track.indexOf(mark)
    if (!track.y[row].isFinite()) return PlotSound(emptyList(), 0.0)
    fun share(value: Double, from: Double, to: Double) = if (from != to) (value - from) / (to - from) else 0.5
    val heights = tracks.flatMap { it.y.asIterable() }.filter { it.isFinite() }
    val pan = share(track.x[row], track.x.min(), track.x.max()) * 2 - 1
    val pitch = options.frequency(share(track.y[row], heights.min(), heights.max()))
    return PlotSound(listOf(Tone(0.0, SINGLE, pitch, pan.toFloat(), 1f, Timbre.entries[index % Timbre.entries.size], track.label)), SINGLE)
}

// The length of the tone for one mark, in seconds.
private const val SINGLE = 0.2

/** The frequency at [share] of the way from the low to the high note. */
private fun SoundOptions.frequency(share: Double): Double {
    var note = low + share * (high - low)
    if (pitches == Pitches.Pentatonic) {
        // The nearest note of a scale that starts at the low note.
        val near = round(note)
        note = (low..high).filter { (it - low) % 12 in PENTATONIC }.minBy { abs(it - near) }.toDouble()
    }
    return 440 * 2.0.pow((note - 69) / 12)
}

private val PENTATONIC = setOf(0, 2, 4, 7, 9)

private fun SoundSeries.has(i: Int) = x[i].isFinite() && y[i].isFinite()

// The time between two series.
private const val PAUSE = 0.5

// The shortest step that a listener can still follow.
private const val STEP = 0.05
private const val CUE = 0.06

private class Track(
    private val s: SoundSeries, private val start: Double, private val options: SoundOptions, private val timbre: Timbre,
    private val bottom: Double, private val top: Double,
) {
    private val order = s.x.indices.filter { s.x[it].isFinite() }.sortedBy { s.x[it] }
    private val seconds = options.secondsPerSeries
    private val steps = min(order.size, max(1, floor(seconds / STEP + 1e-9).toInt()))
    private val length = seconds / steps
    private val x0 = s.x[order.first()]
    private val x1 = s.x[order.last()]

    // The place of a row between 0 and 1.
    private fun place(i: Int) = if (x1 > x0) (s.x[i] / 2 - x0 / 2) / (x1 / 2 - x0 / 2) else 0.5
    private fun stepOf(i: Int) = min(steps - 1, (place(i) * steps).toInt())
    private fun pan(step: Int) = if (steps > 1) (2.0 * step / (steps - 1) - 1).toFloat() else 0f

    fun addTo(out: MutableList<Tone>) {
        val sums = DoubleArray(steps)
        val counts = IntArray(steps)
        val gaps = BooleanArray(steps)
        for (i in order) {
            val k = stepOf(i)
            if (s.has(i)) { sums[k] += share(s.y[i]); counts[k]++ } else gaps[k] = true
        }
        var k = 0
        while (k < steps) {
            if (counts[k] == 0) { k++; continue }
            // A tone holds until the next value or gap, so uneven values leave no silence.
            var end = k + 1
            while (end < steps && counts[end] == 0 && !gaps[end]) end++
            out += Tone(start + k * length, (end - k) * length, options.frequency(sums[k] / counts[k]), pan(k), 1f, timbre, s.name)
            k = end
        }
        cues(out, gaps, counts)
    }

    private fun cues(out: MutableList<Tone>, gaps: BooleanArray, counts: IntArray) {
        val rows = order.filter { s.has(it) }
        val least = rows.minBy { s.y[it] }
        val most = rows.maxBy { s.y[it] }
        if (s.y[least] < s.y[most]) {
            cue(out, Cue.Lowest, stepOf(least), 392.0, 262.0)
            cue(out, Cue.Highest, stepOf(most), 1319.0, 1760.0)
        }
        // The first step of each gap.
        for (k in gaps.indices) if (gaps[k] && counts[k] == 0 && (k == 0 || counts[k - 1] > 0 || !gaps[k - 1])) cue(out, Cue.Gap, k, 82.0, 82.0)
        var sign = 0
        var last = -1
        for (i in order) {
            // A sign on the other side of a gap is no crossing.
            val now = if (!s.has(i)) { sign = 0; continue } else if (s.y[i] > s.zero) 1 else if (s.y[i] < s.zero) -1 else 0
            if (now == 0) continue
            // Noise around zero gives one click for each step, not hundreds.
            if (sign != 0 && now != sign && stepOf(i) != last) { last = stepOf(i); cue(out, Cue.ZeroCrossing, last, 2093.0, null) }
            sign = now
        }
    }

    private fun cue(out: MutableList<Tone>, cue: Cue, step: Int, first: Double, second: Double?) {
        if (cue !in options.cues) return
        // Both halves end with the series at the latest.
        val at = min(start + step * length, max(start, start + seconds - 2 * CUE))
        out += Tone(at, CUE, first, pan(step), 0.6f, Timbre.Sine, s.name, cue)
        if (second != null) out += Tone(at + CUE, CUE, second, pan(step), 0.6f, Timbre.Sine, s.name, cue)
    }

    // Halves, so a range from the lowest to the highest number that a Double holds does not overflow.
    private fun share(y: Double) = if (top > bottom) (y / 2 - bottom / 2) / (top / 2 - bottom / 2) else 0.5
}
