/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.yuroyami.kiteplot.interact.PlotAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Holds the margins of a plot still while the reader zooms or pans, and lets them fit the labels again when the view rests. */
@Stable
internal class CalmMargins {
    /** 1 while the view moves, 0 at rest, and between them on the way back. */
    var hold: Float by mutableFloatStateOf(0f)
        private set
    private var moves: Int by mutableIntStateOf(0)

    /** True while a finger or a mouse button is down. */
    var isPressed: Boolean by mutableStateOf(false)

    /** Starts the hold when [action] moves the view step by step. */
    fun on(action: PlotAction) {
        if (action !is PlotAction.ZoomAt && action !is PlotAction.PanBy) return
        hold = 1f
        moves++
    }

    /** Ends each hold after a short rest with no press. */
    suspend fun settle(animates: () -> Boolean): Unit = snapshotFlow { moves to isPressed }.collectLatest { (_, pressed) ->
        if (pressed || hold == 0f) return@collectLatest
        delay(REST_MILLIS)
        if (animates()) animate(hold, 0f, animationSpec = tween(BACK_MILLIS, easing = FastOutSlowInEasing)) { value, _ -> hold = value } else hold = 0f
    }

    private companion object {
        // Longer than the time between two steps of a mouse wheel.
        const val REST_MILLIS = 250L
        const val BACK_MILLIS = 200
    }
}
