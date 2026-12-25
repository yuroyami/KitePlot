/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.text.font

import io.github.yuroyami.kitecanvas.vector.KitePath
import io.github.yuroyami.kitefont.Bidi
import io.github.yuroyami.kitefont.KiteFont
import io.github.yuroyami.kitefont.KiteShaper
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.ScenePath
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextMetrics
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * One font for plot text. A [TextStyle] with the same [family], [weight] and [italic] picks it.
 *
 * [family] null serves every style that names no family.
 */
public class PlotFontFace(
    public val font: KiteFont,
    public val family: String? = null,
    public val weight: FontWeight = FontWeight.Normal,
    public val italic: Boolean = false,
) {
    internal val shaper = KiteShaper(font)
}

/**
 * The fonts of a plot that is drawn with no UI, for example on a server. It measures labels for the layout, and
 * [outline] turns the texts of a scene into shapes, so PNG and SVG files need no installed font.
 *
 * ```kotlin
 * val fonts = PlotFonts(PlotFontFace(KiteFont.parse(interBytes)))
 * val scene = fonts.outline(spec.toScene(640f, 400f, shaper = fonts))
 * val png = RasterRenderer.renderToPng(scene)
 * ```
 *
 * A character that the best face lacks comes from the first other face in [faces] that has it.
 */
@OptIn(KitePlotExtensionApi::class)
public class PlotFonts(public val faces: List<PlotFontFace>) : TextShaper {
    public constructor(vararg faces: PlotFontFace) : this(faces.toList())

    init {
        require(faces.isNotEmpty()) { "a plot needs at least one font" }
    }

    /** A part of a text in one face, [x] units from its start. */
    private class Part(val face: PlotFontFace, val glyphs: List<Placed>)
    private class Placed(val glyph: Int, val x: Double, val y: Double)
    private class Line(val parts: List<Part>, val width: Double, val missing: Set<Int>)

    override fun measure(text: String, style: TextStyle): TextMetrics {
        val line = line(text, style)
        val font = best(style).font
        val em = style.size / font.unitsPerEm
        return TextMetrics(line.width.toFloat(), (font.ascent * em).toFloat(), (font.descent * em).toFloat(), line.missing)
    }

    /** [scene] with each text as a filled path. Its accessibility labels stay. */
    @ExperimentalKitePlotApi
    public fun outline(scene: Scene): Scene = Scene(
        scene.width, scene.height,
        scene.layers.map { Layer(it.id, outline(it.items), it.clip, it.transform, it.opacity, it.blend, it.volatile, it.version) },
    )

    private fun outline(items: List<SceneItem>): List<SceneItem> = items.mapNotNull { item ->
        when (item) {
            is TextRun -> outline(item)
            is Group -> Group(outline(item.items), item.transform, item.clip, item.opacity)
            else -> item
        }
    }

    /** [run] as one filled path, or null when it has no ink, such as a space. */
    @ExperimentalKitePlotApi
    public fun outline(run: TextRun): PathItem? {
        val line = line(run.text, run.style)
        val start = when (run.align) {
            TextAnchor.Horizontal.Start -> 0.0
            TextAnchor.Horizontal.Center -> -line.width / 2
            TextAnchor.Horizontal.End -> -line.width
        }
        val angle = run.rotation * PI / 180
        val cos = cos(angle)
        val sin = sin(angle)
        val path = ScenePath.Builder()
        var ink = false
        for (part in line.parts) {
            val size = run.style.size.toDouble()
            // A style that asks for italic in a font without one leans to the right by 12 degrees.
            val lean = if (run.style.italic && !part.face.italic) 0.2126 else 0.0
            for (g in part.glyphs) {
                val outline = part.face.font.outline(g.glyph, size) ?: continue
                ink = path.add(outline) { x, y, put ->
                    val left = start + g.x + x + y * lean
                    val down = -g.y - y
                    put((run.x + left * cos - down * sin).toFloat(), (run.y + left * sin + down * cos).toFloat())
                } || ink
            }
        }
        return if (ink) PathItem(path.build(), run.style.color) else null
    }

    private fun line(text: String, style: TextStyle): Line {
        val cps = ArrayList<Int>(text.length)
        val starts = ArrayList<Int>(text.length + 1)
        var at = 0
        forEachCodePoint(text) { cp ->
            cps += cp
            starts += at
            at += if (cp >= 0x10000) 2 else 1
        }
        starts += at
        val order = ordered(style)
        val missing = mutableSetOf<Int>()
        // A mark or a joiner stays in the face of the character before it, so the two shape together.
        val chosen = ArrayList<PlotFontFace>(cps.size)
        for (cp in cps) {
            val previous = chosen.lastOrNull()
            chosen += when {
                previous != null && (isSpace(cp) || joins(cp)) -> previous
                else -> order.firstOrNull { it.font.glyphId(cp) != 0 } ?: order.first().also { if (!isSpace(cp) && !joins(cp)) missing += cp }
            }
        }
        val single = chosen.firstOrNull() ?: order.first()
        if (chosen.all { it === single }) {
            val shaped = shape(single, text, style.size, 0.0, null)
            return Line(listOf(shaped.first), shaped.second, missing)
        }
        // Several faces: cut the line where the face or the direction changes, and place the pieces in display order.
        val codes = cps.toIntArray()
        val base = Bidi.baseLevel(codes)
        val levels = Bidi.lineLevels(codes, Bidi.resolveLevels(codes, base), base)
        val pieces = ArrayList<IntRange>()
        var from = 0
        for (i in 1..codes.size) {
            if (i == codes.size || chosen[i] !== chosen[from] || levels[i] != levels[from]) {
                pieces += from until i
                from = i
            }
        }
        val parts = ArrayList<Part>()
        var pen = 0.0
        for (k in Bidi.reorderVisually(IntArray(pieces.size) { levels[pieces[it].first] })) {
            val piece = pieces[k]
            val shaped = shape(
                chosen[piece.first], text.substring(starts[piece.first], starts[piece.last + 1]), style.size, pen,
                rightToLeft = levels[piece.first] % 2 == 1,
            )
            parts += shaped.first
            pen += shaped.second
        }
        return Line(parts, pen, missing)
    }

    private fun shape(face: PlotFontFace, text: String, size: Float, x: Double, rightToLeft: Boolean?): Pair<Part, Double> {
        val line = face.shaper.shape(text, size.toDouble()) { this.rightToLeft = rightToLeft }
        return Part(face, line.glyphs.map { Placed(it.gid, x + it.x, it.y) }) to line.width
    }

    private fun best(style: TextStyle): PlotFontFace = ordered(style).first()

    /** Every face, the best one for [style] first: the family counts most, then the slant, then the weight. */
    private fun ordered(style: TextStyle): List<PlotFontFace> = faces.sortedBy { face ->
        val family = when {
            face.family.equals(style.family, ignoreCase = true) -> 0
            face.family == null -> 1
            else -> 2
        }
        val slant = if (face.italic == style.italic) 0 else 1
        family * 100_000 + slant * 10_000 + abs(face.weight.value - style.weight.value)
    }

    private fun isSpace(cp: Int): Boolean = cp == 0x20 || cp == 0xA0 || cp == 0x202F || cp in 0x2000..0x200A || cp in 0x09..0x0D

    // Combining marks of the common blocks, joiners, direction marks and variation selectors.
    private fun joins(cp: Int): Boolean = cp in 0x200B..0x200F || cp in 0x202A..0x202E || cp in 0x2060..0x2069 ||
        cp in 0xFE00..0xFE0F || cp in 0x0300..0x036F || cp in 0x1AB0..0x1AFF || cp in 0x20D0..0x20FF ||
        cp < 0x10000 && Char(cp).category.let { it == CharCategory.NON_SPACING_MARK || it == CharCategory.ENCLOSING_MARK }
}

/** Calls [action] for each code point of [text]. */
private inline fun forEachCodePoint(text: String, action: (Int) -> Unit) {
    var i = 0
    while (i < text.length) {
        val c = text[i++]
        if (c.isHighSurrogate() && i < text.length && text[i].isLowSurrogate()) {
            action(((c.code - 0xD800) shl 10) + (text[i++].code - 0xDC00) + 0x10000)
        } else {
            action(c.code)
        }
    }
}

/** Adds [path] with each point mapped by [map]. Returns true when the path holds a segment. */
private fun ScenePath.Builder.add(path: KitePath, map: (x: Double, y: Double, put: (Float, Float) -> Unit) -> Unit): Boolean {
    val p = FloatArray(6)
    fun set(i: Int, x: Float, y: Float) { p[i * 2] = x; p[i * 2 + 1] = y }
    for (s in path.segments) {
        when (s) {
            is KitePath.Segment.MoveTo -> { map(s.x, s.y) { x, y -> set(0, x, y) }; moveTo(p[0], p[1]) }
            is KitePath.Segment.LineTo -> { map(s.x, s.y) { x, y -> set(0, x, y) }; lineTo(p[0], p[1]) }
            is KitePath.Segment.QuadTo -> {
                map(s.x1, s.y1) { x, y -> set(0, x, y) }
                map(s.x2, s.y2) { x, y -> set(1, x, y) }
                quadTo(p[0], p[1], p[2], p[3])
            }
            is KitePath.Segment.CurveTo -> {
                map(s.x1, s.y1) { x, y -> set(0, x, y) }
                map(s.x2, s.y2) { x, y -> set(1, x, y) }
                map(s.x3, s.y3) { x, y -> set(2, x, y) }
                cubicTo(p[0], p[1], p[2], p[3], p[4], p[5])
            }
            KitePath.Segment.Close -> close()
        }
    }
    return path.segments.isNotEmpty()
}
