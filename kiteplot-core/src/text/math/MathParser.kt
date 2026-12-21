/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.text.math

// The two private-use characters that open and close a math part inside a label. `math()` adds them.
internal const val MATH_OPEN: Char = '\uE000'
internal const val MATH_CLOSE: Char = '\uE001'

/** The spacing class of a math atom, as in TeX. */
internal enum class Atom { Ord, Op, Bin, Rel, Open, Close, Punct, Inner }

/** How the letters of a math part are drawn. */
internal enum class MathFont { Italic, Upright, Bold, BoldItalic, Script, DoubleStruck, Fraktur, Mono }

internal enum class AccentKind { Hat, Check, Tilde, Bar, Vec, Dot, DDot, Breve, WideHat, WideTilde, Overline, Underline }

internal sealed class MathNode {
    class Sym(val text: String, val atom: Atom, val font: MathFont) : MathNode()
    class Row(val items: List<MathNode>, val atom: Atom = Atom.Ord) : MathNode()
    class Scripts(val base: MathNode, val sup: MathNode?, val sub: MathNode?) : MathNode()
    class Frac(val num: MathNode, val den: MathNode, val display: Boolean, val rule: Boolean = true) : MathNode()
    class Sqrt(val body: MathNode, val index: MathNode?) : MathNode()
    class Delimited(val left: String, val body: MathNode, val right: String) : MathNode()
    class Space(val em: Float) : MathNode()
    class Accent(val body: MathNode, val kind: AccentKind) : MathNode()
    class BigOp(val text: String, val limits: Boolean, val integral: Boolean) : MathNode()
    class OpName(val text: String, val limits: Boolean) : MathNode()

    /** Plain text, spaces kept. [math] is false for the text around a math part, which keeps the label style. */
    class Text(val text: String, val font: MathFont, val math: Boolean = true) : MathNode()
}

/** Parses one TeX math part. Unknown commands land in [unknown] and parse as upright text. */
internal class MathParser(private val src: String) {
    private var i = 0
    private var font = MathFont.Italic
    val unknown: MutableList<String> = mutableListOf()

    fun parse(): MathNode.Row = MathNode.Row(list(Stop.End))

    private enum class Stop { End, Brace, Bracket, Right }

    private fun list(stop: Stop): List<MathNode> {
        val out = ArrayList<MathNode>()
        while (i < src.length) {
            val c = src[i]
            when {
                stop == Stop.Brace && c == '}' -> return out
                stop == Stop.Bracket && c == ']' -> return out
                stop == Stop.Right && startsCommand("right") -> return out
                c == '^' || c == '_' -> { i++; attach(out, sup = c == '^', arg()) }
                c == '\'' -> {
                    var n = 0
                    while (i < src.length && src[i] == '\'') { n++; i++ }
                    // The prime character already sits high in a font, so it follows the base at full size.
                    out += MathNode.Sym("\u2032".repeat(n), Atom.Ord, MathFont.Upright)
                }
                c == '{' -> { i++; val inner = list(Stop.Brace); if (i < src.length) i++; out += MathNode.Row(inner) }
                c == '}' -> i++
                c == '\\' -> command(out)
                c == ' ' || c == '\t' || c == '\n' -> i++
                else -> out += char()
            }
        }
        return out
    }

    private fun startsCommand(name: String): Boolean =
        src.startsWith("\\$name", i) && (i + name.length + 1 >= src.length || !src[i + name.length + 1].isLetter())

    // A script argument: a group, one command, or one character.
    private fun arg(): MathNode {
        while (i < src.length && src[i] == ' ') i++
        if (i >= src.length) return MathNode.Row(emptyList())
        return when (src[i]) {
            '{' -> { i++; val inner = list(Stop.Brace); if (i < src.length) i++; MathNode.Row(inner) }
            '\\' -> { val tmp = ArrayList<MathNode>(); command(tmp); if (tmp.size == 1) tmp[0] else MathNode.Row(tmp) }
            else -> char()
        }
    }

    private fun attach(out: MutableList<MathNode>, sup: Boolean, script: MathNode) {
        val base = out.removeLastOrNull() ?: MathNode.Row(emptyList())
        out += if (base is MathNode.Scripts) {
            if (sup) MathNode.Scripts(base.base, join(base.sup, script), base.sub)
            else MathNode.Scripts(base.base, base.sup, join(base.sub, script))
        } else if (sup) MathNode.Scripts(base, script, null) else MathNode.Scripts(base, null, script)
    }

    private fun join(a: MathNode?, b: MathNode): MathNode = if (a == null) b else MathNode.Row(listOf(a, b))

    private fun char(): MathNode {
        val cp = codePointAt(src, i)
        i += if (cp > 0xFFFF) 2 else 1
        return symbolFor(cp, font)
    }

    private fun command(out: MutableList<MathNode>) {
        i++ // the backslash
        if (i >= src.length) return
        val c = src[i]
        if (!c.isLetter()) {
            i++
            when (c) {
                ',' -> out += MathNode.Space(3f / 18f)
                ':', '>' -> out += MathNode.Space(4f / 18f)
                ';' -> out += MathNode.Space(5f / 18f)
                '!' -> out += MathNode.Space(-3f / 18f)
                ' ' -> out += MathNode.Space(0.25f)
                '{' -> out += MathNode.Sym("{", Atom.Open, MathFont.Upright)
                '}' -> out += MathNode.Sym("}", Atom.Close, MathFont.Upright)
                '|' -> out += MathNode.Sym("\u2016", Atom.Ord, MathFont.Upright)
                '%', '$', '&', '#', '_' -> out += MathNode.Sym(c.toString(), Atom.Ord, MathFont.Upright)
                else -> { unknown += "\\$c"; out += MathNode.Text("\\$c", MathFont.Upright) }
            }
            return
        }
        val start = i
        while (i < src.length && src[i].isLetter()) i++
        val name = src.substring(start, i)
        when (name) {
            "frac", "dfrac", "tfrac" -> { val n = arg(); val d = arg(); out += MathNode.Frac(n, d, display = name == "dfrac") }
            "binom" -> { val n = arg(); val d = arg(); out += MathNode.Delimited("(", MathNode.Frac(n, d, false, rule = false), ")") }
            "sqrt" -> {
                var index: MathNode? = null
                while (i < src.length && src[i] == ' ') i++
                if (i < src.length && src[i] == '[') { i++; index = MathNode.Row(list(Stop.Bracket)); if (i < src.length) i++ }
                out += MathNode.Sqrt(arg(), index)
            }
            "left" -> {
                val l = delimiter()
                val body = MathNode.Row(list(Stop.Right))
                var r = "."
                if (startsCommand("right")) { i += 6; r = delimiter() }
                out += MathNode.Delimited(l, body, r)
            }
            "right" -> { delimiter() }
            "quad" -> out += MathNode.Space(1f)
            "qquad" -> out += MathNode.Space(2f)
            "text", "textrm", "mbox" -> out += MathNode.Text(rawGroup(), MathFont.Upright)
            "textit" -> out += MathNode.Text(rawGroup(), MathFont.Italic)
            "textbf" -> out += MathNode.Text(rawGroup(), MathFont.Bold)
            "operatorname" -> out += MathNode.OpName(rawGroup(), limits = false)
            "mathrm" -> out += withFont(MathFont.Upright)
            "mathit" -> out += withFont(MathFont.Italic)
            "mathbf" -> out += withFont(MathFont.Bold)
            "boldsymbol", "bm" -> out += withFont(MathFont.BoldItalic)
            "mathcal", "mathscr" -> out += withFont(MathFont.Script)
            "mathbb" -> out += withFont(MathFont.DoubleStruck)
            "mathfrak" -> out += withFont(MathFont.Fraktur)
            "mathtt" -> out += withFont(MathFont.Mono)
            "mathsf" -> out += withFont(MathFont.Upright)
            "displaystyle", "textstyle", "limits", "nolimits" -> {}
            else -> {
                ACCENTS[name]?.let { out += MathNode.Accent(arg(), it); return }
                BIG_OPS[name]?.let { (text, integral) -> out += MathNode.BigOp(text, limits = !integral, integral = integral); return }
                if (name in OP_NAMES) { out += MathNode.OpName(name, limits = name in LIMIT_OPS); return }
                SYMBOLS[name]?.let { (text, atom) ->
                    val f = when {
                        name in GREEK_LOWER -> when (font) {
                            MathFont.Upright, MathFont.Bold, MathFont.BoldItalic -> font
                            else -> MathFont.Italic
                        }
                        font == MathFont.Bold || font == MathFont.BoldItalic -> MathFont.Bold
                        else -> MathFont.Upright
                    }
                    out += MathNode.Sym(text, atom, f)
                    return
                }
                unknown += "\\$name"
                out += MathNode.Text("\\$name", MathFont.Upright)
            }
        }
    }

    private fun withFont(f: MathFont): MathNode {
        val saved = font
        font = f
        try { return arg() } finally { font = saved }
    }

    // The text of a {...} group as it is, with nested braces kept balanced.
    private fun rawGroup(): String {
        while (i < src.length && src[i] == ' ') i++
        if (i >= src.length || src[i] != '{') return if (i < src.length) src[i++].toString() else ""
        i++
        val sb = StringBuilder()
        var depth = 1
        while (i < src.length) {
            val c = src[i++]
            if (c == '{') depth++
            if (c == '}' && --depth == 0) break
            sb.append(c)
        }
        return sb.toString()
    }

    private fun delimiter(): String {
        while (i < src.length && src[i] == ' ') i++
        if (i >= src.length) return "."
        val c = src[i]
        if (c != '\\') { i++; return c.toString() }
        i++
        if (i < src.length && !src[i].isLetter()) { val d = src[i++]; return if (d == '|') "\u2016" else d.toString() }
        val start = i
        while (i < src.length && src[i].isLetter()) i++
        return when (val name = src.substring(start, i)) {
            "langle" -> "\u27E8"; "rangle" -> "\u27E9"
            "lfloor" -> "\u230A"; "rfloor" -> "\u230B"
            "lceil" -> "\u2308"; "rceil" -> "\u2309"
            "vert" -> "|"; "Vert" -> "\u2016"
            "backslash" -> "\\"
            "lbrace" -> "{"; "rbrace" -> "}"
            else -> { unknown += "\\$name"; "." }
        }
    }
}

internal fun codePointAt(s: String, i: Int): Int {
    val c = s[i]
    if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
        return 0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00)
    }
    return c.code
}

internal fun codePointString(cp: Int): String {
    if (cp <= 0xFFFF) return cp.toChar().toString()
    val v = cp - 0x10000
    return charArrayOf(((v shr 10) + 0xD800).toChar(), ((v and 0x3FF) + 0xDC00).toChar()).concatToString()
}

// One typed character as a math symbol: its spacing class, and its letter form in [font].
internal fun symbolFor(cp: Int, font: MathFont): MathNode.Sym {
    val ch = if (cp <= 0xFFFF) cp.toChar() else ' '
    return when {
        ch in 'a'..'z' || ch in 'A'..'Z' -> {
            val mapped = letterIn(font, ch)
            MathNode.Sym(mapped ?: ch.toString(), Atom.Ord, if (mapped != null) MathFont.Upright else font)
        }
        ch in '0'..'9' -> {
            val mapped = if (font == MathFont.DoubleStruck) codePointString(0x1D7D8 + (ch - '0')) else null
            MathNode.Sym(mapped ?: ch.toString(), Atom.Ord, if (font == MathFont.Bold || font == MathFont.BoldItalic) MathFont.Bold else if (font == MathFont.Mono) MathFont.Mono else MathFont.Upright)
        }
        ch == '+' -> MathNode.Sym("+", Atom.Bin, MathFont.Upright)
        ch == '-' -> MathNode.Sym("\u2212", Atom.Bin, MathFont.Upright)
        ch == '*' -> MathNode.Sym("\u2217", Atom.Bin, MathFont.Upright)
        ch == '=' || ch == '<' || ch == '>' || ch == ':' -> MathNode.Sym(ch.toString(), Atom.Rel, MathFont.Upright)
        ch == ',' || ch == ';' -> MathNode.Sym(ch.toString(), Atom.Punct, MathFont.Upright)
        ch == '(' || ch == '[' -> MathNode.Sym(ch.toString(), Atom.Open, MathFont.Upright)
        ch == ')' || ch == ']' || ch == '!' || ch == '?' -> MathNode.Sym(ch.toString(), Atom.Close, MathFont.Upright)
        cp in 0x03B1..0x03C9 -> MathNode.Sym(codePointString(cp), Atom.Ord, if (font == MathFont.Upright) MathFont.Upright else MathFont.Italic)
        else -> MathNode.Sym(codePointString(cp), Atom.Ord, MathFont.Upright)
    }
}

// The Unicode mathematical letter of [ch] in a script, double-struck or fraktur font. Null for other fonts.
private fun letterIn(font: MathFont, ch: Char): String? {
    val upper = ch in 'A'..'Z'
    val idx = if (upper) ch - 'A' else ch - 'a'
    return when (font) {
        MathFont.Script -> if (upper) SCRIPT_HOLES[ch]?.toString() ?: codePointString(0x1D49C + idx) else codePointString(0x1D4B6 + idx)
        MathFont.DoubleStruck -> if (upper) STRUCK_HOLES[ch]?.toString() ?: codePointString(0x1D538 + idx) else codePointString(0x1D552 + idx)
        MathFont.Fraktur -> if (upper) FRAKTUR_HOLES[ch]?.toString() ?: codePointString(0x1D504 + idx) else codePointString(0x1D51E + idx)
        else -> null
    }
}

// Letters that Unicode placed in the Letterlike Symbols block instead of the math block.
private val SCRIPT_HOLES = mapOf('B' to '\u212C', 'E' to '\u2130', 'F' to '\u2131', 'H' to '\u210B', 'I' to '\u2110', 'L' to '\u2112', 'M' to '\u2133', 'R' to '\u211B')
private val STRUCK_HOLES = mapOf('C' to '\u2102', 'H' to '\u210D', 'N' to '\u2115', 'P' to '\u2119', 'Q' to '\u211A', 'R' to '\u211D', 'Z' to '\u2124')
private val FRAKTUR_HOLES = mapOf('C' to '\u212D', 'H' to '\u210C', 'I' to '\u2111', 'R' to '\u211C', 'Z' to '\u2128')
