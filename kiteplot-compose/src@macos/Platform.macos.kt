/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import platform.AppKit.NSWorkspace
import platform.AppKit.accessibilityDisplayShouldReduceMotion

@Composable
internal actual fun reducedMotion(): Boolean = NSWorkspace.sharedWorkspace.accessibilityDisplayShouldReduceMotion

internal actual val isPhone: Boolean = false

internal actual val hasBackgroundThreads: Boolean = true

internal actual val hasSystemFonts: Boolean = true
