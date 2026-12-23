/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.three

import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The turn that goes on after a quick drag and slows down. A press or any other change of the view ends it. */
internal class Glide(private val state: Plot3DState, private val scope: CoroutineScope) {
    private var job: Job? = null

    fun stop() {
        job?.cancel()
        job = null
    }

    /** Turns on at [azimuth] and [elevation] degrees per second, then comes to rest. A slow turn rests at once. */
    fun start(azimuth: Double, elevation: Double) {
        stop()
        val speed = hypot(azimuth, elevation)
        if (speed < SLOWEST) {
            state.view = state.view.snapped()
            return
        }
        val cap = minOf(1.0, FASTEST / speed)
        job = scope.launch {
            var a = azimuth * cap
            var e = elevation * cap
            var shown = state.view
            var last = withFrameNanos { it }
            while (hypot(a, e) >= REST) {
                val now = withFrameNanos { it }
                if (state.view != shown) return@launch
                val left = exp(-(now - last) / 1e9 / SLOWDOWN)
                last = now
                // The way of a speed that falls by an even share, so it does not depend on the frame rate.
                shown = shown.orbited(a * SLOWDOWN * (1 - left), e * SLOWDOWN * (1 - left))
                state.view = shown
                a *= left
                e *= left
            }
            state.view = shown.snapped()
        }
    }

    private companion object {
        // Degrees per second.
        const val SLOWEST = 30.0
        const val FASTEST = 720.0
        const val REST = 3.0

        // Seconds until the speed falls to 37 percent.
        const val SLOWDOWN = 0.3
    }
}
