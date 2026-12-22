/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.text.math.MATH_CLOSE
import io.github.yuroyami.kiteplot.text.math.MATH_OPEN
import io.github.yuroyami.kiteplot.text.math.MathText

/**
 * A text with math parts, for a title, an axis title, a legend label or a text mark. Every place that takes a
 * [Label] also takes a plain string.
 *
 * As a [CharSequence] it is the plain form of the text, for screen readers, tooltips and files. For example
 * `labelOf("Speed (", math("m\\,s^{-1}"), ")")` reads as "Speed (m s^(−1))".
 *
 * A string plus a label is a plain string, without the math layout. Join them with [labelOf].
 */
public class Label internal constructor(internal val markup: String) : CharSequence {
    private val plain: String = MathText.plain(markup)

    override val length: Int get() = plain.length
    override fun get(index: Int): Char = plain[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = plain.subSequence(startIndex, endIndex)

    override fun equals(other: Any?): Boolean = other is Label && other.markup == markup
    override fun hashCode(): Int = markup.hashCode()

    /** The plain form of the text. */
    override fun toString(): String = plain
}

/** Joins [parts], plain strings and labels, into one label. */
public fun labelOf(vararg parts: CharSequence): Label = Label(parts.joinToString("") { markupOf(it) })

/**
 * [tex] as math, for any place that takes a [Label].
 *
 * ```kotlin
 * yAxis { title = labelOf("Speed (", math("m\\,s^{-1}"), ")") }
 * ```
 *
 * The TeX subset covers superscripts and subscripts, `\frac`, `\sqrt`, `\left` and `\right`, Greek letters,
 * about 330 symbols, large operators with limits, function names such as `\sin`, accents, the fonts `\mathrm`,
 * `\mathbf`, `\mathit`, `\mathcal`, `\mathbb` and `\mathfrak`, `\text`, and spacing. An unknown command is drawn
 * as text and listed in [io.github.yuroyami.kiteplot.pipeline.PlotDiagnostics.warnings].
 */
public fun math(tex: String): Label = Label("$MATH_OPEN$tex$MATH_CLOSE")

/** The text of [value] as the pipeline draws it. Only a [Label] holds math marks: a plain text that has them loses them. */
internal fun markupOf(value: Any): String =
    if (value is Label) value.markup else value.toString().filter { it != MATH_OPEN && it != MATH_CLOSE }
