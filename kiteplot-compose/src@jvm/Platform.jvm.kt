/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable

// Desktop JVM has no portable reduced motion setting.
@Composable
internal actual fun reducedMotion(): Boolean = false

internal actual val isPhone: Boolean = false

internal actual val hasBackgroundThreads: Boolean = true
