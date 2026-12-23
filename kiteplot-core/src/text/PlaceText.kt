/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.text

import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.text.math.MathText
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Puts [markup] at ([x], [y]), so that the point [anchor] of the text sits there, turned by [rotation] degrees
 * around that point. Plain text becomes a run on its baseline. Text with math parts becomes a group of glyph runs
 * and paths. Every text of a scene comes from here, so all backends draw it on the same baseline.
 */
internal fun TextShaper.place(markup: String, x: Float, y: Float, style: TextStyle, anchor: TextAnchor, rotation: Float = 0f): SceneItem {
    val box = if (MathText.has(markup)) MathText.layout(markup, style, this) else null
    val m = if (box == null) measure(markup, style) else MathText.metrics(box, style, this)
    // How far the baseline is below the anchor.
    val down = when (anchor.vertical) {
        TextAnchor.Vertical.Top -> m.ascent
        TextAnchor.Vertical.Middle -> (m.ascent - m.descent) / 2
        TextAnchor.Vertical.Baseline -> 0f
        TextAnchor.Vertical.Bottom -> -m.descent
    }
    if (box == null) {
        if (rotation == 0f) return TextRun(markup, x, y + down, style, m, anchor.horizontal)
        val r = rotation * PI / 180
        return TextRun(markup, x - (sin(r) * down).toFloat(), y + (cos(r) * down).toFloat(), style, m, anchor.horizontal, rotation)
    }
    val left = when (anchor.horizontal) {
        TextAnchor.Horizontal.Start -> 0f
        TextAnchor.Horizontal.Center -> -m.width / 2
        TextAnchor.Horizontal.End -> -m.width
    }
    val items = ArrayList<SceneItem>()
    box.emit(0f, 0f, items)
    var t = Transform.translate(left, down)
    if (rotation != 0f) t = t.then(Transform.rotate(rotation))
    return Group(items, t.then(Transform.translate(x, y)))
}

/** The size of [markup], with or without math parts. */
internal fun TextShaper.metricsOf(markup: String, style: TextStyle): TextMetrics =
    if (MathText.has(markup)) MathText.metrics(MathText.layout(markup, style, this), style, this) else measure(markup, style)

/** [markup] cut to [width] with an ellipsis at its end. Text with math parts stays whole, because a cut could break it. */
internal fun TextShaper.fit(markup: String, style: TextStyle, width: Float): String {
    if (MathText.has(markup) || measure(markup, style).width <= width) return markup
    var low = 0
    var high = markup.length - 1
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (measure(cut(markup, mid), style).width <= width) low = mid else high = mid - 1
    }
    return cut(markup, low)
}

// Never cuts between the two halves of a surrogate pair.
private fun cut(text: String, length: Int): String {
    val end = if (length > 0 && text[length - 1].isHighSurrogate()) length - 1 else length
    return text.substring(0, end).trimEnd() + "\u2026"
}

/** [markup] in lines no wider than [width], broken at spaces. A word that is wider gets a line of its own and an ellipsis. */
internal fun TextShaper.lines(markup: String, style: TextStyle, width: Float): List<String> {
    if (MathText.has(markup)) return listOf(markup)
    return markup.split('\n').flatMap { part ->
        if (measure(part, style).width <= width) return@flatMap listOf(part)
        val out = ArrayList<String>()
        var line = ""
        for (word in part.split(' ')) {
            val longer = if (line.isEmpty()) word else "$line $word"
            if (line.isEmpty() || measure(longer, style).width <= width) {
                line = longer
            } else {
                out += line
                line = word
            }
        }
        out += line
        out.map { fit(it, style, width) }
    }
}
