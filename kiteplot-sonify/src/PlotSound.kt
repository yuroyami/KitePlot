/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.sonify

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The color of a tone, so a listener can tell two series apart. */
public enum class Timbre(internal vararg val harmonics: Float) {
    /** One soft frequency. */
    Sine(1f),

    /** Hollow, like a clarinet. */
    Reed(1f, 0f, 0.45f, 0f, 0.25f),

    /** Full, like an organ. */
    Organ(1f, 0.6f, 0f, 0.35f),

    /** Sharp, like a violin. */
    Bright(1f, 0.5f, 0.33f, 0.25f, 0.2f),
}

/** What a short extra sound tells. */
public enum class Cue {
    /** The lowest value of the series: two tones that go down. */
    Lowest,

    /** The highest value of the series: two tones that go up. */
    Highest,

    /** The values change their sign: a short click. */
    ZeroCrossing,

    /** Values are missing here: a low hum. */
    Gap,
}

/**
 * One tone of a [PlotSound].
 *
 * @property start seconds from the start of the sound.
 * @property duration in seconds.
 * @property frequency in hertz.
 * @property pan from -1 for the left ear to 1 for the right ear.
 * @property gain the loudness, from 0 to 1.
 * @property cue what an extra sound tells, or null for the tone of a value.
 */
public class Tone(
    public val start: Double, public val duration: Double, public val frequency: Double, public val pan: Float, public val gain: Float,
    public val timbre: Timbre, public val series: String, public val cue: Cue? = null,
) {
    override fun toString(): String = "Tone($series at $start s: $frequency Hz${cue?.let { ", $it" } ?: ""})"
}

/** The tones of a plot, in the order of their start. [duration] is in seconds. */
public class PlotSound internal constructor(public val tones: List<Tone>, public val duration: Double) {
    /**
     * The sound as samples between -1 and 1. Each frame is a sample for the left ear and one for the right ear. The memory is 8 bytes
     * for each frame.
     */
    public fun render(sampleRate: Int = 48_000): FloatArray {
        require(sampleRate in 8_000..192_000) { "a sample rate must be from 8000 to 192000, got $sampleRate" }
        val frames = ceil(duration * sampleRate).toInt()
        val out = FloatArray(frames * 2)
        for (t in tones) mix(t, out, frames, sampleRate)
        for (i in out.indices) out[i] = out[i].coerceIn(-1f, 1f)
        return out
    }

    private fun mix(t: Tone, out: FloatArray, frames: Int, rate: Int) {
        val first = (t.start * rate).toInt()
        val n = max(1, (t.duration * rate).toInt())
        // A tone fades in and out, because a sudden edge clicks.
        val fade = min(n / 2, max(1, rate / 200))
        // Equal power, so a tone in the middle is as loud as one at a side.
        val angle = (t.pan + 1) * PI / 4
        val harmonics = t.timbre.harmonics
        val level = t.gain * LEVEL / harmonics.sum()
        val left = (cos(angle) * level).toFloat()
        val right = (sin(angle) * level).toFloat()
        for (i in 0 until min(n, frames - first)) {
            val phase = 2 * PI * t.frequency * i / rate
            var v = 0.0
            for (h in harmonics.indices) if (harmonics[h] > 0f && t.frequency * (h + 1) < rate / 2) v += harmonics[h] * sin(phase * (h + 1))
            val envelope = min(1f, min(i, n - 1 - i).toFloat() / fade)
            out[2 * (first + i)] += (v * envelope).toFloat() * left
            out[2 * (first + i) + 1] += (v * envelope).toFloat() * right
        }
    }

    private companion object {
        // Leaves room for a cue on top of a tone.
        const val LEVEL = 0.5f
    }
}
