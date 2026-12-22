/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextMetrics
import io.github.yuroyami.kiteplot.text.TextShaper

/**
 * Measures text with the fonts of Compose, so the layout of a plot leaves the right room for its labels.
 * Results are in scene units: one scene unit is one dp.
 */
internal class ComposeTextShaper(private val measurer: TextMeasurer, private val density: Float) : TextShaper {
    override fun measure(text: String, style: TextStyle): TextMetrics {
        val r = measurer.measure(text, style.toCompose(), softWrap = false, maxLines = 1)
        val baseline = r.firstBaseline
        return TextMetrics(r.size.width / density, baseline / density, (r.size.height - baseline) / density)
    }
}

/**
 * Measures text for a scene that [drawScene] draws with this measurer at [density], so its labels get the right room.
 * A higher font scale of the system gives larger labels.
 */
@ExperimentalKitePlotApi
public fun TextMeasurer.asTextShaper(density: Density): TextShaper = ComposeTextShaper(this, density.density)
