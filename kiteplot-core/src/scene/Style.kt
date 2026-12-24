/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scene

import io.github.yuroyami.kiteplot.color.PlotColor
import kotlin.jvm.JvmInline

/** What fills a path. */
public sealed class Fill {
    /** One color. */
    public class Solid(public val color: PlotColor) : Fill() {
        override fun equals(other: Any?): Boolean = other is Solid && other.color == color
        override fun hashCode(): Int = color.hashCode()
        override fun toString(): String = "Fill.Solid(${color.toHex()})"
    }

    /**
     * Colors that blend along the line from ([x0], [y0]) to ([x1], [y1]), in the coordinates of the path. [colors]
     * holds ARGB colors and [offsets] their places on the line, from 0 to 1 and rising. The first and the last
     * color fill the rest of the path.
     */
    public class LinearGradient(
        public val x0: Float,
        public val y0: Float,
        public val x1: Float,
        public val y1: Float,
        public val offsets: FloatArray,
        public val colors: IntArray,
    ) : Fill() {
        init {
            require(offsets.size == colors.size && offsets.size >= 2) { "a gradient needs two or more colors with one offset each" }
            require(offsets.all { it in 0f..1f } && (1 until offsets.size).all { offsets[it] >= offsets[it - 1] }) {
                "gradient offsets must rise from 0 to 1, got ${offsets.toList()}"
            }
        }

        override fun equals(other: Any?): Boolean = other is LinearGradient && other.x0 == x0 && other.y0 == y0 &&
            other.x1 == x1 && other.y1 == y1 && other.offsets.contentEquals(offsets) && other.colors.contentEquals(colors)

        override fun hashCode(): Int = (x0.hashCode() * 31 + y1.hashCode()) * 31 + colors.contentHashCode()
        override fun toString(): String = "Fill.LinearGradient(($x0, $y0) to ($x1, $y1), ${colors.size} colors)"
    }
}

/** The end shape of an open line. */
public enum class LineCap { Butt, Round, Square }

/** The corner shape where two segments meet. */
public enum class LineJoin { Miter, Round, Bevel }

/** How a layer mixes with what is under it. */
public enum class BlendMode { Normal, Multiply, Screen, Plus }

/** How a line is drawn. [dash] holds on and off lengths, or is null for a solid line. */
public class Stroke(
    public val color: PlotColor,
    public val width: Float = 1f,
    public val cap: LineCap = LineCap.Butt,
    public val join: LineJoin = LineJoin.Round,
    public val dash: FloatArray? = null,
    public val dashPhase: Float = 0f,
) {
    init {
        require(width >= 0f) { "a stroke width can not be negative, got $width" }
        require(dash == null || (dash.isNotEmpty() && dash.all { it >= 0f })) { "a dash needs lengths of 0 or more" }
    }

    override fun equals(other: Any?): Boolean = other is Stroke && other.color == color && other.width == width &&
        other.cap == cap && other.join == join && other.dashPhase == dashPhase &&
        (other.dash?.contentEquals(dash) ?: (dash == null))

    override fun hashCode(): Int = (color.hashCode() * 31 + width.hashCode()) * 31 + (dash?.contentHashCode() ?: 0)
}

/** The shape of a point marker. The set is open: a backend draws an unknown shape as a circle. */
@JvmInline
public value class MarkerShape(public val name: String) {
    /**
     * The outline of this marker with a diameter of 1, centered on the origin, as x, y pairs with y down. Null for
     * a circle and for an unknown shape, which a backend draws as a circle. Every backend draws markers from it.
     */
    public fun polygon(): DoubleArray? {
        val h = 0.5
        val w = 0.15
        val plus = doubleArrayOf(-w, -h, w, -h, w, -w, h, -w, h, w, w, w, w, h, -w, h, -w, w, -h, w, -h, -w, -w, -w)
        return when (name) {
            "square" -> doubleArrayOf(-0.45, -0.45, 0.45, -0.45, 0.45, 0.45, -0.45, 0.45)
            "tick" -> doubleArrayOf(-0.08, -h, 0.08, -h, 0.08, h, -0.08, h)
            "tick-horizontal" -> doubleArrayOf(-h, -0.08, h, -0.08, h, 0.08, -h, 0.08)
            "diamond" -> doubleArrayOf(0.0, -h, h, 0.0, 0.0, h, -h, 0.0)
            "triangle-up" -> doubleArrayOf(0.0, -h, h, 0.4, -h, 0.4)
            "triangle-down" -> doubleArrayOf(0.0, h, h, -0.4, -h, -0.4)
            "plus" -> plus
            // The plus turned by 45 degrees.
            "cross" -> {
                val c = 0.7071
                DoubleArray(plus.size) { i -> if (i % 2 == 0) (plus[i] - plus[i + 1]) * c else (plus[i - 1] + plus[i]) * c }
            }
            "star" -> DoubleArray(20).also { xy ->
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) h else h * 0.45
                    val a = -kotlin.math.PI / 2 + i * kotlin.math.PI / 5
                    xy[i * 2] = r * kotlin.math.cos(a)
                    xy[i * 2 + 1] = r * kotlin.math.sin(a)
                }
            }
            "hexagon" -> DoubleArray(12) { i ->
                val a = -kotlin.math.PI / 2 + i / 2 * kotlin.math.PI / 3
                h * if (i % 2 == 0) kotlin.math.cos(a) else kotlin.math.sin(a)
            }
            else -> null
        }
    }

    public companion object {
        public val Circle: MarkerShape = MarkerShape("circle")
        public val Square: MarkerShape = MarkerShape("square")
        public val Diamond: MarkerShape = MarkerShape("diamond")
        public val TriangleUp: MarkerShape = MarkerShape("triangle-up")
        public val TriangleDown: MarkerShape = MarkerShape("triangle-down")
        public val Cross: MarkerShape = MarkerShape("cross")
        public val Plus: MarkerShape = MarkerShape("plus")
        public val Star: MarkerShape = MarkerShape("star")
        public val Hexagon: MarkerShape = MarkerShape("hexagon")

        /** A thin upright bar, such as the target mark of a bullet chart. */
        public val Tick: MarkerShape = MarkerShape("tick")

        /** A thin flat bar. */
        public val TickHorizontal: MarkerShape = MarkerShape("tick-horizontal")

        /** A different shape for each series, so series differ without color. */
        public val Cycle: List<MarkerShape> = listOf(Circle, Square, TriangleUp, Diamond, Cross, TriangleDown, Plus, Star, Hexagon)
    }
}

/** The weight of a font from 100 to 900. */
@JvmInline
public value class FontWeight(public val value: Int) {
    public companion object {
        public val Normal: FontWeight = FontWeight(400)
        public val Medium: FontWeight = FontWeight(500)
        public val Bold: FontWeight = FontWeight(700)
    }
}

/** How a text run looks. [family] is a font family name, or null for the default font of the backend. */
public class TextStyle(
    public val size: Float = 12f,
    public val color: PlotColor = PlotColor.Black,
    public val weight: FontWeight = FontWeight.Normal,
    public val family: String? = null,
    public val italic: Boolean = false,
    /** True for digits of one width, so numbers do not shift when they change. A font without such digits ignores it. */
    public val tabularFigures: Boolean = false,
) {
    override fun equals(other: Any?): Boolean = other is TextStyle && other.size == size && other.color == color &&
        other.weight == weight && other.family == family && other.italic == italic && other.tabularFigures == tabularFigures

    override fun hashCode(): Int = ((size.hashCode() * 31 + color.hashCode()) * 31 + weight.hashCode()) * 31 + (family?.hashCode() ?: 0)
}

/** Which point of a text sits on the point it is placed at: a horizontal and a vertical part. */
public class TextAnchor(public val horizontal: Horizontal, public val vertical: Vertical) {
    public enum class Horizontal { Start, Center, End }
    public enum class Vertical { Top, Middle, Baseline, Bottom }

    override fun equals(other: Any?): Boolean = other is TextAnchor && other.horizontal == horizontal && other.vertical == vertical
    override fun hashCode(): Int = horizontal.hashCode() * 31 + vertical.hashCode()
    override fun toString(): String = "${horizontal.name}-${vertical.name}"

    public companion object {
        public val TopCenter: TextAnchor = TextAnchor(Horizontal.Center, Vertical.Top)
        public val MiddleEnd: TextAnchor = TextAnchor(Horizontal.End, Vertical.Middle)
        public val MiddleStart: TextAnchor = TextAnchor(Horizontal.Start, Vertical.Middle)
        public val Center: TextAnchor = TextAnchor(Horizontal.Center, Vertical.Middle)
        public val BaselineStart: TextAnchor = TextAnchor(Horizontal.Start, Vertical.Baseline)
    }
}
