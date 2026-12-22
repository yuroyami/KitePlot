/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable

@Composable
internal actual fun reducedMotion(): Boolean =
    js("window.matchMedia('(prefers-reduced-motion: reduce)').matches") as Boolean

internal actual val isPhone: Boolean = false

internal actual val hasBackgroundThreads: Boolean = false
