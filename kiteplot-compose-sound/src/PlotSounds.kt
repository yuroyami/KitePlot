/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalKitePlotApi::class)

package io.github.yuroyami.kiteplot.compose.sound

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.compose.LocalPlotAudio
import io.github.yuroyami.kiteplot.compose.PlotAudio
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.sonify.PlotSound
import io.github.yuroyami.kiteplot.sonify.SoundOptions
import io.github.yuroyami.kiteplot.sonify.sonify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lets people hear the plots in [content]. The S key plays the plot that has keyboard focus, a screen reader has the action "Play
 * sound", and each mark that the arrow keys reach plays a tone. Nothing plays on its own.
 *
 * @param options how values turn into tones.
 * @param muted true plays nothing, and ends what plays now.
 * @param onError called when the device can not play sound, for example because it has no output.
 */
@Composable
public fun PlotSounds(options: SoundOptions = SoundOptions.Default, muted: Boolean = false, onError: (Throwable) -> Unit = {}, content: @Composable () -> Unit) {
    PlotSounds(options, muted, onError, ::KiteSpeaker, content)
}

@Composable
internal fun PlotSounds(options: SoundOptions, muted: Boolean, onError: (Throwable) -> Unit, open: () -> Speaker, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val player = remember(scope) { SoundPlayer(scope, open) }
    SideEffect {
        player.options = options
        player.onError = onError
        player.isMuted = muted
    }
    DisposableEffect(player) { onDispose { player.close() } }
    // A muted plot has no sound to offer, so it shows no action for it.
    CompositionLocalProvider(LocalPlotAudio provides player.takeIf { !muted }, content)
}

/** Where samples go. Tests use one that only remembers them. */
internal interface Speaker {
    val sampleRate: Int

    /** False when the device went away. */
    val isOpen: Boolean

    /** Plays [samples] from the start in place of what plays now, or nothing with null. */
    fun play(samples: FloatArray?)

    fun close()
}

@OptIn(KitePlotExtensionApi::class)
internal class SoundPlayer(private val scope: CoroutineScope, private val open: () -> Speaker) : PlotAudio {
    var options: SoundOptions = SoundOptions.Default
    var onError: (Throwable) -> Unit = {}
    var isMuted: Boolean = false
        set(value) {
            field = value
            if (value) stop()
        }

    override var isPlaying: Boolean by mutableStateOf(false)
        private set
    private var speaker: Speaker? = null
    private var job: Job? = null

    override fun play(frame: PlotFrame) = play(isWhole = true) { sonify(frame, options) }

    override fun play(frame: PlotFrame, mark: PlotHit) = play(isWhole = false) { sonify(frame, mark, options) }

    private fun play(isWhole: Boolean, sound: () -> PlotSound) {
        if (isMuted) return
        job?.cancel()
        // A browser allows sound only from inside of a key press or a click, so the speaker opens before the samples are ready.
        val out = try {
            speaker?.takeIf { it.isOpen } ?: run { speaker?.close(); speaker = null; open().also { speaker = it } }
        } catch (e: Exception) {
            isPlaying = false
            onError(e)
            return
        }
        isPlaying = isWhole
        job = scope.launch {
            val samples = withContext(Dispatchers.Default) { sound().render(out.sampleRate) }
            out.play(samples)
            delay(samples.size / 2 * 1000L / out.sampleRate + TAIL)
            isPlaying = false
            // The next arrow key often comes soon, so the device stays open for a moment.
            delay(IDLE)
            close()
        }
    }

    override fun stop() {
        job?.cancel()
        isPlaying = false
        val out = speaker ?: return
        out.play(null)
        job = scope.launch {
            delay(IDLE)
            close()
        }
    }

    fun close() {
        isPlaying = false
        speaker?.close()
        speaker = null
    }

    private companion object {
        // Milliseconds. The device still holds some sound when the last sample is handed over.
        const val TAIL = 150L
        const val IDLE = 3000L
    }
}
