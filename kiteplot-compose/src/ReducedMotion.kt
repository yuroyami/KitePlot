/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable

/** True when the system asks apps to cut animations. Platforms with no such setting give false. */
@Composable
internal expect fun reducedMotion(): Boolean
