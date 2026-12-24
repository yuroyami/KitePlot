/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotHit

/**
 * Plays plots as sound. A [Plot] calls it only after a key press or a screen reader action, never on its own. The module
 * `kiteplot-compose-sound` has one that plays through the speakers.
 */
@ExperimentalKitePlotApi
@SubclassOptInRequired(KitePlotExtensionApi::class)
public interface PlotAudio {
    /** True while a whole plot plays. Read from a composition, it must update it, so keep it in a snapshot state. */
    public val isPlaying: Boolean

    /** Plays all marks of [frame]. It ends what plays now. */
    public fun play(frame: PlotFrame)

    /** Plays one tone for [mark], a mark of [frame], as when the keyboard focus moves to it. */
    public fun play(frame: PlotFrame, mark: PlotHit)

    public fun stop()
}

/** The sound of the plots below. Null, the default, gives them none. */
@ExperimentalKitePlotApi
public val LocalPlotAudio: ProvidableCompositionLocal<PlotAudio?> = staticCompositionLocalOf { null }
