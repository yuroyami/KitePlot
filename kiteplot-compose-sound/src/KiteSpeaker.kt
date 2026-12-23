/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.sound

import io.github.yuroyami.kiteaudio.core.AudioFormat
import io.github.yuroyami.kiteaudio.core.ChannelLayout
import io.github.yuroyami.kiteaudio.output.AudioFormatPolicy
import io.github.yuroyami.kiteaudio.output.openAudioOutput
import kotlin.concurrent.Volatile

/** The default audio device, through KiteAudio. */
internal class KiteSpeaker : Speaker {
    private val output = openAudioOutput(AudioFormat(48_000, ChannelLayout.STEREO), formatPolicy = AudioFormatPolicy.Nearest)
    private val clips = ClipSource(output.format.channels)

    override val sampleRate: Int get() = output.format.sampleRate
    override val isOpen: Boolean get() = output.isRunning

    init {
        try {
            output.start { out, frames -> clips.fill(out, frames); frames }
        } catch (e: Exception) {
            output.close()
            throw e
        }
    }

    override fun play(samples: FloatArray?) {
        clips.next = samples?.let { Clip(it) }
    }

    override fun close() = output.close()
}

/** Stereo samples, and how many frames of them have played. */
internal class Clip(val samples: FloatArray) {
    var at = 0
}

/** Hands a clip to the audio thread block by block, with silence around it. */
internal class ClipSource(private val channels: Int) {
    /** The clip to play. Any thread can set it. */
    @Volatile
    var next: Clip? = null
    private var now: Clip? = null

    fun fill(out: FloatArray, frames: Int) {
        val wanted = next
        val clip = now
        // The old clip fades out over one block, because a sudden end clicks.
        val fades = wanted !== clip
        for (i in 0 until frames) {
            var left = 0f
            var right = 0f
            if (clip != null && clip.at < clip.samples.size / 2) {
                val gain = if (fades) 1f - (i + 1f) / frames else 1f
                left = clip.samples[2 * clip.at] * gain
                right = clip.samples[2 * clip.at + 1] * gain
                clip.at++
            }
            if (channels == 1) out[i] = (left + right) / 2 else { out[2 * i] = left; out[2 * i + 1] = right }
        }
        now = wanted
    }
}
