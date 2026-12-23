/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi

/** True when the system asks apps to cut animations. Platforms with no such setting give false. */
@Composable
internal expect fun reducedMotion(): Boolean

/** True when the system asks apps to cut animations. For a mark, a tooltip or a plot of your own that moves. */
@ExperimentalKitePlotApi
@Composable
public fun isMotionReduced(): Boolean = reducedMotion()

/** True on Android and iOS, where a plot shows on a phone or tablet with less power than a desktop. */
internal expect val isPhone: Boolean

/** False on the web, where a page has one thread, so work can not move off it. */
internal expect val hasBackgroundThreads: Boolean
