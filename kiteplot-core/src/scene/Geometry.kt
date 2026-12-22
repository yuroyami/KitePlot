/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scene

import kotlin.math.cos
import kotlin.math.sin

/** A rectangle in scene units. */
public class SceneRect(public val left: Float, public val top: Float, public val right: Float, public val bottom: Float) {
    public val width: Float get() = right - left
    public val height: Float get() = bottom - top

    public fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom

    override fun equals(other: Any?): Boolean =
        other is SceneRect && other.left == left && other.top == top && other.right == right && other.bottom == bottom

    override fun hashCode(): Int = ((left.hashCode() * 31 + top.hashCode()) * 31 + right.hashCode()) * 31 + bottom.hashCode()
    override fun toString(): String = "SceneRect($left, $top, $right, $bottom)"
}

/**
 * A 2D affine transform. A point (x, y) maps to (a·x + c·y + e, b·x + d·y + f).
 */
public class Transform(
    public val a: Float, public val b: Float,
    public val c: Float, public val d: Float,
    public val e: Float, public val f: Float,
) {
    public val isIdentity: Boolean get() = a == 1f && b == 0f && c == 0f && d == 1f && e == 0f && f == 0f

    public fun mapX(x: Float, y: Float): Float = a * x + c * y + e
    public fun mapY(x: Float, y: Float): Float = b * x + d * y + f

    /** The smallest upright rectangle around [rect] after this transform. */
    public fun map(rect: SceneRect): SceneRect {
        val xs = floatArrayOf(mapX(rect.left, rect.top), mapX(rect.right, rect.top), mapX(rect.left, rect.bottom), mapX(rect.right, rect.bottom))
        val ys = floatArrayOf(mapY(rect.left, rect.top), mapY(rect.right, rect.top), mapY(rect.left, rect.bottom), mapY(rect.right, rect.bottom))
        return SceneRect(xs.min(), ys.min(), xs.max(), ys.max())
    }

    /** This transform, then [next]. */
    public fun then(next: Transform): Transform = Transform(
        next.a * a + next.c * b, next.b * a + next.d * b,
        next.a * c + next.c * d, next.b * c + next.d * d,
        next.a * e + next.c * f + next.e, next.b * e + next.d * f + next.f,
    )

    override fun equals(other: Any?): Boolean =
        other is Transform && other.a == a && other.b == b && other.c == c && other.d == d && other.e == e && other.f == f

    override fun hashCode(): Int = listOf(a, b, c, d, e, f).hashCode()
    override fun toString(): String = "Transform($a, $b, $c, $d, $e, $f)"

    public companion object {
        public val Identity: Transform = Transform(1f, 0f, 0f, 1f, 0f, 0f)
        public fun translate(x: Float, y: Float): Transform = Transform(1f, 0f, 0f, 1f, x, y)
        public fun scale(x: Float, y: Float = x): Transform = Transform(x, 0f, 0f, y, 0f, 0f)

        /** A rotation by [degrees], clockwise on a screen where y points down. */
        public fun rotate(degrees: Float): Transform {
            val r = degrees * kotlin.math.PI.toFloat() / 180f
            return Transform(cos(r), sin(r), -sin(r), cos(r), 0f, 0f)
        }
    }
}

/** The area where a layer or a group shows. */
public sealed class Clip {
    /** Shows what is inside [rect]. */
    public class Rect(public val rect: SceneRect) : Clip() {
        override fun equals(other: Any?): Boolean = other is Rect && other.rect == rect
        override fun hashCode(): Int = rect.hashCode()
        override fun toString(): String = "Clip.Rect($rect)"
    }

    /** Shows what is inside [path], by the nonzero rule. */
    public class Shape(public val path: ScenePath) : Clip()
}

/**
 * Converts a position from 0 to 1 on a scale into scene units from [start] to [end].
 *
 * The scale does its math in `Double` relative to its own domain start, so a tiny window over large values (for
 * example one microsecond of epoch nanoseconds) keeps full precision. Only the final position becomes a `Float`.
 */
public class PixelAxis(public val start: Float, public val end: Float) {
    public fun toPixel(position: Double): Float = (start + position * (end - start)).toFloat()
    public fun toPosition(pixel: Float): Double = (pixel - start).toDouble() / (end - start)
}
