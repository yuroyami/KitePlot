/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

@Composable
internal actual fun reducedMotion(): Boolean = UIAccessibilityIsReduceMotionEnabled()

internal actual val isPhone: Boolean = true

internal actual val hasBackgroundThreads: Boolean = true

internal actual val hasSystemFonts: Boolean = true
