/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.text.math

import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.text.TextMetrics
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.math.max

/** Labels that hold math parts, as `math()` marks them. */
internal object MathText {
    fun has(label: String): Boolean = label.indexOf(MATH_OPEN) >= 0

    /** The parts of [label]: text, then math, and so on. A math part with no end runs to the end of the label. */
    fun segments(label: String): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>()
        var i = 0
        while (i < label.length) {
            val open = label.indexOf(MATH_OPEN, i)
            if (open < 0) { out += label.substring(i).replace(MATH_CLOSE.toString(), "") to false; break }
            if (open > i) out += label.substring(i, open).replace(MATH_CLOSE.toString(), "") to false
            val close = label.indexOf(MATH_CLOSE, open + 1).let { if (it < 0) label.length else it }
            out += label.substring(open + 1, close) to true
            i = close + 1
        }
        return out.filter { it.first.isNotEmpty() }
    }

    fun layout(label: String, style: TextStyle, shaper: TextShaper): MathBox {
        val nodes = segments(label).map { (s, math) -> if (math) MathParser(s).parse() else MathNode.Text(s, MathFont.Upright, math = false) }
        val layout = MathLayout(shaper, style)
        // The parts sit side by side with no math spacing between them, so text around math keeps its own spaces.
        val boxes = nodes.map { layout.layout(it) }
        val xs = FloatArray(boxes.size)
        var x = 0f
        for (k in boxes.indices) { xs[k] = x; x += boxes[k].width }
        return MathBox(x, boxes.maxOfOrNull { it.ascent } ?: 0f, boxes.maxOfOrNull { it.descent } ?: 0f) { dx, dy, out ->
            for (k in boxes.indices) boxes[k].emit(dx + xs[k], dy, out)
        }
    }

    /** The line box of a math label: never smaller than a line of plain text in the same style. */
    fun metrics(box: MathBox, style: TextStyle, shaper: TextShaper): TextMetrics {
        val line = shaper.measure("x", style)
        return TextMetrics(box.width, max(box.ascent, line.ascent), max(box.descent, line.descent))
    }

    /** The commands in the math parts of [label] that the parser does not know. */
    fun unknownCommands(label: String): List<String> =
        segments(label).filter { it.second }.flatMap { (s, _) -> MathParser(s).also { it.parse() }.unknown }

    /**
     * [label] as plain text for screen readers, tooltips and SVG titles: symbols become their characters,
     * a fraction becomes "a/b", and scripts keep `^` and `_`.
     */
    fun plain(label: String): String {
        if (!has(label)) return label
        return segments(label).joinToString("") { (s, math) -> if (math) plain(MathParser(s).parse()) else s }
    }

    private fun plain(n: MathNode): String = when (n) {
        is MathNode.Sym -> n.text
        is MathNode.Row -> n.items.joinToString("") { plain(it) }
        is MathNode.Scripts -> plain(n.base) + (n.sup?.let { "^" + group(it) } ?: "") + (n.sub?.let { "_" + group(it) } ?: "")
        is MathNode.Frac -> group(n.num) + "/" + group(n.den)
        is MathNode.Sqrt -> "\u221A" + group(n.body)
        is MathNode.Delimited -> (if (n.left == ".") "" else n.left) + plain(n.body) + (if (n.right == ".") "" else n.right)
        is MathNode.Space -> if (n.em > 0f) " " else ""
        is MathNode.Accent -> plain(n.body)
        is MathNode.BigOp -> n.text
        is MathNode.OpName -> n.text + " "
        is MathNode.Text -> n.text
    }

    // A script or a fraction part, in parentheses when it is more than one character.
    private fun group(n: MathNode): String = plain(n).let { if (it.length <= 1) it else "($it)" }

    /** [layers] with each math text run replaced by a group of glyph runs and paths. Layers with no math come back as they are. */
    fun expand(layers: List<Layer>, shaper: TextShaper): List<Layer> {
        var any = false
        for (k in layers.indices) if (hasMath(layers[k].items)) { any = true; break }
        if (!any) return layers
        return layers.map { l ->
            if (!hasMath(l.items)) l else Layer(l.id, expandItems(l.items, shaper), l.clip, l.transform, l.opacity, l.blend, l.volatile, l.version)
        }
    }

    private fun hasMath(items: List<SceneItem>): Boolean {
        for (k in items.indices) {
            val it = items[k]
            if (it is TextRun && has(it.text)) return true
            if (it is Group && hasMath(it.items)) return true
        }
        return false
    }

    private fun expandItems(items: List<SceneItem>, shaper: TextShaper): List<SceneItem> = items.map { item ->
        when {
            item is TextRun && has(item.text) -> group(item, shaper)
            item is Group && hasMath(item.items) -> Group(expandItems(item.items, shaper), item.transform, item.clip, item.opacity)
            else -> item
        }
    }

    // The anchor and the rotation of the run become the transform of the group.
    private fun group(run: TextRun, shaper: TextShaper): Group {
        val box = layout(run.text, run.style, shaper)
        val m = metrics(box, run.style, shaper)
        val ox = when (run.anchor.horizontal) {
            TextAnchor.Horizontal.Start -> 0f
            TextAnchor.Horizontal.Center -> -m.width / 2
            TextAnchor.Horizontal.End -> -m.width
        }
        val oy = when (run.anchor.vertical) {
            TextAnchor.Vertical.Top -> m.ascent
            TextAnchor.Vertical.Middle -> (m.ascent - m.descent) / 2
            TextAnchor.Vertical.Baseline -> 0f
            TextAnchor.Vertical.Bottom -> -m.descent
        }
        val items = ArrayList<SceneItem>()
        box.emit(0f, 0f, items)
        var t = Transform.translate(ox, oy)
        if (run.rotation != 0f) t = t.then(Transform.rotate(run.rotation))
        return Group(items, t.then(Transform.translate(run.x, run.y)))
    }
}

/** Measures math labels with [MathLayout], and other text with [inner]. */
internal class MathAwareShaper(private val inner: TextShaper) : TextShaper {
    override fun measure(text: String, style: TextStyle): TextMetrics {
        if (!MathText.has(text)) return inner.measure(text, style)
        return MathText.metrics(MathText.layout(text, style, inner), style, inner)
    }
}
