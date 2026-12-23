/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** The gallery for the app in GalleryApp.swift. */
fun MainViewController(): UIViewController = ComposeUIViewController { Gallery() }
