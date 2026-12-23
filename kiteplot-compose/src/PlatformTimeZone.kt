/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext

/** The time zone of time axes that set none. Null follows the device. A zone from `timeZone` on the axis wins. */
public val LocalPlotTimeZone: ProvidableCompositionLocal<TimeZone?> = staticCompositionLocalOf { null }

/** The zone of [LocalPlotTimeZone], or the one of the device. For a plot of your own, give it to `PlotSpec.inTimeZone`. */
@ExperimentalKitePlotApi
@Composable
public fun currentPlotTimeZone(): TimeZone = LocalPlotTimeZone.current ?: remember { TimeZoneContext.System.currentTimeZone() }
