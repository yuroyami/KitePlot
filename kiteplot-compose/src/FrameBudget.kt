/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Whether a large plot can build on another thread. The web has one thread for everything. */
internal val LocalHasBackgroundThreads = staticCompositionLocalOf { hasBackgroundThreads }

/** Up to this many rows, a frame takes a few milliseconds at most, so the plot is there at once. */
internal const val LARGE_ROWS = 20_000

/** Splits long work on the main thread into slices, so the page can draw and react between them. */
internal class FrameBudget {
    private var start = TimeSource.Monotonic.markNow()

    suspend fun pause() {
        if (start.elapsedNow() < SLICE) return
        // Not yield(): in a browser, several turns of the dispatcher run before the page gets one.
        delay(1)
        start = TimeSource.Monotonic.markNow()
    }

    private companion object {
        val SLICE = 4.milliseconds
    }
}
