/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.text.math

import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.LineCap
import io.github.yuroyami.kiteplot.scene.LineJoin
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.Stroke
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.math.max

/**
 * A laid-out piece of math. Its origin is the left end of the baseline, and y grows down, as on the scene.
 * [emit] draws it with its origin at (dx, dy).
 */
internal class MathBox(
    val width: Float,
    val ascent: Float,
    val descent: Float,
    val italic: Boolean = false,
    val emit: (dx: Float, dy: Float, out: MutableList<SceneItem>) -> Unit,
)

/**
 * Lays out math with the rules of TeX in a simple form: three sizes (text, script and scriptscript), the
 * spacing table between atom classes, scripts, fractions, radicals, growing delimiters and accents.
 *
 * Widths come from [shaper]. Heights come from estimates per character, because a [TextShaper] reports only
 * the line height of a font. Rules, radicals, delimiters and accents are drawn as paths, so they need no math
 * font and scale to any height.
 */
internal class MathLayout(private val shaper: TextShaper, private val base: TextStyle) {
    private val color = base.color

    private fun size(level: Int): Float = base.size * LEVELS[level]
    private fun next(level: Int): Int = minOf(level + 1, 2)
    private fun axis(level: Int): Float = 0.25f * size(level)
    private fun rule(level: Int): Float = max(0.6f, 0.055f * size(level))

    fun layout(node: MathNode, level: Int = 0): MathBox = when (node) {
        is MathNode.Sym -> glyph(node.text, node.font, level)
        is MathNode.Row -> row(node.items, level)
        is MathNode.Scripts -> scripts(node, level)
        is MathNode.Frac -> frac(node, level)
        is MathNode.Sqrt -> sqrt(node, level)
        is MathNode.Delimited -> delimited(node, level)
        is MathNode.Space -> MathBox(node.em * size(level), 0f, 0f) { _, _, _ -> }
        is MathNode.Accent -> accent(node, level)
        is MathNode.BigOp -> bigOp(node, level)
        is MathNode.OpName -> glyph(node.text, MathFont.Upright, level)
        is MathNode.Text -> if (node.math) glyph(node.text, node.font, level) else text(node.text)
    }

    // The text around a math part keeps the label style: its weight, its slant and its size.
    private fun text(s: String): MathBox {
        val m = shaper.measure(s, base)
        val d = if (s.any { it in DESCENDERS }) 0.22f * base.size else 0f
        return MathBox(m.width, 0.72f * base.size, d) { dx, dy, out -> out += TextRun(s, dx, dy, base, m) }
    }

    private fun glyph(s: String, font: MathFont, level: Int): MathBox {
        val sz = size(level)
        val style = TextStyle(
            size = sz,
            color = color,
            weight = if (font == MathFont.Bold || font == MathFont.BoldItalic) FontWeight.Bold else FontWeight.Normal,
            family = if (font == MathFont.Mono) "monospace" else base.family,
            italic = font == MathFont.Italic || font == MathFont.BoldItalic,
        )
        val m = shaper.measure(s, style)
        var a = 0f
        var d = 0f
        for (c in s) {
            a = max(a, when {
                c in SHORT -> 0.5f * sz
                c in OPERATORS -> 0.58f * sz
                c in BRACKETS -> 0.75f * sz
                else -> 0.72f * sz
            })
            d = max(d, when {
                c in BRACKETS -> 0.25f * sz
                c in DESCENDERS -> 0.22f * sz
                else -> 0f
            })
        }
        return MathBox(m.width, a, d, italic = style.italic) { dx, dy, out -> out += TextRun(s, dx, dy, style, m) }
    }

    private fun row(items: List<MathNode>, level: Int): MathBox {
        val boxes = items.map { layout(it, level) }
        val atoms = items.map { atomOf(it) }.toMutableList()
        // A binary operator with nothing to bind on its left or right is an ordinary symbol, like a leading minus.
        var prev: Atom? = null
        for (k in atoms.indices) {
            val a = atoms[k] ?: continue
            if (a == Atom.Bin && (prev == null || prev == Atom.Bin || prev == Atom.Op || prev == Atom.Rel || prev == Atom.Open || prev == Atom.Punct)) atoms[k] = Atom.Ord
            prev = atoms[k]
        }
        for (k in atoms.indices) {
            if (atoms[k] != Atom.Bin) continue
            val nx = (k + 1 until atoms.size).firstNotNullOfOrNull { atoms[it] }
            if (nx == null || nx == Atom.Rel || nx == Atom.Close || nx == Atom.Punct) atoms[k] = Atom.Ord
        }
        val xs = FloatArray(boxes.size)
        var x = 0f
        var asc = 0f
        var desc = 0f
        prev = null
        for (k in boxes.indices) {
            val a = atoms[k]
            if (a != null && prev != null) x += space(prev, a, level)
            xs[k] = x
            x += boxes[k].width
            asc = max(asc, boxes[k].ascent)
            desc = max(desc, boxes[k].descent)
            if (a != null) prev = a
        }
        return MathBox(x, asc, desc, italic = boxes.lastOrNull()?.italic ?: false) { dx, dy, out ->
            for (k in boxes.indices) boxes[k].emit(dx + xs[k], dy, out)
        }
    }

    private fun atomOf(n: MathNode): Atom? = when (n) {
        is MathNode.Sym -> n.atom
        is MathNode.Row -> n.atom
        is MathNode.Scripts -> atomOf(n.base) ?: Atom.Ord
        is MathNode.Frac, is MathNode.Delimited -> Atom.Inner
        is MathNode.BigOp, is MathNode.OpName -> Atom.Op
        is MathNode.Space -> null
        else -> Atom.Ord
    }

    // The space between two atoms, in 18ths of the font size, from the TeX spacing table. Scripts keep thin spaces
    // around operators only.
    private fun space(l: Atom, r: Atom, level: Int): Float {
        val mu = when (l) {
            Atom.Ord -> when (r) { Atom.Op, Atom.Inner -> 3; Atom.Bin -> 4; Atom.Rel -> 5; else -> 0 }
            Atom.Op -> when (r) { Atom.Ord, Atom.Op, Atom.Inner -> 3; Atom.Rel -> 5; else -> 0 }
            Atom.Bin -> when (r) { Atom.Ord, Atom.Op, Atom.Open, Atom.Inner -> 4; else -> 0 }
            Atom.Rel -> when (r) { Atom.Ord, Atom.Op, Atom.Open, Atom.Inner -> 5; else -> 0 }
            Atom.Open -> 0
            Atom.Close -> when (r) { Atom.Op, Atom.Inner -> 3; Atom.Bin -> 4; Atom.Rel -> 5; else -> 0 }
            Atom.Punct -> when (r) { Atom.Bin -> 0; else -> 3 }
            Atom.Inner -> when (r) { Atom.Close -> 0; Atom.Bin -> 4; Atom.Rel -> 5; else -> 3 }
        }
        if (level > 0 && !(mu == 3 && (l == Atom.Op || r == Atom.Op))) return 0f
        return mu * size(level) / 18f
    }

    private fun scripts(n: MathNode.Scripts, level: Int): MathBox {
        val s = size(level)
        val b = layout(n.base, level)
        val sl = next(level)
        val sup = n.sup?.let { layout(it, sl) }
        val sub = n.sub?.let { layout(it, sl) }
        val limits = (n.base as? MathNode.BigOp)?.limits == true || (n.base as? MathNode.OpName)?.limits == true
        if (limits) return limits(b, sup, sub, s)
        val integral = (n.base as? MathNode.BigOp)?.integral == true
        var supShift = max(0.42f * s, b.ascent - 0.3f * s)
        if (sup != null) supShift = max(supShift, sup.descent + 0.25f * s)
        var subShift = max(0.18f * s, b.descent - 0.05f * s)
        if (sub != null) subShift = max(subShift, sub.ascent - 0.45f * s)
        if (sup != null && sub != null) {
            val gap = (supShift - sup.descent) - (sub.ascent - subShift)
            if (gap < 0.15f * s) subShift += 0.15f * s - gap
        }
        val supX = b.width + (if (b.italic) 0.06f * s else 0f) + (if (integral) 0.08f * s else 0f)
        val subX = b.width - (if (integral) 0.18f * s else 0f)
        val w = maxOf(b.width, sup?.let { supX + it.width } ?: 0f, sub?.let { subX + it.width } ?: 0f) + 0.05f * s
        val asc = max(b.ascent, sup?.let { supShift + it.ascent } ?: 0f)
        val desc = max(b.descent, sub?.let { subShift + it.descent } ?: 0f)
        return MathBox(w, asc, desc) { dx, dy, out ->
            b.emit(dx, dy, out)
            sup?.emit?.invoke(dx + supX, dy - supShift, out)
            sub?.emit?.invoke(dx + subX, dy + subShift, out)
        }
    }

    // Scripts above and below a large operator or a limit, centered on it.
    private fun limits(b: MathBox, sup: MathBox?, sub: MathBox?, s: Float): MathBox {
        val w = maxOf(b.width, sup?.width ?: 0f, sub?.width ?: 0f)
        val supShift = sup?.let { b.ascent + 0.1f * s + it.descent } ?: 0f
        val subShift = sub?.let { b.descent + 0.1f * s + it.ascent } ?: 0f
        val asc = sup?.let { supShift + it.ascent } ?: b.ascent
        val desc = sub?.let { subShift + it.descent } ?: b.descent
        return MathBox(w, asc, desc) { dx, dy, out ->
            b.emit(dx + (w - b.width) / 2, dy, out)
            sup?.emit?.invoke(dx + (w - sup.width) / 2, dy - supShift, out)
            sub?.emit?.invoke(dx + (w - sub.width) / 2, dy + subShift, out)
        }
    }

    private fun frac(n: MathNode.Frac, level: Int): MathBox {
        val partLevel = if (n.display) level else next(level)
        val num = layout(n.num, partLevel)
        val den = layout(n.den, partLevel)
        val s = size(level)
        val t = if (n.rule) rule(level) else 0f
        val gap = (if (n.display) 0.15f else 0.1f) * s + (if (n.rule) 0f else 0.1f * s)
        val ax = axis(level)
        val numShift = ax + t / 2 + gap + num.descent
        val denShift = den.ascent + gap + t / 2 - ax
        val pad = 0.12f * s
        val w = max(num.width, den.width) + 2 * pad
        return MathBox(w, numShift + num.ascent, denShift + den.descent) { dx, dy, out ->
            num.emit(dx + (w - num.width) / 2, dy - numShift, out)
            den.emit(dx + (w - den.width) / 2, dy + denShift, out)
            if (n.rule) rect(out, dx + pad / 2, dy - ax - t / 2, dx + w - pad / 2, dy - ax + t / 2)
        }
    }

    private fun sqrt(n: MathNode.Sqrt, level: Int): MathBox {
        val s = size(level)
        val b = layout(n.body, level)
        val t = rule(level)
        val gap = 0.12f * s
        val top = -(b.ascent + gap + t / 2)
        val bottom = max(b.descent, 0.05f * s) + 0.05f * s
        val h = bottom - top
        val tickY = bottom - 0.45f * h
        val index = n.index?.let { layout(it, 2) }
        // The index sits left of the tick, so the sign moves right when the index is wide.
        val shift = index?.let { max(0f, it.width - 0.25f * s) } ?: 0f
        val x0 = shift
        val x1 = x0 + 0.12f * s
        val x2 = x0 + 0.3f * s
        val x3 = x2 + 0.12f * h
        val bodyX = x3 + 0.08f * s
        val w = bodyX + b.width + 0.06f * s
        val asc = -top + t / 2 + 0.04f * s
        val indexShift = index?.let { -tickY + 0.12f * s + it.descent } ?: 0f
        return MathBox(w, max(asc, index?.let { indexShift + it.ascent } ?: 0f), max(b.descent, bottom)) { dx, dy, out ->
            stroke(out, t * 1.1f) {
                moveTo(dx + x0, dy + tickY + 0.04f * s)
                lineTo(dx + x1, dy + tickY - 0.04f * s)
                lineTo(dx + x2, dy + bottom)
                lineTo(dx + x3, dy + top)
                lineTo(dx + w, dy + top)
            }
            b.emit(dx + bodyX, dy, out)
            if (index != null) index.emit(dx + x1 + 0.1f * s - index.width, dy - indexShift, out)
        }
    }

    private fun delimited(n: MathNode.Delimited, level: Int): MathBox {
        val s = size(level)
        val b = layout(n.body, level)
        val ax = axis(level)
        val half = maxOf(b.ascent - ax, b.descent + ax, 0.5f * s) + 0.08f * s
        val top = -(ax + half)
        val bottom = -ax + half
        val lw = delimiterWidth(n.left, s, bottom - top)
        val rw = delimiterWidth(n.right, s, bottom - top)
        val w = lw + b.width + rw
        val t = max(0.7f, 0.06f * s)
        return MathBox(w, -top, bottom) { dx, dy, out ->
            delimiter(out, n.left, dx, dy + top, lw, bottom - top, t)
            b.emit(dx + lw, dy, out)
            delimiter(out, n.right, dx + lw + b.width, dy + top, rw, bottom - top, t)
        }
    }

    private fun delimiterWidth(d: String, s: Float, h: Float): Float = when (d) {
        "." -> 0.12f * s
        "(", ")" -> 0.3f * s + 0.06f * h
        "{", "}" -> 0.45f * s
        "|", "\u2016" -> 0.25f * s
        else -> 0.32f * s
    }

    // Draws a delimiter of height [h] in the box at (x, y), [w] wide. A closing delimiter mirrors an opening one.
    private fun delimiter(out: MutableList<SceneItem>, d: String, x: Float, y: Float, w: Float, h: Float, t: Float) {
        val shape = when (d) {
            ")" -> "("; "]" -> "["; "}" -> "{"; "\u27E9" -> "\u27E8"; "\u230B" -> "\u230A"; "\u2309" -> "\u2308"
            else -> d
        }
        val flip = d in CLOSERS
        fun px(f: Float) = if (flip) x + w - f * w else x + f * w
        val mid = y + h / 2
        val bottom = y + h
        when (shape) {
            "." -> return
            "(" -> stroke(out, t) {
                moveTo(px(0.75f), y); cubicTo(px(0.15f), y + 0.25f * h, px(0.15f), bottom - 0.25f * h, px(0.75f), bottom)
            }
            "[" -> stroke(out, t) { moveTo(px(0.75f), y); lineTo(px(0.3f), y); lineTo(px(0.3f), bottom); lineTo(px(0.75f), bottom) }
            "{" -> stroke(out, t) {
                moveTo(px(0.85f), y)
                cubicTo(px(0.5f), y, px(0.5f), y + 0.08f * h, px(0.5f), y + 0.2f * h)
                lineTo(px(0.5f), mid - 0.12f * h)
                cubicTo(px(0.5f), mid - 0.04f * h, px(0.35f), mid, px(0.15f), mid)
                cubicTo(px(0.35f), mid, px(0.5f), mid + 0.04f * h, px(0.5f), mid + 0.12f * h)
                lineTo(px(0.5f), bottom - 0.2f * h)
                cubicTo(px(0.5f), bottom - 0.08f * h, px(0.5f), bottom, px(0.85f), bottom)
            }
            "|" -> stroke(out, t) { moveTo(px(0.5f), y); lineTo(px(0.5f), bottom) }
            "\u2016" -> stroke(out, t) { moveTo(px(0.35f), y); lineTo(px(0.35f), bottom); moveTo(px(0.65f), y); lineTo(px(0.65f), bottom) }
            "\u27E8" -> stroke(out, t) { moveTo(px(0.8f), y); lineTo(px(0.2f), mid); lineTo(px(0.8f), bottom) }
            "\u230A" -> stroke(out, t) { moveTo(px(0.35f), y); lineTo(px(0.35f), bottom); lineTo(px(0.8f), bottom) }
            "\u2308" -> stroke(out, t) { moveTo(px(0.8f), y); lineTo(px(0.35f), y); lineTo(px(0.35f), bottom) }
            "/" -> stroke(out, t) { moveTo(x + 0.8f * w, y); lineTo(x + 0.2f * w, bottom) }
            "\\" -> stroke(out, t) { moveTo(x + 0.2f * w, y); lineTo(x + 0.8f * w, bottom) }
            else -> {
                val style = TextStyle(base.size, color, family = base.family)
                out += TextRun(d, x, mid + 0.3f * base.size, style, shaper.measure(d, style))
            }
        }
    }

    private fun accent(n: MathNode.Accent, level: Int): MathBox {
        val s = size(level)
        val b = layout(n.body, level)
        val t = rule(level)
        val wide = n.kind == AccentKind.WideHat || n.kind == AccentKind.WideTilde || n.kind == AccentKind.Overline ||
            n.kind == AccentKind.Underline || (n.kind == AccentKind.Vec && b.width > 0.8f * s)
        val skew = if (b.italic && !wide) 0.08f * s else 0f
        val aw = if (wide) b.width else minOf(b.width, 0.45f * s)
        val cx = b.width / 2 + skew
        val x0 = cx - aw / 2
        val x1 = cx + aw / 2
        val base0 = -b.ascent - 0.08f * s
        if (n.kind == AccentKind.Underline) {
            val y = b.descent + 0.08f * s
            return MathBox(b.width, b.ascent, y + t) { dx, dy, out ->
                b.emit(dx, dy, out); rect(out, dx, dy + y, dx + b.width, dy + y + t)
            }
        }
        val height = 0.2f * s
        return MathBox(b.width, b.ascent + 0.08f * s + height, b.descent) { dx, dy, out ->
            b.emit(dx, dy, out)
            val y = dy + base0
            val l = dx + x0
            val r = dx + x1
            val c = dx + cx
            when (n.kind) {
                AccentKind.Hat, AccentKind.WideHat -> stroke(out, t) { moveTo(l, y); lineTo(c, y - 0.16f * s); lineTo(r, y) }
                AccentKind.Check -> stroke(out, t) { moveTo(l, y - 0.16f * s); lineTo(c, y); lineTo(r, y - 0.16f * s) }
                AccentKind.Bar, AccentKind.Overline -> rect(out, l, y - t, r, y)
                AccentKind.Vec -> stroke(out, t) {
                    moveTo(l, y - 0.08f * s); lineTo(r, y - 0.08f * s)
                    moveTo(r - 0.1f * s, y - 0.15f * s); lineTo(r, y - 0.08f * s); lineTo(r - 0.1f * s, y - 0.01f * s)
                }
                AccentKind.Dot -> dot(out, c, y - 0.06f * s, 0.05f * s)
                AccentKind.DDot -> { dot(out, c - 0.1f * s, y - 0.06f * s, 0.05f * s); dot(out, c + 0.1f * s, y - 0.06f * s, 0.05f * s) }
                AccentKind.Tilde, AccentKind.WideTilde -> stroke(out, t) {
                    moveTo(l, y - 0.04f * s); cubicTo(l + aw / 3, y - 0.18f * s, r - aw / 3, y + 0.06f * s, r, y - 0.1f * s)
                }
                AccentKind.Breve -> stroke(out, t) { moveTo(l, y - 0.14f * s); quadTo(c, y + 0.04f * s, r, y - 0.14f * s) }
                AccentKind.Underline -> {}
            }
        }
    }

    // A large operator, centered on the math axis.
    private fun bigOp(n: MathNode.BigOp, level: Int): MathBox {
        val s = size(level)
        val gs = s * (if (n.integral) 1.5f else 1.35f)
        val style = TextStyle(gs, color, family = base.family)
        val m = shaper.measure(n.text, style)
        val shift = 0.25f * gs - axis(level)
        return MathBox(m.width, 0.75f * gs - shift, 0.25f * gs + shift, italic = n.integral) { dx, dy, out ->
            out += TextRun(n.text, dx, dy + shift, style, m)
        }
    }

    private fun rect(out: MutableList<SceneItem>, l: Float, t: Float, r: Float, b: Float) {
        out += PathItem(ScenePath.Builder().rect(SceneRect(l, t, r, b)).build(), fill = color)
    }

    private inline fun stroke(out: MutableList<SceneItem>, width: Float, block: ScenePath.Builder.() -> Unit) {
        out += PathItem(ScenePath.Builder().apply(block).build(), stroke = Stroke(color, width, LineCap.Round, LineJoin.Round))
    }

    // A filled circle from four cubic arcs.
    private fun dot(out: MutableList<SceneItem>, cx: Float, cy: Float, r: Float) {
        val k = 0.5523f * r
        val p = ScenePath.Builder().moveTo(cx + r, cy)
            .cubicTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
            .cubicTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
            .cubicTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
            .cubicTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
            .close().build()
        out += PathItem(p, fill = color)
    }

    private companion object {
        val LEVELS = floatArrayOf(1f, 0.7f, 0.5f)
        // Characters with no part above the x-height.
        const val SHORT = "acemnorsuvwxz\u03B1\u03B3\u03B5\u03B9\u03BA\u03BC\u03BD\u03BF\u03C0\u03C1\u03C3\u03C4\u03C5\u03C6\u03C7\u03C9\u03B7\u2032"
        const val OPERATORS = "+\u2212=<>\u00D7\u22C5\u2217\u00B1\u2213\u2264\u2265\u2260\u2248\u2261\u223C\u2192\u2190\u2208\u222A\u2229\u2218"
        const val BRACKETS = "()[]{}|\u2016\u27E8\u27E9\u230A\u230B\u2308\u2309"
        const val DESCENDERS = "gjpqy,;\u03B2\u03B3\u03B6\u03B7\u03BC\u03BE\u03C1\u03C6\u03C7\u03C8\u03D5\u03C2"
        const val CLOSERS = ")]}\u27E9\u230B\u2309"
    }
}
