/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable

/** True when the system asks apps to cut animations. Platforms with no such setting give false. */
@Composable
internal expect fun reducedMotion(): Boolean

/** True on Android and iOS, where a plot shows on a phone or tablet with less power than a desktop. */
internal expect val isPhone: Boolean

/** False on the web, where a page has one thread, so work can not move off it. */
internal expect val hasBackgroundThreads: Boolean
