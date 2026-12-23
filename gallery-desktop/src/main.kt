/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:JvmName("MainKt")

package io.github.yuroyami.kiteplot.gallery

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.singleWindowApplication

fun main() = singleWindowApplication(title = "KitePlot gallery", state = WindowState(size = DpSize(1200.dp, 800.dp))) { Gallery() }
