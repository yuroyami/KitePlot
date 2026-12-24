/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.Composable
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi

/** True when the system asks apps to cut animations. Platforms with no such setting give false. */
@Composable
internal expect fun reducedMotion(): Boolean

/** True when the system asks apps to cut animations. For a mark, a tooltip or a plot of your own that moves. */
@ExperimentalKitePlotApi
@Composable
public fun isMotionReduced(): Boolean = reducedMotion()

/** True in a release build of an Android or Apple app. Other platforms can not tell, and give false. */
@Composable
internal expect fun isReleaseBuild(): Boolean

/** False on the web, where Compose draws with the fonts of the page only. Its default font has Latin letters. */
internal expect val hasSystemFonts: Boolean

/** What the platform knows about the language [tag]. */
internal expect fun localeData(tag: String): LocaleData

/** True on Android and iOS, where a plot shows on a phone or tablet with less power than a desktop. */
internal expect val isPhone: Boolean

/** False on the web, where a page has one thread, so work can not move off it. */
internal expect val hasBackgroundThreads: Boolean
