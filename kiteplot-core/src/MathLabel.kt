/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.text.math.MATH_CLOSE
import io.github.yuroyami.kiteplot.text.math.MATH_OPEN

/**
 * Marks [tex] as math for any label: a title, an axis title or a series name. The result is a plain string,
 * so it joins with other text.
 *
 * ```kotlin
 * yAxis { title = "Speed (" + math("m\\,s^{-1}") + ")" }
 * ```
 *
 * The TeX subset covers superscripts and subscripts, `\frac`, `\sqrt`, `\left` and `\right`, Greek letters,
 * about 330 symbols, large operators with limits, function names such as `\sin`, accents, the fonts `\mathrm`,
 * `\mathbf`, `\mathit`, `\mathcal`, `\mathbb` and `\mathfrak`, `\text`, and spacing. An unknown command is drawn
 * as text and listed in [io.github.yuroyami.kiteplot.pipeline.PlotDiagnostics.warnings].
 */
public fun math(tex: String): String = "$MATH_OPEN$tex$MATH_CLOSE"

/**
 * [label] with its math parts written as plain characters, for screen readers, tooltips and titles that hold no
 * markup. For example `"Speed (" + math("m\\,s^{-1}") + ")"` reads as "Speed (m s^(−1))".
 */
public fun plainLabel(label: String): String = io.github.yuroyami.kiteplot.text.math.MathText.plain(label)
