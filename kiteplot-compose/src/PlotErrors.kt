/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yuroyami.kiteplot.PlotSpecException

/** What a [Plot] or a [Figure] does with a spec that can not be built, for example when two layers need different kinds of x axis. */
public enum class PlotErrors {
    /** Throws the [PlotSpecException], so the mistake shows up during development. */
    Throw,

    /** Shows the message in place of the plot and prints it, so one wrong plot does not stop the app. */
    Show,
}

/**
 * What plots do with a spec that can not be built. Null, the default, throws in a debug build and shows the message in a release
 * build. Only Android and Apple apps know which one they are. On a desktop and on the web, null always throws.
 */
public val LocalPlotErrors: ProvidableCompositionLocal<PlotErrors?> = staticCompositionLocalOf { null }

/** True when errors throw here. */
@Composable
internal fun plotErrorsThrow(): Boolean = (LocalPlotErrors.current ?: if (isReleaseBuild()) PlotErrors.Show else PlotErrors.Throw) == PlotErrors.Throw

/** The message of [error] in place of a plot. */
@Composable
internal fun PlotFailure(error: PlotSpecException, dark: Boolean) {
    val message = error.message.orEmpty()
    LaunchedEffect(message) { println("KitePlot: $message") }
    val ink = LocalPlotTheme.current?.typography?.caption?.color?.toColor() ?: if (dark) Color(0xFFA0A0A0) else Color(0xFF6B6B6B)
    Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        BasicText(message, style = TextStyle(color = ink, fontSize = 12.sp, textAlign = TextAlign.Center), overflow = TextOverflow.Ellipsis)
    }
}
