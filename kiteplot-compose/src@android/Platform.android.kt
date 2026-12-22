/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings

// Android has no reduced motion flag. Turning animations off sets the animator duration scale to 0.
@Composable
internal actual fun reducedMotion(): Boolean =
    Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

internal actual val isPhone: Boolean = true

internal actual val hasBackgroundThreads: Boolean = true
