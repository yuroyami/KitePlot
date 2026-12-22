/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable

@Composable
internal actual fun reducedMotion(): Boolean = prefersReducedMotion()

private fun prefersReducedMotion(): Boolean = js("window.matchMedia('(prefers-reduced-motion: reduce)').matches")

internal actual val isPhone: Boolean = false

internal actual val hasBackgroundThreads: Boolean = false
