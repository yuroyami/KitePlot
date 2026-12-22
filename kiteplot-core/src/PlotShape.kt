/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

/**
 * A filled shape in data values, for the `shape` mark. It has one part or more, such as the islands of a country. A part
 * is a list of rings: its outline first, then its holes. A ring holds x, y pairs in either direction, and closes by itself.
 *
 * @property labelX with [labelY], the place for the label of the shape. Without them it is the middle of the box around the shape.
 * @property lines open lines of x, y pairs, such as roads. They are drawn in the color of the row and not filled.
 */
public class PlotShape(
    public val parts: List<List<DoubleArray>>,
    public val lines: List<DoubleArray> = emptyList(),
    public val labelX: Double? = null,
    public val labelY: Double? = null,
) {
    internal val left: Double
    internal val bottom: Double
    internal val right: Double
    internal val top: Double

    /** For each part and ring, true when the ring runs against the direction that its place needs. */
    internal val turned: List<BooleanArray>

    init {
        var l = Double.POSITIVE_INFINITY
        var b = Double.POSITIVE_INFINITY
        var r = Double.NEGATIVE_INFINITY
        var t = Double.NEGATIVE_INFINITY
        for (ring in parts.flatten() + lines) {
            require(ring.size % 2 == 0) { "a ring must hold x, y pairs, got ${ring.size} values" }
            for (i in ring.indices step 2) {
                require(ring[i].isFinite() && ring[i + 1].isFinite()) { "a ring must hold finite values, got ${ring[i]}, ${ring[i + 1]}" }
                l = minOf(l, ring[i]); r = maxOf(r, ring[i])
                b = minOf(b, ring[i + 1]); t = maxOf(t, ring[i + 1])
            }
        }
        // A shape with no ring has no place, so the plot skips it.
        val empty = l > r
        left = if (empty) Double.NaN else l
        right = if (empty) Double.NaN else r
        bottom = if (empty) Double.NaN else b
        top = if (empty) Double.NaN else t
        // An outline and its holes must run in opposite directions, or the nonzero rule fills the holes.
        turned = parts.map { part -> BooleanArray(part.size) { k -> (area(part[k]) < 0) != (k > 0) } }
    }

    private fun area(ring: DoubleArray): Double {
        if (ring.isEmpty()) return 0.0
        // From the first point, so a small ring far from zero keeps its digits.
        val x0 = ring[0]
        val y0 = ring[1]
        var sum = 0.0
        for (i in 0 until ring.size - 2 step 2) sum += (ring[i] - x0) * (ring[i + 3] - y0) - (ring[i + 2] - x0) * (ring[i + 1] - y0)
        return sum
    }

    // By content, so a plot that builds equal shapes again does not start over.
    override fun equals(other: Any?): Boolean = this === other || other is PlotShape && other.parts.size == parts.size && same(lines, other.lines) &&
        other.labelX == labelX && other.labelY == labelY &&
        parts.indices.all { same(parts[it], other.parts[it]) }

    private fun same(a: List<DoubleArray>, b: List<DoubleArray>): Boolean = a.size == b.size && a.indices.all { a[it].contentEquals(b[it]) }

    override fun hashCode(): Int = (((left.hashCode() * 31) + bottom.hashCode()) * 31 + right.hashCode()) * 31 + top.hashCode()
    override fun toString(): String = "PlotShape(${parts.size} parts, ${lines.size} lines)"
}
